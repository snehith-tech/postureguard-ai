# PostureGuard — Dataset Collection Guide

## 1. Overview
The dataset collection system (`ml/data_collection/collect_data.py`) allows participants to record real-time ergonomic posture samples with ground-truth labels directly using their webcam and the MediaPipe computer vision pipeline.

All samples are saved to:
`dataset/raw/posture_data.csv`

---

## 2. Interactive Hotkeys
During live collection, the following keyboard controls are available:

| Key | Action | Description |
| :--- | :--- | :--- |
| **`g`** or **`1`** | Select `GOOD` | Sets active label to healthy neutral ergonomic posture. |
| **`w`** or **`2`** | Select `WARNING` | Sets active label to mild posture deviations. |
| **`b`** or **`p`** or **`3`** | Select `POOR` | Sets active label to pronounced awkward or risky posture. |
| **`SPACE`** | Single Capture | Records 1 validated frame with the active label. |
| **`c`** | Continuous Toggle | Toggles continuous logging at 5 Hz (1 sample per 200 ms). |
| **`q`** or **`ESC`** | Save & Exit | Flushes pending rows to CSV and safely closes camera. |

---

## 3. Data Collection Protocol (PBL Best Practices)
To prevent dataset bias and ensure real-world generalization:
1. **Camera Position:** Position laptop webcam directly in front at eye or upper-chest level, approximately 50–70 cm away.
2. **Class Distribution:** Aim for a balanced split (e.g. 100 samples of `GOOD`, 100 samples of `WARNING`, 100 samples of `POOR`).
3. **Posture Variety:**
   - **`GOOD`:** Upright spine, shoulders relaxed and level, ears vertically over shoulders, elbows at desk level (~90°).
   - **`WARNING`:** Slight forward head tilt, one shoulder slightly elevated, gentle slouch.
   - **`POOR`:** Pronounced forward head ("text neck"), slumping back into chair, lateral leaning on one arm, hunched shoulders.
4. **Anonymized Participant IDs:** Pass `--participant user_01`, `--participant user_02` to distinguish different participants for group-aware cross-validation.

---

## 4. Duplicate Suppression & Quality Filtering
The collector automatically enforces:
- Rejection of invalid frames (`is_valid == False` or missing shoulders/head).
- Temporal cooldown throttling ($150\text{ ms}$) to prevent near-identical duplicate frames.
- Automated calculation of posture hold duration in seconds.

---

## 5. V2 Laptop Webcam Collection & Retraining (`collect_v2.py` + `run_pipeline.py`)
For higher accuracy on front-facing laptop webcams (capturing 3D depth pitch, aspect-corrected angles, desk occlusion flags, and personal neutral calibration):
```bash
# 1. Record real posture sessions with your laptop webcam
python ml/data_collection/collect_v2.py --participant user_01
# Press [N] to calibrate 2s upright, [G]/[W]/[B] to label, [C] to start/stop recording, [Q] to save & quit

# 2. (Optional) Import labeled image folders or recorded video clips
python ml/data_collection/ingest_media.py --mode images --input dataset/external --participant external_01

# 3. Retrain & evaluate with StratifiedGroupKFold + probability calibration
python ml/training/run_pipeline.py
```
