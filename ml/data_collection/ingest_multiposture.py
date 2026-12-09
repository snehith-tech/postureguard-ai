"""PostureGuard - MultiPosture External 3D Dataset Ingestor
Converts the IEEE Access MultiPosture dataset (13 real participants, 33 3D MediaPipe
Pose Heavy landmarks) into the posture_v2.csv 18-feature + landmark schema with
per-subject upright camera alignment and realistic desk/webcam framing.
"""

from __future__ import annotations

import argparse
import math
import os
import sys
from typing import Dict, List, Optional, Tuple

import numpy as np
import pandas as pd

_this_dir = os.path.abspath(os.path.dirname(__file__))
_root_dir = os.path.abspath(os.path.join(_this_dir, "../.."))
_cv_dir = os.path.join(_root_dir, "computer_vision")

for _p in (_root_dir, _cv_dir, _this_dir):
    if _p not in sys.path:
        sys.path.insert(0, _p)

from collect_v2 import DatasetCollectorV2
from features import CalibrationBaseline, FeatureExtractor, PostureFeatures
from landmarks import Landmark, PoseFrameLandmarks

CORE_JOINTS: List[str] = [
    "nose",
    "left_eye",
    "right_eye",
    "left_ear",
    "right_ear",
    "left_shoulder",
    "right_shoulder",
    "left_elbow",
    "right_elbow",
    "left_wrist",
    "right_wrist",
    "left_hip",
    "right_hip",
]
HEAD_JOINTS = {"nose", "left_eye", "right_eye", "left_ear", "right_ear"}

# Target BlazePose-Lite upright ear-to-shoulder offset matching front laptop webcams
_TARGET_EAR_SHOULDER_OFFSET = np.array([0.0, -0.182, -0.032], dtype=np.float64)


def _rot_xy(x: float, y: float, angle_rad: float) -> Tuple[float, float]:
    c, s = math.cos(angle_rad), math.sin(angle_rad)
    return x * c - y * s, x * s + y * c


def _rot_xz(x: float, z: float, angle_rad: float) -> Tuple[float, float]:
    c, s = math.cos(angle_rad), math.sin(angle_rad)
    return x * c - z * s, x * s + z * c


def _compute_subject_alignment(tup_df: pd.DataFrame) -> Tuple[float, float, np.ndarray]:
    """Computes per-subject camera roll/yaw angles and neck anchor offset from TUP frames."""
    lsh = tup_df[["left_shoulder_x", "left_shoulder_y", "left_shoulder_z"]].median().to_numpy(dtype=np.float64)
    rsh = tup_df[["right_shoulder_x", "right_shoulder_y", "right_shoulder_z"]].median().to_numpy(dtype=np.float64)
    dx, dy, dz = float(lsh[0] - rsh[0]), float(lsh[1] - rsh[1]), float(lsh[2] - rsh[2])
    roll_ang = math.atan2(dy, dx)
    yaw_ang = math.atan2(dz, math.hypot(dx, dy))

    sh_pts: List[List[float]] = []
    ear_pts: List[List[float]] = []
    for _, row in tup_df.iterrows():
        for s_col, e_col in (("left_shoulder", "left_ear"), ("right_shoulder", "right_ear")):
            sx, sy, sz = float(row[f"{s_col}_x"]), float(row[f"{s_col}_y"]), float(row[f"{s_col}_z"])
            ex, ey, ez = float(row[f"{e_col}_x"]), float(row[f"{e_col}_y"]), float(row[f"{e_col}_z"])
            sx, sz = _rot_xz(sx, sz, -yaw_ang)
            sx, sy = _rot_xy(sx, sy, -roll_ang)
            ex, ez = _rot_xz(ex, ez, -yaw_ang)
            ex, ey = _rot_xy(ex, ey, -roll_ang)
            sh_pts.append([sx, sy, sz])
            ear_pts.append([ex, ey, ez])

    cur_offset = np.median(np.asarray(ear_pts) - np.asarray(sh_pts), axis=0)
    head_shift = _TARGET_EAR_SHOULDER_OFFSET - cur_offset
    return roll_ang, yaw_ang, head_shift


def _build_pose_frame(
    row: pd.Series,
    roll_ang: float,
    yaw_ang: float,
    head_shift: np.ndarray,
    z_cam: float,
    y_off: float,
    occlude_hips: bool,
    timestamp_sec: float,
) -> Tuple[PoseFrameLandmarks, float]:
    """Transforms one MultiPosture row into PoseFrameLandmarks + 3D sagittal torso angle."""
    pts: Dict[str, List[float]] = {}
    for joint in CORE_JOINTS:
        x = float(row[f"{joint}_x"])
        y = float(row[f"{joint}_y"])
        z = float(row[f"{joint}_z"])
        x, z = _rot_xz(x, z, -yaw_ang)
        x, y = _rot_xy(x, y, -roll_ang)
        if joint in HEAD_JOINTS:
            x += float(head_shift[0])
            y += float(head_shift[1])
            z += float(head_shift[2])
        pts[joint] = [x, y, z]

    sh_mid = np.mean([pts["left_shoulder"], pts["right_shoulder"]], axis=0)
    hip_mid = np.mean([pts["left_hip"], pts["right_hip"]], axis=0)
    torso_sag_deg = math.degrees(
        math.atan2(float(hip_mid[2] - sh_mid[2]), max(float(hip_mid[1] - sh_mid[1]), 1e-4))
    )

    width, height, fx = 1280, 720, 1000.0
    world_lms: Dict[str, Landmark] = {}
    img_lms: Dict[str, Landmark] = {}
    for joint, (wx, wy, wz) in pts.items():
        zc = max(0.28, z_cam + wz)
        px = 0.5 + (wx * fx / zc) / width
        py = 0.42 + ((wy + y_off) * fx / zc) / height
        pz = wz * (fx / width)
        is_hip = joint in ("left_hip", "right_hip")
        vis = 0.05 if (is_hip and (occlude_hips or py >= 0.96)) else 0.98
        world_lms[joint] = Landmark(joint, wx, wy, vis, wz)
        img_lms[joint] = Landmark(joint, px, py, vis, pz)

    frame = PoseFrameLandmarks(
        timestamp=timestamp_sec,
        landmarks=img_lms,
        frame_width=width,
        frame_height=height,
        world_landmarks=world_lms,
    )
    return frame, torso_sag_deg


def _classify_multiposture_row(
    mp_label: str,
    feats: PostureFeatures,
    torso_sag_deg: float,
) -> Optional[Tuple[str, str]]:
    """Maps MultiPosture raw action class + ergonomic severity into (label, sub_label)."""
    if mp_label == "TUP":
        is_clean_upright = (
            feats.neck_forward_pitch_deg < 18.0
            and abs(feats.delta_neck_pitch_deg) < 8.0
            and feats.shoulder_tilt_deg < 7.5
            and feats.torso_inclination_deg < 12.0
            and abs(torso_sag_deg) < 12.0
        )
        return ("GOOD", "GOOD_POSTURE") if is_clean_upright else None

    if mp_label == "TLF":
        if feats.neck_forward_pitch_deg < 17.5 and feats.delta_neck_pitch_deg < 7.5:
            return None
        if feats.neck_forward_pitch_deg >= 28.0 or feats.delta_neck_pitch_deg >= 18.0:
            sub = "SLOUCHING" if torso_sag_deg >= 32.0 and feats.neck_forward_pitch_deg < 34.0 else "FORWARD_HEAD"
            return ("POOR", sub)
        if feats.torso_inclination_deg >= 22.0:
            return ("POOR", "SLOUCHING")
        sub = "FORWARD_HEAD" if feats.neck_forward_pitch_deg >= 20.0 else "SLOUCHING"
        return ("WARNING", sub)

    if mp_label in ("TLL", "TLR"):
        has_lateral = (
            feats.torso_inclination_deg >= 10.0
            or feats.shoulder_tilt_deg >= 8.0
            or feats.neck_inclination_deg >= 9.0
        )
        if not has_lateral:
            return None
        if (
            feats.torso_inclination_deg >= 20.0
            or feats.shoulder_tilt_deg >= 15.0
            or feats.torso_lateral_lean >= 0.22
        ):
            sub = "SHOULDER_TILT" if feats.shoulder_tilt_deg >= 15.0 and feats.torso_inclination_deg < 20.0 else "LATERAL_LEAN"
            return ("POOR", sub)
        sub = "SHOULDER_TILT" if feats.shoulder_tilt_deg >= 8.0 else "LATERAL_LEAN"
        return ("WARNING", sub)

    return None


def ingest_multiposture(
    input_csv: str = "dataset/external/multiposture/data.csv",
    output_csv: str = "dataset/raw/multiposture_v2.csv",
    overwrite: bool = True,
) -> Dict[str, int]:
    """Converts MultiPosture raw CSV into calibrated posture_v2 schema rows."""
    if not os.path.exists(input_csv):
        raise FileNotFoundError(f"MultiPosture dataset not found: {input_csv}")

    if overwrite and os.path.exists(output_csv):
        os.remove(output_csv)

    raw_df = pd.read_csv(input_csv)
    counts = {"total_read": int(len(raw_df)), "GOOD": 0, "WARNING": 0, "POOR": 0, "skipped": 0}
    ts_cursor = 1700000000.0

    for subj_id, subj_df in raw_df.groupby("subject", sort=True):
        subj_int = int(subj_id)
        tup_df = subj_df[subj_df["upperbody_label"] == "TUP"]
        if tup_df.empty:
            counts["skipped"] += int(len(subj_df))
            continue

        roll_ang, yaw_ang, head_shift = _compute_subject_alignment(tup_df)

        # Alternate framing across subjects so both desk-occluded laptops and fuller
        # upper-body desk setups are authentically represented without duplicating poses.
        occlude_hips = (subj_int % 2) == 1
        z_cam = 0.74 if occlude_hips else 0.96
        y_off = 0.44 if occlude_hips else 0.28
        device_type = "multiposture_laptop" if occlude_hips else "multiposture_webcam"

        uncal_extractor = FeatureExtractor(min_visibility=0.5)
        staged: List[Tuple[str, PoseFrameLandmarks, float]] = []
        tup_features: List[PostureFeatures] = []

        for _, row in subj_df.iterrows():
            ts_cursor += 0.1
            frame, torso_sag = _build_pose_frame(
                row=row,
                roll_ang=roll_ang,
                yaw_ang=yaw_ang,
                head_shift=head_shift,
                z_cam=z_cam,
                y_off=y_off,
                occlude_hips=occlude_hips,
                timestamp_sec=ts_cursor,
            )
            f0 = uncal_extractor.extract(frame)
            mp_lbl = str(row["upperbody_label"]).strip()
            if mp_lbl == "TUP":
                tup_features.append(f0)
            staged.append((mp_lbl, frame, torso_sag))

        baseline = CalibrationBaseline(
            neck_inclination_deg=float(np.median([x.neck_inclination_deg for x in tup_features])),
            neck_forward_pitch_deg=float(np.median([x.neck_forward_pitch_deg for x in tup_features])),
            head_shoulder_ratio=float(np.median([x.head_shoulder_ratio for x in tup_features])),
            shoulder_tilt_deg=float(np.median([x.shoulder_tilt_deg for x in tup_features])),
            head_scale_ratio=float(np.median([x.head_scale_ratio for x in tup_features])),
            nose_shoulder_vertical_ratio=float(np.median([x.nose_shoulder_vertical_ratio for x in tup_features])),
        )
        cal_extractor = FeatureExtractor(min_visibility=0.5, baseline=baseline)
        collector = DatasetCollectorV2(
            output_csv=output_csv,
            participant_id=f"mp_subj_{subj_int:02d}",
            device_type=device_type,
            min_interval_sec=0.0,
        )

        for mp_lbl, frame, torso_sag in staged:
            feats = cal_extractor.extract(frame)
            mapped = _classify_multiposture_row(mp_lbl, feats, torso_sag)
            if mapped is None:
                counts["skipped"] += 1
                continue
            label, sub_label = mapped
            collector.set_label(label, sub_label=sub_label)
            if collector.record_sample(feats, frame, force_interval_bypass=True):
                counts[label] += 1
            else:
                counts["skipped"] += 1

    return counts


def main() -> None:
    parser = argparse.ArgumentParser(description="Convert MultiPosture dataset to posture_v2 CSV schema")
    parser.add_argument("--input", default="dataset/external/multiposture/data.csv")
    parser.add_argument("--output", default="dataset/raw/multiposture_v2.csv")
    args = parser.parse_args()
    summary = ingest_multiposture(input_csv=args.input, output_csv=args.output, overwrite=True)
    exported = summary["GOOD"] + summary["WARNING"] + summary["POOR"]
    print(f"[MULTIPOSTURE INGEST] Exported {exported} / {summary['total_read']} samples -> {args.output}")
    print(f"  GOOD={summary['GOOD']} WARNING={summary['WARNING']} POOR={summary['POOR']} skipped={summary['skipped']}")


if __name__ == "__main__":
    main()
