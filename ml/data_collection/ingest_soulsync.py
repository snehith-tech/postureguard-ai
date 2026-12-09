"""PostureGuard - SoulSync MediaPipe Webcam Dataset Ingestor
Converts the public SoulSync sitting posture dataset (6,094 real laptop-webcam
MediaPipe Pose frames across Balanced, Slumped, and Restless states) into the
posture_v2.csv 18-feature + landmark schema.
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

SOULSYNC_JOINTS = [
    "nose",
    "left_shoulder",
    "right_shoulder",
    "left_elbow",
    "right_elbow",
    "left_wrist",
    "right_wrist",
    "left_hip",
    "right_hip",
]

# Target upright (sh_z - nose_z) offset yielding ~10.5 deg sagittal pitch at 640x480
_TARGET_UPRIGHT_DZ = 0.072


def _row_to_frame(
    row: pd.Series,
    z_ratio_bias: float,
    timestamp_sec: float,
    width: int = 640,
    height: int = 480,
) -> PoseFrameLandmarks:
    sh_w = math.hypot(
        (float(row["left_shoulder_x"]) - float(row["right_shoulder_x"])) * (width / height),
        float(row["left_shoulder_y"]) - float(row["right_shoulder_y"]),
    )
    lms: Dict[str, Landmark] = {}
    for name in SOULSYNC_JOINTS:
        z_val = float(row[f"{name}_z"])
        if name == "nose":
            # Compensate Solutions-API image-space nose_z offset proportional to shoulder span
            z_val += z_ratio_bias * max(0.25, sh_w) - _TARGET_UPRIGHT_DZ
        lms[name] = Landmark(
            name=name,
            x=float(row[f"{name}_x"]),
            y=float(row[f"{name}_y"]),
            visibility=float(row[f"{name}_visibility"]),
            z=z_val,
        )
    return PoseFrameLandmarks(
        timestamp=timestamp_sec,
        landmarks=lms,
        frame_width=width,
        frame_height=height,
        world_landmarks={},
    )


def _classify_soulsync_row(
    raw_lbl: int,
    hands_near_face: int,
    feats: PostureFeatures,
) -> Optional[Tuple[str, str]]:
    """Maps SoulSync raw states (0=Balanced, 1=Slumped, 2=Restless) to (label, sub_label)."""
    if not feats.is_valid:
        return None

    if raw_lbl == 0:  # Balanced
        is_clean = (
            feats.neck_inclination_deg < 14.5
            and feats.shoulder_tilt_deg < 6.0
            and feats.head_shoulder_ratio >= 0.35
        )
        return ("GOOD", "GOOD_POSTURE") if is_clean else None

    if raw_lbl == 1:  # Slumped
        is_too_upright = (
            feats.neck_inclination_deg < 11.0
            and feats.neck_forward_pitch_deg < 16.0
            and feats.delta_head_shoulder_ratio > -0.06
            and feats.shoulder_tilt_deg < 5.0
        )
        if is_too_upright:
            return None

        is_poor = (
            feats.neck_inclination_deg >= 22.0
            or feats.neck_forward_pitch_deg >= 25.0
            or feats.delta_head_shoulder_ratio <= -0.15
            or feats.head_shoulder_ratio <= 0.28
            or feats.shoulder_tilt_deg >= 10.0
        )
        if feats.shoulder_tilt_deg >= 8.0 and feats.neck_inclination_deg < 18.0:
            sub = "SHOULDER_TILT"
        elif feats.head_shoulder_ratio <= 0.33 or feats.delta_head_shoulder_ratio <= -0.10:
            sub = "SLOUCHING"
        else:
            sub = "FORWARD_HEAD"
        return ("POOR" if is_poor else "WARNING", sub)

    if raw_lbl == 2:  # Restless
        is_too_upright = (
            feats.neck_inclination_deg < 10.0
            and feats.neck_forward_pitch_deg < 15.0
            and feats.delta_head_shoulder_ratio > -0.06
            and feats.shoulder_tilt_deg < 4.5
            and hands_near_face == 0
        )
        if is_too_upright:
            return None

        is_poor = (
            feats.neck_inclination_deg >= 24.0
            or feats.neck_forward_pitch_deg >= 27.0
            or feats.delta_head_shoulder_ratio <= -0.18
            or feats.head_shoulder_ratio <= 0.25
            or feats.shoulder_tilt_deg >= 10.0
        )
        if feats.shoulder_tilt_deg >= 7.0:
            sub = "SHOULDER_TILT"
        elif feats.neck_inclination_deg >= 16.0:
            sub = "LATERAL_LEAN"
        elif feats.delta_head_shoulder_ratio <= -0.10:
            sub = "SLOUCHING"
        else:
            sub = "FORWARD_HEAD"
        return ("POOR" if is_poor else "WARNING", sub)

    return None


def ingest_soulsync(
    input_csv: str = "dataset/external/soulsync/soulsync_raw_data.csv",
    output_csv: str = "dataset/raw/soulsync_v2.csv",
    overwrite: bool = True,
) -> Dict[str, int]:
    """Converts SoulSync raw CSV into posture_v2 schema rows."""
    if not os.path.exists(input_csv):
        raise FileNotFoundError(f"SoulSync dataset not found: {input_csv}")

    if overwrite and os.path.exists(output_csv):
        os.remove(output_csv)

    raw_df = pd.read_csv(input_csv)
    counts = {"total_read": int(len(raw_df)), "GOOD": 0, "WARNING": 0, "POOR": 0, "skipped": 0}

    balanced_df = raw_df[raw_df["label"] == 0]
    if balanced_df.empty:
        raise ValueError("SoulSync CSV has no Balanced (label=0) rows for baseline alignment.")

    sh_z = 0.5 * (balanced_df["left_shoulder_z"] + balanced_df["right_shoulder_z"])
    bal_sh_w = np.hypot(
        (balanced_df["left_shoulder_x"] - balanced_df["right_shoulder_x"]) * (640.0 / 480.0),
        balanced_df["left_shoulder_y"] - balanced_df["right_shoulder_y"],
    ).clip(lower=0.25)
    z_ratio_bias = float(((sh_z - balanced_df["nose_z"]) / bal_sh_w).median())

    uncal_ext = FeatureExtractor(min_visibility=0.5)
    ts_cursor = 1710000000.0
    staged: List[Tuple[int, int, PoseFrameLandmarks]] = []
    bal_feats: List[PostureFeatures] = []

    for _, row in raw_df.iterrows():
        ts_cursor += 0.1
        frame = _row_to_frame(row, z_ratio_bias=z_ratio_bias, timestamp_sec=ts_cursor)
        f0 = uncal_ext.extract(frame)
        raw_lbl = int(row["label"])
        hands_near = int(row.get("hands_near_face", 0))
        if raw_lbl == 0 and f0.is_valid:
            bal_feats.append(f0)
        staged.append((raw_lbl, hands_near, frame))

    baseline = CalibrationBaseline(
        neck_inclination_deg=float(np.median([x.neck_inclination_deg for x in bal_feats])),
        neck_forward_pitch_deg=float(np.median([x.neck_forward_pitch_deg for x in bal_feats])),
        head_shoulder_ratio=float(np.median([x.head_shoulder_ratio for x in bal_feats])),
        shoulder_tilt_deg=float(np.median([x.shoulder_tilt_deg for x in bal_feats])),
        head_scale_ratio=float(np.median([x.head_scale_ratio for x in bal_feats])),
        nose_shoulder_vertical_ratio=float(np.median([x.nose_shoulder_vertical_ratio for x in bal_feats])),
    )
    cal_ext = FeatureExtractor(min_visibility=0.5, baseline=baseline)

    collector = DatasetCollectorV2(
        output_csv=output_csv,
        participant_id="soulsync_user_01",
        device_type="laptop_webcam_soulsync",
        min_interval_sec=0.0,
    )
    collector.is_calibrated = True

    for raw_lbl, hands_near, frame in staged:
        feats = cal_ext.extract(frame)
        mapped = _classify_soulsync_row(raw_lbl, hands_near, feats)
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
    parser = argparse.ArgumentParser(description="Convert SoulSync dataset to posture_v2 CSV schema")
    parser.add_argument("--input", default="dataset/external/soulsync/soulsync_raw_data.csv")
    parser.add_argument("--output", default="dataset/raw/soulsync_v2.csv")
    args = parser.parse_args()
    summary = ingest_soulsync(input_csv=args.input, output_csv=args.output, overwrite=True)
    exported = summary["GOOD"] + summary["WARNING"] + summary["POOR"]
    print(f"[SOULSYNC INGEST] Exported {exported} / {summary['total_read']} samples -> {args.output}")
    print(f"  GOOD={summary['GOOD']} WARNING={summary['WARNING']} POOR={summary['POOR']} skipped={summary['skipped']}")


if __name__ == "__main__":
    main()
