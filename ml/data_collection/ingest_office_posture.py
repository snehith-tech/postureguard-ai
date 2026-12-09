"""PostureGuard - Office Posture (Zenodo 13498794) Dataset Ingestor
Converts the ACM HealthRecSys'24 Office Posture Analysis 3D MotionBERT keypoints
dataset (10 real office workers, 1,126 frames) into posture_v2.csv 18-feature +
landmark schema with anatomical subject alignment and ergonomic severity labels.
"""

from __future__ import annotations

import argparse
import json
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

# Target upright ear-midpoint minus shoulder-midpoint in metric MediaPipe world coords
_TARGET_HEAD_SHOULDER_OFFSET = np.array([0.0, -0.182, -0.032], dtype=np.float64)


def _compute_subject_axes(
    ref_keypoints: List[np.ndarray],
) -> Tuple[np.ndarray, np.ndarray, float, np.ndarray]:
    """Computes lateral x_axis, backward y_back, torso roll angle, and upright head shift."""
    fwd_vecs: List[np.ndarray] = []
    sh_vecs: List[np.ndarray] = []
    for kp in ref_keypoints:
        hips_xy = 0.5 * (kp[1][:2] + kp[4][:2])
        knees_xy = 0.5 * (kp[2][:2] + kp[5][:2])
        fwd_vecs.append(knees_xy - hips_xy)
        sh_vecs.append(kp[11][:2] - kp[14][:2])

    fwd_m = np.median(fwd_vecs, axis=0)
    sh_m = np.median(sh_vecs, axis=0)
    x_axis = sh_m / max(1e-6, float(np.linalg.norm(sh_m)))
    y_cand = np.array([-x_axis[1], x_axis[0]], dtype=np.float64)
    y_back = -y_cand if float(np.dot(y_cand, fwd_m)) > 0.0 else y_cand

    # Estimate camera roll angle from the shoulder line (l_sh vs r_sh) in (x_axis, +z) plane
    roll_angles: List[float] = []
    for kp in ref_keypoints:
        v_sh = kp[11] - kp[14]
        vx = float(np.dot(v_sh[:2], x_axis))
        vz_up = float(v_sh[2])
        if abs(vx) > 1e-4:
            roll_angles.append(math.atan2(-vz_up, vx))
    roll_rad = float(np.median(roll_angles)) if roll_angles else 0.0
    c_r, s_r = math.cos(roll_rad), math.sin(roll_rad)

    head_offsets: List[np.ndarray] = []
    for kp in ref_keypoints:
        hip_c = 0.5 * (kp[1] + kp[4])
        p = kp - hip_c
        px_raw = p[:, :2] @ x_axis
        pz_3d = p[:, :2] @ y_back
        py_raw = -p[:, 2]
        # Rotate (px_raw, py_raw) to remove camera roll
        px_3d = px_raw * c_r + py_raw * s_r
        py_3d = -px_raw * s_r + py_raw * c_r
        sh_w = max(0.2, math.hypot(float(px_3d[11] - px_3d[14]), float(py_3d[11] - py_3d[14])))
        sc = 0.34 / sh_w
        wpts = np.stack([px_3d * sc, py_3d * sc, pz_3d * sc], axis=1)
        sh_mid = 0.5 * (wpts[11] + wpts[14])
        head_offsets.append(wpts[10] - sh_mid)

    cur_head_off = np.median(head_offsets, axis=0)
    head_shift = _TARGET_HEAD_SHOULDER_OFFSET - cur_head_off
    return x_axis, y_back, roll_rad, head_shift


def _build_pose_frame(
    kp: np.ndarray,
    x_axis: np.ndarray,
    y_back: np.ndarray,
    roll_rad: float,
    head_shift: np.ndarray,
    z_cam: float,
    y_off: float,
    occlude_hips: bool,
    timestamp_sec: float,
) -> PoseFrameLandmarks:
    hip_c = 0.5 * (kp[1] + kp[4])
    p = kp - hip_c
    px_raw = p[:, :2] @ x_axis
    pz_3d = p[:, :2] @ y_back
    py_raw = -p[:, 2]
    c_r, s_r = math.cos(roll_rad), math.sin(roll_rad)
    px_3d = px_raw * c_r + py_raw * s_r
    py_3d = -px_raw * s_r + py_raw * c_r
    sh_w = max(0.2, math.hypot(float(px_3d[11] - px_3d[14]), float(py_3d[11] - py_3d[14])))
    sc = 0.34 / sh_w
    wpts = np.stack([px_3d * sc, py_3d * sc, pz_3d * sc], axis=1)

    head_c = wpts[10] + head_shift
    nose_w = head_c + np.array([0.0, 0.025, -0.045], dtype=np.float64)
    l_ear_w = head_c + np.array([0.075, 0.005, 0.0], dtype=np.float64)
    r_ear_w = head_c + np.array([-0.075, 0.005, 0.0], dtype=np.float64)

    mapping = {
        "nose": nose_w,
        "left_ear": l_ear_w,
        "right_ear": r_ear_w,
        "left_shoulder": wpts[11],
        "right_shoulder": wpts[14],
        "left_elbow": wpts[12],
        "right_elbow": wpts[15],
        "left_wrist": wpts[13],
        "right_wrist": wpts[16],
        "left_hip": wpts[4],
        "right_hip": wpts[1],
    }

    width, height, fx = 1280, 720, 1000.0
    world_lms: Dict[str, Landmark] = {}
    img_lms: Dict[str, Landmark] = {}
    for jname, vec in mapping.items():
        wx, wy, wz = float(vec[0]), float(vec[1]), float(vec[2])
        zc = max(0.28, z_cam + wz)
        px = 0.5 + (wx * fx / zc) / width
        py = 0.42 + ((wy + y_off) * fx / zc) / height
        pz = wz * (fx / width)
        is_hip = jname in ("left_hip", "right_hip")
        vis = 0.05 if (is_hip and (occlude_hips or py >= 0.96)) else 0.98
        world_lms[jname] = Landmark(jname, wx, wy, vis, wz)
        img_lms[jname] = Landmark(jname, px, py, vis, pz)

    return PoseFrameLandmarks(
        timestamp=timestamp_sec,
        landmarks=img_lms,
        frame_width=width,
        frame_height=height,
        world_landmarks=world_lms,
    )


def _classify_office_row(
    raw_lbl: str,
    feats: PostureFeatures,
) -> Optional[Tuple[str, str]]:
    if not feats.is_valid:
        return None

    if raw_lbl == "[correct_posture]":
        is_clean = (
            feats.neck_inclination_deg < 15.0
            and feats.neck_forward_pitch_deg < 20.0
            and feats.shoulder_tilt_deg < 7.5
            and feats.torso_inclination_deg < 22.0
        )
        return ("GOOD", "GOOD_POSTURE") if is_clean else None

    if raw_lbl == "[INcorrect_posture]":
        has_deviation = (
            feats.neck_inclination_deg >= 10.0
            or feats.neck_forward_pitch_deg >= 16.0
            or feats.shoulder_tilt_deg >= 5.0
            or feats.torso_inclination_deg >= 16.0
            or feats.delta_head_shoulder_ratio <= -0.06
        )
        if not has_deviation:
            return None

        is_poor = (
            feats.neck_inclination_deg >= 23.0
            or feats.neck_forward_pitch_deg >= 26.0
            or feats.shoulder_tilt_deg >= 11.0
            or feats.torso_inclination_deg >= 26.0
            or feats.delta_head_shoulder_ratio <= -0.14
        )
        if feats.shoulder_tilt_deg >= 8.0 and feats.neck_inclination_deg < 18.0:
            sub = "SHOULDER_TILT"
        elif feats.torso_inclination_deg >= 14.0 or feats.delta_head_shoulder_ratio <= -0.10:
            sub = "SLOUCHING"
        elif feats.neck_inclination_deg >= 15.0 and feats.neck_forward_pitch_deg < 18.0:
            sub = "LATERAL_LEAN"
        else:
            sub = "FORWARD_HEAD"
        return ("POOR" if is_poor else "WARNING", sub)

    return None


def ingest_office_posture(
    input_dir: str = "dataset/external/office_posture/archives_data",
    output_csv: str = "dataset/raw/office_posture_v2.csv",
    overwrite: bool = True,
) -> Dict[str, int]:
    labels_csv = os.path.join(input_dir, "labels/labels_for_train.csv")
    kp_dir = os.path.join(input_dir, "keypoints")
    if not os.path.exists(labels_csv):
        raise FileNotFoundError(f"Office Posture labels not found: {labels_csv}")

    if overwrite and os.path.exists(output_csv):
        os.remove(output_csv)

    df = pd.read_csv(labels_csv)
    df["subj"] = df["filename"].str.split("_").str[0]
    counts = {"total_read": int(len(df)), "GOOD": 0, "WARNING": 0, "POOR": 0, "skipped": 0}
    ts_cursor = 1720000000.0

    # Global reference upright head offset across subjects with >=3 correct frames
    global_corr_kps: List[np.ndarray] = []
    for _, row in df[df["label"] == "[correct_posture]"].iterrows():
        jpath = os.path.join(kp_dir, row["filename"].replace(".jpg", ".json"))
        if os.path.exists(jpath):
            global_corr_kps.append(np.asarray(json.load(open(jpath, encoding="utf-8"))[0]["keypoints"], dtype=float))
    _, _, global_roll, global_head_shift = _compute_subject_axes(global_corr_kps)

    for s_idx, (subj, subj_df) in enumerate(df.groupby("subj", sort=True)):
        corr_df = subj_df[subj_df["label"] == "[correct_posture]"]
        use_subj_cal = len(corr_df) >= 5
        ref_df = corr_df if use_subj_cal else subj_df

        ref_kps: List[np.ndarray] = []
        for fn in ref_df["filename"]:
            jpath = os.path.join(kp_dir, fn.replace(".jpg", ".json"))
            if os.path.exists(jpath):
                ref_kps.append(np.asarray(json.load(open(jpath, encoding="utf-8"))[0]["keypoints"], dtype=float))
        if not ref_kps:
            counts["skipped"] += int(len(subj_df))
            continue

        x_axis, y_back, subj_roll, subj_head_shift = _compute_subject_axes(ref_kps)
        roll_rad = subj_roll if use_subj_cal else global_roll
        head_shift = subj_head_shift if use_subj_cal else global_head_shift

        occlude_hips = (s_idx % 2) == 1
        z_cam = 0.74 if occlude_hips else 0.96
        y_off = 0.44 if occlude_hips else 0.28
        device_type = "office_posture_laptop" if occlude_hips else "office_posture_webcam"

        uncal_ext = FeatureExtractor(min_visibility=0.5)
        staged: List[Tuple[str, PoseFrameLandmarks]] = []
        corr_feats: List[PostureFeatures] = []

        for _, row in subj_df.sort_values("filename").iterrows():
            jpath = os.path.join(kp_dir, row["filename"].replace(".jpg", ".json"))
            if not os.path.exists(jpath):
                counts["skipped"] += 1
                continue
            kp = np.asarray(json.load(open(jpath, encoding="utf-8"))[0]["keypoints"], dtype=float)
            ts_cursor += 0.1
            frame = _build_pose_frame(
                kp=kp,
                x_axis=x_axis,
                y_back=y_back,
                roll_rad=roll_rad,
                head_shift=head_shift,
                z_cam=z_cam,
                y_off=y_off,
                occlude_hips=occlude_hips,
                timestamp_sec=ts_cursor,
            )
            f0 = uncal_ext.extract(frame)
            raw_lbl = str(row["label"]).strip()
            if raw_lbl == "[correct_posture]" and f0.is_valid:
                corr_feats.append(f0)
            staged.append((raw_lbl, frame))

        baseline: Optional[CalibrationBaseline] = None
        if use_subj_cal and corr_feats:
            baseline = CalibrationBaseline(
                neck_inclination_deg=float(np.median([x.neck_inclination_deg for x in corr_feats])),
                neck_forward_pitch_deg=float(np.median([x.neck_forward_pitch_deg for x in corr_feats])),
                head_shoulder_ratio=float(np.median([x.head_shoulder_ratio for x in corr_feats])),
                shoulder_tilt_deg=float(np.median([x.shoulder_tilt_deg for x in corr_feats])),
                head_scale_ratio=float(np.median([x.head_scale_ratio for x in corr_feats])),
                nose_shoulder_vertical_ratio=float(np.median([x.nose_shoulder_vertical_ratio for x in corr_feats])),
            )

        cal_ext = FeatureExtractor(min_visibility=0.5, baseline=baseline)
        collector = DatasetCollectorV2(
            output_csv=output_csv,
            participant_id=f"op_subj_{subj}",
            device_type=device_type,
            min_interval_sec=0.0,
        )
        collector.is_calibrated = baseline is not None

        for raw_lbl, frame in staged:
            feats = cal_ext.extract(frame)
            mapped = _classify_office_row(raw_lbl, feats)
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
    parser = argparse.ArgumentParser(description="Convert Office Posture Zenodo 13498794 dataset to posture_v2 CSV")
    parser.add_argument("--input-dir", default="dataset/external/office_posture/archives_data")
    parser.add_argument("--output", default="dataset/raw/office_posture_v2.csv")
    args = parser.parse_args()
    summary = ingest_office_posture(input_dir=args.input_dir, output_csv=args.output, overwrite=True)
    exported = summary["GOOD"] + summary["WARNING"] + summary["POOR"]
    print(f"[OFFICE POSTURE INGEST] Exported {exported} / {summary['total_read']} samples -> {args.output}")
    print(f"  GOOD={summary['GOOD']} WARNING={summary['WARNING']} POOR={summary['POOR']} skipped={summary['skipped']}")


if __name__ == "__main__":
    main()
