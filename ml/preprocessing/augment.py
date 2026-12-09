"""PostureGuard - Train-Only Landmark Augmentation & Biomechanical Laptop Baseline
Provides physics-aware landmark augmentation (mirroring, jitter, desk-occlusion masking)
for real recorded sessions, plus a realistic multi-condition laptop ergonomic baseline generator.
"""

import json
import math
import os
import random
import sys
from typing import Any, Dict, List, Optional

import numpy as np
import pandas as pd

_this_dir = os.path.abspath(os.path.dirname(__file__))
_root_dir = os.path.abspath(os.path.join(_this_dir, "../.."))
_cv_dir = os.path.join(_root_dir, "computer_vision")

for p in [_root_dir, _cv_dir, _this_dir]:
    if p not in sys.path:
        sys.path.insert(0, p)

from features import CalibrationBaseline, FeatureExtractor, PostureFeatures
from landmarks import Landmark, PoseFrameLandmarks
from preprocess import EXTENDED_FEATURE_COLUMNS

SWAP_PAIRS = [
    ("left_eye", "right_eye"),
    ("left_ear", "right_ear"),
    ("left_shoulder", "right_shoulder"),
    ("left_elbow", "right_elbow"),
    ("left_wrist", "right_wrist"),
    ("left_hip", "right_hip"),
]


def _dict_to_landmarks(raw_dict: Dict[str, Dict[str, Any]]) -> Dict[str, Landmark]:
    return {
        name: Landmark(
            name=name,
            x=float(v["x"]),
            y=float(v["y"]),
            z=float(v.get("z", 0.0)),
            visibility=float(v.get("visibility", 1.0)),
        )
        for name, v in raw_dict.items()
    }


def _flip_lm_dict(lms: Dict[str, Landmark], is_world: bool = False) -> Dict[str, Landmark]:
    flipped: Dict[str, Landmark] = {}
    name_map = {}
    for l_name, r_name in SWAP_PAIRS:
        name_map[l_name] = r_name
        name_map[r_name] = l_name

    for name, lm in lms.items():
        new_name = name_map.get(name, name)
        new_x = -lm.x if is_world else (1.0 - lm.x)
        flipped[new_name] = Landmark(
            name=new_name,
            x=new_x,
            y=lm.y,
            z=lm.z,
            visibility=lm.visibility,
        )
    return flipped


def _jitter_lm_dict(
    lms: Dict[str, Landmark], rng: random.Random, sigma: float = 0.004
) -> Dict[str, Landmark]:
    jittered: Dict[str, Landmark] = {}
    for name, lm in lms.items():
        jittered[name] = Landmark(
            name=name,
            x=lm.x + rng.gauss(0.0, sigma),
            y=lm.y + rng.gauss(0.0, sigma),
            z=lm.z + rng.gauss(0.0, sigma),
            visibility=lm.visibility,
        )
    return jittered


def _scale_lm_dict(lms: Dict[str, Landmark], scale: float, is_world: bool = False) -> Dict[str, Landmark]:
    """Scales coordinates around body/frame center to simulate sitting closer/further from webcam."""
    if is_world:
        return {
            k: Landmark(name=k, x=lm.x, y=lm.y, z=lm.z, visibility=lm.visibility)
            for k, lm in lms.items()
        }
    return {
        k: Landmark(
            name=k,
            x=0.5 + (lm.x - 0.5) * scale,
            y=0.5 + (lm.y - 0.5) * scale,
            z=lm.z * scale,
            visibility=lm.visibility,
        )
        for k, lm in lms.items()
    }


def _mask_desk_occlusion(lms: Dict[str, Landmark], drop_hips: bool, drop_arms: bool) -> Dict[str, Landmark]:
    masked = dict(lms)
    if drop_hips:
        for k in ("left_hip", "right_hip"):
            if k in masked:
                lm = masked[k]
                masked[k] = Landmark(name=k, x=lm.x, y=lm.y, z=lm.z, visibility=0.1)
    if drop_arms:
        for k in ("left_elbow", "right_elbow", "left_wrist", "right_wrist"):
            if k in masked:
                lm = masked[k]
                masked[k] = Landmark(name=k, x=lm.x, y=lm.y, z=lm.z, visibility=0.1)
    return masked


def assign_temporal_segment_groups(
    df: pd.DataFrame,
    max_segment_len: int = 160,
    purge_gap: int = 10,
) -> pd.DataFrame:
    """Assigns leak-free group IDs to contiguous posture segments for single-session recordings.

    If a session contains long contiguous segments (e.g. > 160 frames of GOOD), splits them
    into sub-blocks separated by a dropped purge buffer so adjacent frames cannot leak
    between train and held-out test splits.
    """
    out = df.copy().reset_index(drop=True)
    if "session_id" not in out.columns:
        out["eval_group"] = out.get("participant_id", "g0")
        return out

    keep_mask = [True] * len(out)
    eval_groups: List[str] = [""] * len(out)

    # Only segment real single-session streams; multi-participant synthetic profiles keep participant_id
    group_counter = 0
    for sid, idxs in out.groupby("session_id", sort=False).groups.items():
        idx_list = list(idxs)
        pid = str(out.loc[idx_list[0], "participant_id"]) if "participant_id" in out.columns else str(sid)
        if out["participant_id"].nunique() > 1 and (
            str(pid).startswith("bio_user_")
            or str(pid).startswith("mp_subj_")
            or str(pid).startswith("op_subj_")
        ):
            for i in idx_list:
                eval_groups[i] = pid
            continue

        # Walk contiguous (label, sub_label) runs
        runs: List[List[int]] = []
        cur_run: List[int] = [idx_list[0]]
        for idx in idx_list[1:]:
            prev = cur_run[-1]
            same_lbl = out.loc[idx, "label"] == out.loc[prev, "label"]
            same_sub = (
                out.loc[idx, "sub_label"] == out.loc[prev, "sub_label"]
                if "sub_label" in out.columns
                else True
            )
            if same_lbl and same_sub:
                cur_run.append(idx)
            else:
                runs.append(cur_run)
                cur_run = [idx]
        runs.append(cur_run)

        for run in runs:
            if len(run) <= max_segment_len:
                gname = f"{pid}_seg_{group_counter:03d}"
                group_counter += 1
                for i in run:
                    eval_groups[i] = gname
            else:
                # Split long run into chunks separated by purge_gap dropped frames
                pos = 0
                while pos < len(run):
                    chunk = run[pos : pos + max_segment_len]
                    if len(chunk) >= 15:
                        gname = f"{pid}_seg_{group_counter:03d}"
                        group_counter += 1
                        for i in chunk:
                            eval_groups[i] = gname
                    else:
                        for i in chunk:
                            keep_mask[i] = False
                    purge_end = min(len(run), pos + max_segment_len + purge_gap)
                    for p_idx in range(pos + max_segment_len, purge_end):
                        keep_mask[run[p_idx]] = False
                    pos = purge_end

    out["eval_group"] = eval_groups
    return out[keep_mask].reset_index(drop=True)


def augment_v2_training_rows(
    train_df: pd.DataFrame,
    seed: int = 42,
    copies_per_row: int = 2,
) -> pd.DataFrame:
    """Applies train-only landmark augmentation (mirror, jitter, desk occlusion) to rows with landmarks_json."""
    if "landmarks_json" not in train_df.columns:
        return train_df

    rng = random.Random(seed)
    augmented_rows: List[Dict[str, Any]] = []

    for _, row in train_df.iterrows():
        raw_json = row.get("landmarks_json")
        if not isinstance(raw_json, str) or not raw_json.strip():
            continue
        try:
            lm_data = json.loads(raw_json)
            w_raw = row.get("world_landmarks_json")
            w_data = json.loads(w_raw) if isinstance(w_raw, str) and w_raw.strip() else {}
        except Exception:
            continue

        fw = int(row.get("frame_width", 1280) or 1280)
        fh = int(row.get("frame_height", 720) or 720)
        base_lms = _dict_to_landmarks(lm_data)
        base_wlms = _dict_to_landmarks(w_data) if w_data else {}

        # Recover session calibration baseline from (raw - delta) when calibrated
        is_cal = int(row.get("is_calibrated", 0) or 0) == 1
        baseline = None
        if is_cal:
            baseline = CalibrationBaseline(
                neck_forward_pitch_deg=float(row.get("neck_forward_pitch_deg", 0.0))
                - float(row.get("delta_neck_pitch_deg", 0.0)),
                head_shoulder_ratio=float(row.get("head_shoulder_ratio", 0.45))
                - float(row.get("delta_head_shoulder_ratio", 0.0)),
                shoulder_tilt_deg=float(row.get("shoulder_tilt_deg", 0.0))
                - float(row.get("delta_shoulder_tilt_deg", 0.0)),
            )
        extractor = FeatureExtractor(min_visibility=0.5, baseline=baseline)

        for copy_idx in range(copies_per_row):
            do_flip = copy_idx % 2 == 0
            needs_hips_for_label = (
                str(row.get("sub_label", "")) == "LATERAL_LEAN"
                and float(row.get("shoulder_tilt_deg", 0.0)) < 8.0
                and float(row.get("torso_inclination_deg", 0.0)) >= 12.0
            )
            do_hide_hips = False if needs_hips_for_label else (rng.random() < 0.45)
            do_hide_arms = rng.random() < 0.40
            cam_scale = rng.uniform(0.72, 1.12)

            aug_lms = _flip_lm_dict(base_lms, is_world=False) if do_flip else dict(base_lms)
            aug_wlms = _flip_lm_dict(base_wlms, is_world=True) if (do_flip and base_wlms) else dict(base_wlms)

            aug_lms = _scale_lm_dict(aug_lms, cam_scale, is_world=False)
            aug_lms = _jitter_lm_dict(aug_lms, rng, sigma=0.004)
            aug_lms = _mask_desk_occlusion(aug_lms, drop_hips=do_hide_hips, drop_arms=do_hide_arms)
            if aug_wlms:
                aug_wlms = _jitter_lm_dict(aug_wlms, rng, sigma=0.004)
                aug_wlms = _mask_desk_occlusion(aug_wlms, drop_hips=do_hide_hips, drop_arms=do_hide_arms)

            flms = PoseFrameLandmarks(
                landmarks=aug_lms,
                frame_width=fw,
                frame_height=fh,
                world_landmarks=aug_wlms,
            )
            feats = extractor.extract(flms)
            if not feats.is_valid:
                continue

            new_row = dict(row)
            feat_map = feats.to_dict()
            for col in EXTENDED_FEATURE_COLUMNS:
                if col in feat_map:
                    new_row[col] = feat_map[col]
            augmented_rows.append(new_row)

    if not augmented_rows:
        return train_df
    aug_df = pd.DataFrame(augmented_rows)
    return pd.concat([train_df, aug_df], ignore_index=True)


def generate_laptop_baseline_dataset(
    n_participants: int = 12,
    samples_per_class_per_user: int = 65,
    seed: int = 42,
) -> pd.DataFrame:
    """Generates a multi-condition, boundary-overlapping laptop webcam biomechanical dataset.

    Covers:
    - Front-facing text neck (elevated 3D neck_forward_pitch_deg & head_scale_ratio even with low 2D neck_inclination_deg)
    - Desk-occluded framing (~45% hips_visible=0, arms_visible=0)
    - Realistic MediaPipe jitter and overlapping class boundaries around 13-17 deg and 22-27 deg
    - Calibrated vs uncalibrated sessions
    """
    rng = np.random.default_rng(seed)
    rows: List[Dict[str, Any]] = []

    for u_idx in range(1, n_participants + 1):
        pid = f"bio_user_{u_idx:02d}"
        # Individual anatomical & camera-tilt baseline (eye-level to low tilted laptop lid)
        base_ratio = float(rng.uniform(0.38, 0.65))
        base_pitch = float(rng.uniform(3.0, 15.5))
        base_scale = float(rng.uniform(0.20, 0.28))
        sh_width = float(rng.uniform(0.22, 0.65))
        is_calibrated = bool(rng.random() < 0.70)

        for cls_name in ("GOOD", "WARNING", "POOR"):
            sid = f"{pid}_{cls_name.lower()}"
            for _ in range(samples_per_class_per_user):
                hips_vis = 0.0 if rng.random() < 0.50 else 1.0
                arms_vis = 0.0 if rng.random() < 0.45 else 1.0
                frame_sh_width = float(np.clip(sh_width + rng.normal(0.0, 0.03), 0.18, 0.72))

                if cls_name == "GOOD":
                    # Upright sitting with natural small movement across camera heights
                    neck_2d = float(np.clip(rng.normal(4.5, 2.8), 0.2, 13.5))
                    pitch_3d = float(np.clip(base_pitch + rng.normal(0.0, 3.2), 0.0, 18.0))
                    sh_tilt = float(np.clip(rng.normal(2.0, 1.2), 0.0, 4.9))
                    ratio = float(np.clip(base_ratio + rng.normal(0.0, 0.025), 0.36, 0.69))
                    torso = float(np.clip(rng.normal(4.0, 2.5), 0.0, 11.2)) if hips_vis else 0.0
                    lat_lean = float(np.clip(rng.normal(0.012, 0.008), 0.0, 0.038)) if hips_vis else 0.0
                    l_elb = float(np.clip(rng.normal(94.0, 9.0), 72.0, 128.0)) if arms_vis else 90.0
                    r_elb = float(np.clip(rng.normal(94.0, 9.0), 72.0, 128.0)) if arms_vis else 90.0

                elif cls_name == "WARNING":
                    # Diverse mild-to-moderate issues (front text neck, slouch, tilt/lean, arm strain, or 2D-only lateral)
                    mode = str(rng.choice(["fwd_head_3d", "slouch", "tilt_lean", "arm_strain", "lateral_2d"]))
                    neck_2d = float(np.clip(rng.normal(10.0, 4.5), 1.0, 23.0))
                    pitch_3d = float(np.clip(base_pitch + rng.uniform(8.0, 15.0), 14.0, 29.0))
                    sh_tilt = float(np.clip(rng.normal(3.2, 1.8), 0.0, 9.5))
                    ratio = float(np.clip(base_ratio - rng.uniform(0.06, 0.14), 0.28, 0.54))
                    torso = float(np.clip(rng.normal(13.5, 3.5), 4.0, 21.0)) if hips_vis else 0.0
                    lat_lean = float(np.clip(rng.normal(0.025, 0.014), 0.0, 0.068)) if hips_vis else 0.0
                    l_elb = float(np.clip(rng.normal(85.0, 12.0), 58.0, 145.0)) if arms_vis else 90.0
                    r_elb = float(np.clip(rng.normal(88.0, 12.0), 58.0, 145.0)) if arms_vis else 90.0

                    if mode == "fwd_head_3d":
                        neck_2d = float(np.clip(rng.normal(5.5, 2.8), 0.5, 13.0))
                        pitch_3d = float(np.clip(base_pitch + rng.uniform(10.0, 16.0), 15.0, 30.0))
                        ratio = float(np.clip(base_ratio - rng.uniform(0.06, 0.13), 0.30, 0.53))
                    elif mode == "lateral_2d":
                        neck_2d = float(np.clip(rng.normal(18.5, 2.2), 15.2, 23.5))
                        pitch_3d = 0.0
                        ratio = float(np.clip(base_ratio - rng.uniform(0.0, 0.04), 0.37, 0.62))
                    elif mode == "slouch":
                        ratio = float(np.clip(base_ratio - rng.uniform(0.10, 0.16), 0.28, 0.48))
                        torso = float(np.clip(rng.normal(16.5, 2.5), 12.0, 21.5)) if hips_vis else 0.0
                    elif mode == "tilt_lean":
                        sh_tilt = float(np.clip(rng.normal(7.2, 1.4), 5.0, 9.8))
                        lat_lean = float(np.clip(rng.normal(0.055, 0.01), 0.042, 0.08)) if hips_vis else 0.0
                    elif mode == "arm_strain":
                        arms_vis = 1.0
                        l_elb = float(rng.choice([rng.uniform(52, 69), rng.uniform(136, 155)]))

                else:  # POOR
                    mode = str(rng.choice(["severe_fwd_3d", "severe_slouch", "severe_tilt", "slump_back", "lateral_2d_poor"]))
                    neck_2d = float(np.clip(rng.normal(20.0, 6.5), 3.0, 48.0))
                    pitch_3d = float(np.clip(base_pitch + rng.uniform(19.0, 38.0), 25.0, 56.0))
                    sh_tilt = float(np.clip(rng.normal(6.5, 3.5), 0.5, 19.0))
                    ratio = float(np.clip(base_ratio - rng.uniform(0.15, 0.28), 0.14, 0.46))
                    torso = float(np.clip(rng.normal(26.0, 4.5), 16.0, 42.0)) if hips_vis else 0.0
                    lat_lean = float(np.clip(rng.normal(0.065, 0.02), 0.02, 0.14)) if hips_vis else 0.0
                    l_elb = float(np.clip(rng.normal(65.0, 15.0), 35.0, 160.0)) if arms_vis else 90.0
                    r_elb = float(np.clip(rng.normal(72.0, 15.0), 35.0, 160.0)) if arms_vis else 90.0

                    if mode == "severe_fwd_3d":
                        neck_2d = float(np.clip(rng.normal(7.5, 3.8), 0.5, 15.0))
                        pitch_3d = float(np.clip(base_pitch + rng.uniform(22.0, 38.0), 27.0, 56.0))
                        ratio = float(np.clip(base_ratio - rng.uniform(0.15, 0.27), 0.16, 0.45))
                    elif mode == "lateral_2d_poor":
                        neck_2d = float(np.clip(rng.normal(31.0, 4.0), 25.5, 44.0))
                        pitch_3d = 0.0
                        torso = float(np.clip(rng.normal(25.0, 3.0), 20.0, 34.0)) if hips_vis else 0.0
                    elif mode == "severe_slouch":
                        ratio = float(np.clip(base_ratio - rng.uniform(0.18, 0.30), 0.12, 0.40))
                        torso = float(np.clip(rng.normal(28.0, 4.0), 22.0, 42.0)) if hips_vis else 0.0
                    elif mode == "slump_back":
                        # Sliding down/back into chair: noticeable head drop + torso recline
                        neck_2d = float(np.clip(rng.normal(5.0, 2.5), 0.5, 12.0))
                        pitch_3d = float(np.clip(base_pitch + rng.normal(2.0, 3.5), 4.0, 20.0))
                        ratio = float(np.clip(base_ratio - rng.uniform(0.14, 0.24), 0.18, 0.36))
                        torso = float(np.clip(rng.normal(24.0, 3.5), 20.0, 36.0)) if hips_vis else 0.0
                    elif mode == "severe_tilt":
                        sh_tilt = float(np.clip(rng.normal(13.5, 2.4), 10.0, 22.0))
                        lat_lean = float(np.clip(rng.normal(0.095, 0.02), 0.05, 0.16)) if hips_vis else 0.0

                # Derive physically coupled depth, head-scale, nose-ratio, and asymmetry features
                pitch_rad = math.radians(pitch_3d)
                head_depth_ratio = (
                    0.0
                    if pitch_3d == 0.0
                    else float(np.clip(ratio * math.tan(pitch_rad) + rng.normal(0.0, 0.02), -0.08, 0.90))
                )
                head_scale = float(
                    np.clip(base_scale * (1.0 + 0.65 * max(0.0, head_depth_ratio)) + rng.normal(0.0, 0.015), 0.16, 0.65)
                )
                nose_ratio = float(np.clip(ratio + rng.normal(0.05, 0.025), 0.10, 0.78))
                sh_height_diff = math.sin(math.radians(sh_tilt))
                elb_diff = abs(l_elb - r_elb) / 180.0
                asym = float(np.clip(sh_height_diff * 0.7 + elb_diff * 0.3 + rng.normal(0.02, 0.01), 0.0, 1.0))

                d_pitch = float(pitch_3d - base_pitch) if is_calibrated else 0.0
                d_ratio = float(ratio - base_ratio) if is_calibrated else 0.0
                d_tilt = float(sh_tilt - 1.5) if is_calibrated else 0.0

                rows.append(
                    {
                        "timestamp": "2026-12-04T00:00:00Z",
                        "session_id": sid,
                        "participant_id": pid,
                        "neck_inclination_deg": round(neck_2d, 2),
                        "shoulder_tilt_deg": round(sh_tilt, 2),
                        "torso_inclination_deg": round(torso, 2),
                        "torso_lateral_lean": round(lat_lean, 4),
                        "left_elbow_angle_deg": round(l_elb, 2),
                        "right_elbow_angle_deg": round(r_elb, 2),
                        "shoulder_width_norm": round(frame_sh_width, 4),
                        "head_shoulder_ratio": round(ratio, 4),
                        "body_asymmetry_score": round(asym, 4),
                        "neck_forward_pitch_deg": round(pitch_3d, 2),
                        "head_depth_ratio": round(head_depth_ratio, 4),
                        "head_scale_ratio": round(head_scale, 4),
                        "nose_shoulder_vertical_ratio": round(nose_ratio, 4),
                        "hips_visible": hips_vis,
                        "arms_visible": arms_vis,
                        "delta_neck_pitch_deg": round(d_pitch, 2),
                        "delta_head_shoulder_ratio": round(d_ratio, 4),
                        "delta_shoulder_tilt_deg": round(d_tilt, 2),
                        "mean_visibility": round(float(rng.uniform(0.84, 0.99)), 4),
                        "duration_in_posture_sec": round(float(rng.uniform(2.0, 120.0)), 2),
                        "label": cls_name,
                        "data_source": "biomechanical_baseline",
                    }
                )

    return pd.DataFrame(rows)
