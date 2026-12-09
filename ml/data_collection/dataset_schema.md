# PostureGuard — Dataset Schema Specification

## 1. Overview
This document specifies the raw dataset schema captured by `ml/data_collection/collect_data.py` for training and evaluating machine learning posture classification models. The dataset is stored as a CSV file at `dataset/raw/posture_data.csv`.

---

## 2. Target Classes
PostureGuard classifies sitting computer workstation posture into three supervised target classes:

| Class Label | Description | Workstation Context |
| :--- | :--- | :--- |
| **`GOOD`** | Neutral, ergonomic upright posture | Head aligned above shoulders ($< 15^\circ$), shoulders level, spine upright, elbows at ~90°–100°. |
| **`WARNING`** | Mild/moderate posture deviation | Mild forward head ($15^\circ - 25^\circ$), minor shoulder elevation, slight slouching or slight side-lean. |
| **`POOR`** | Severe awkward/strained posture | Pronounced forward head tilt ($> 25^\circ$), severe slouching/lumbar flexion, sharp shoulder tilt ($> 10^\circ$). |

---

## 3. Feature Columns & Definitions

| Column Name | Data Type | Units / Range | Description |
| :--- | :--- | :--- | :--- |
| `timestamp` | String | ISO-8601 UTC | Exact timestamp of sample acquisition. |
| `session_id` | String | UUID / Alphanumeric | Identifier grouping samples from a continuous sitting recording session. |
| `participant_id` | String | Anonymized ID | Unique participant code (e.g., `user_01`) for group-aware cross-validation. |
| `neck_inclination_deg` | Float | $[0.0, 90.0]^\circ$ | Planar vertical inclination angle of the head relative to the shoulder midpoint. |
| `shoulder_tilt_deg` | Float | $[0.0, 90.0]^\circ$ | Angle of the bi-acromial shoulder line relative to horizontal plane. |
| `torso_inclination_deg` | Float | $[0.0, 90.0]^\circ$ | Angle of the spine vector (shoulder center to hip center) from vertical. |
| `torso_lateral_lean` | Float | $[0.0, 1.0]$ | Horizontal displacement between thoracic midpoint and pelvis center. |
| `left_elbow_angle_deg` | Float | $[0.0, 180.0]^\circ$ | Internal angle at left elbow ($\angle \text{shoulder}-\text{elbow}-\text{wrist}$). |
| `right_elbow_angle_deg` | Float | $[0.0, 180.0]^\circ$ | Internal angle at right elbow ($\angle \text{shoulder}-\text{elbow}-\text{wrist}$). |
| `shoulder_width_norm` | Float | $[0.0, 1.0]$ | Normalized Euclidean distance between left and right shoulder joints. |
| `head_shoulder_ratio` | Float | $[0.0, 2.0]$ | Ratio of vertical head clearance to shoulder width (detects spinal slouch/compression). |
| `body_asymmetry_score` | Float | $[0.0, 1.0]$ | Composite bilateral disparity between left and right side elevations. |
| `mean_visibility` | Float | $[0.0, 1.0]$ | Mean landmark confidence across key anatomical tracking points. |
| `duration_in_posture_sec` | Float | $\ge 0.0$ seconds | Continuous duration the participant has held the current posture state. |
| `label` | String | `GOOD`, `WARNING`, `POOR` | Ground-truth supervisor posture annotation. |

---

## 4. Data Quality & Pre-Filtering Rules
To prevent noisy, invalid, or duplicate training samples:
1. **Confidence Threshold:** Any frame with `is_valid == False` or core landmark confidence $< 0.50$ is discarded immediately.
2. **Temporal Throttle:** Minimum interval of $150\text{ ms}$ (`collect_data.py`) or $200\text{ ms}$ (`collect_v2.py`) between consecutive recorded frames during continuous logging to prevent near-identical duplicate frames.
3. **Outlier Filtering:** Angle values outside physiologically plausible ranges ($> 85^\circ$ neck inclination or negative values) are rejected.

---

## 5. V2 Laptop Webcam Schema (`dataset/raw/posture_v2.csv`)
Captured by `ml/data_collection/collect_v2.py` and `ml/data_collection/ingest_media.py`, extending the 9 legacy features with 9 laptop-focused features plus serialized landmarks for train-time augmentation:

| Column Group | Columns | Purpose |
| :--- | :--- | :--- |
| **Session Metadata** | `device_type`, `frame_width`, `frame_height`, `is_calibrated`, `sub_label` | Tracks camera aspect ratio, calibration state, and specific posture category (`FORWARD_HEAD`, `SLOUCHING`, `SHOULDER_TILT`, `LATERAL_LEAN`). |
| **3D Front-Camera Neck** | `neck_forward_pitch_deg`, `head_depth_ratio`, `head_scale_ratio`, `nose_shoulder_vertical_ratio` | Captures forward head protrusion toward a front-facing laptop webcam using MediaPipe 3D `world_landmarks` / `z` depth. |
| **Occlusion Indicators** | `hips_visible`, `arms_visible` | Explicit `1.0`/`0.0` flags indicating whether hips or elbows/wrists were visible above the desk edge. |
| **Calibration Deltas** | `delta_neck_pitch_deg`, `delta_head_shoulder_ratio`, `delta_shoulder_tilt_deg` | Offsets relative to the user's `[N]` 2-second upright baseline. |
| **Raw Landmarks** | `landmarks_json`, `world_landmarks_json` | Compact JSON of core upper-body coordinates enabling leak-free train-time mirroring, jitter, and desk-occlusion augmentation. |
