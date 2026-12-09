# PostureGuard — Complete Dataset, Model, Results & Data Storage Report

> **Active Production Model Timestamp:** `2026-12-09 16:51:05Z`  
> *(Note: Legacy docs `docs/model.md` and `docs/dataset.md` reflect the initial v1 prototype; this report documents the current production v2 pipeline trained across public + local datasets.)*

---

## 1. Complete Details of the Datasets Used

The current production model combines **6 data sources** totaling **17,400 raw records** (across 40 participants/sessions), cleaned, grouped by subject/temporal segment with purge gaps, split 78%/22% without leakage, and augmented strictly on the training split:

### 1.1 Data Sources Breakdown

| Source Tag | Origin / Type | Raw / Ingested Rows | Subjects / Sessions | Source File(s) | Key Details |
| :--- | :--- | :---: | :---: | :--- | :--- |
| **`soulsync`** *(Public)* | GitHub `noonashahadha/SoulSync` (MIT License) | **5,542** *(from 6,094 raw)* | `soulsync_user_01` (temporal segments) | `dataset/external/soulsync/soulsync_raw_data.csv` $\rightarrow$ `dataset/raw/soulsync_v2.csv` | Real laptop-webcam MediaPipe Pose frames (`640x480`, 100% hip-occluded below desk) across `Balanced` (`1,898 GOOD`), `Slumped`, and `Restless` (`882 WARNING`, `2,762 POOR`), ingested via `ml/data_collection/ingest_soulsync.py`. |
| **`multiposture`** *(Public)* | Zenodo `14230872` / IEEE Access 2024 | **3,366** *(from 4,794 raw)* | 13 real subjects (`mp_subj_01`–`mp_subj_13`) | `dataset/external/multiposture/data.csv` $\rightarrow$ `dataset/raw/multiposture_v2.csv` | 33 MediaPipe Pose Heavy 3D coordinates (`TUP`, `TLF`, `TLL`, `TLR`), roll/yaw-aligned with alternating hip occlusion (`1,821` occluded / `1,545` full), `1,445 GOOD`, `752 WARNING`, `1,169 POOR`, ingested via `ml/data_collection/ingest_multiposture.py`. |
| **`office_posture`** *(Public)* | Zenodo `13498794` / ACM HealthRecSys'24 | **991** *(from 1,126 raw)* | 10 real office workers (`op_subj_ap`..`op_subj_vr`) | `dataset/external/office_posture/archives_data/` $\rightarrow$ `dataset/raw/office_posture_v2.csv` | 17 MotionBERT 3D skeletal keypoints (`[correct_posture]` / `[INcorrect_posture]`), anatomically aligned into `142 GOOD`, `364 WARNING`, `485 POOR` via `ml/data_collection/ingest_office_posture.py`. |
| **`real_webcam`** *(Local)* | Laptop webcam capture | **3,451** | 1 (`user_01`, calibrated) | `dataset/raw/posture_v2.csv` | Real calibrated front-facing webcam frames (`752 GOOD`, `1,538 WARNING`, `1,161 POOR`; 99.7% hip-occluded), collected via `ml/data_collection/collect_v2.py`. |
| **`legacy_v1`** *(Local)* | Early v1 webcam capture | **90** | 3 (`user_01`–`user_03`, 9 sessions) | `dataset/raw/posture_data.csv` | Balanced baseline (`30 GOOD`, `30 WARNING`, `30 POOR`) mapped to the 18-feature v2 schema. |
| **`biomechanical_baseline`** | Synthetic ergonomic baseline | **3,960** | 12 (`bio_user_01`–`bio_user_12`) | Generated in memory (`seed=42`) by `generate_laptop_baseline_dataset()` in `ml/preprocessing/augment.py` | 110 samples/class/user (`1,320` per class) covering front text-neck, slouch, shoulder tilt, lateral lean, arm strain, slump-back, and desk occlusion. |

### 1.2 Target Classes & Labels
- **3 Target Classes** (`LabelEncoder` alphabetical order): `0 = GOOD`, `1 = POOR`, `2 = WARNING`.
- **Sub-labels tracked in v2 raw datasets:** `GOOD_POSTURE`, `FORWARD_HEAD`, `SLOUCHING`, `SHOULDER_TILT`, `LATERAL_LEAN`.

### 1.3 Engineered Input Features (`EXTENDED_FEATURE_COLUMNS`, 18 Features)
Computed by `FeatureExtractor` (`computer_vision/features.py`) with aspect-ratio correction and standardized via `StandardScaler` (`ml/models/preprocessor.joblib`):

| # | Feature | Group | Scaler Mean ($\mu$) | Scaler Std ($\sigma$) | Description |
| :---: | :--- | :--- | :---: | :---: | :--- |
| 1 | `neck_inclination_deg` | Core 2D | 13.3823 | 16.2980 | 2D vertical neck inclination angle ($^\circ$). |
| 2 | `shoulder_tilt_deg` | Core 2D | 4.5067 | 5.3025 | Shoulder line tilt angle from horizontal ($^\circ$). |
| 3 | `torso_inclination_deg` | Core 2D | 2.6132 | 7.1900 | Spine vector angle from vertical ($^\circ$; `0.0` if hips occluded). |
| 4 | `torso_lateral_lean` | Core 2D | 0.0171 | 0.0528 | Aspect-corrected lateral displacement between shoulder & hip midpoints. |
| 5 | `left_elbow_angle_deg` | Core 2D | 95.3156 | 32.6626 | Internal left elbow angle ($^\circ$; `90.0` if occluded). |
| 6 | `right_elbow_angle_deg` | Core 2D | 96.0027 | 33.2270 | Internal right elbow angle ($^\circ$; `90.0` if occluded). |
| 7 | `shoulder_width_norm` | Core 2D | 0.5884 | 0.1378 | Aspect-corrected normalized shoulder span. |
| 8 | `head_shoulder_ratio` | Core 2D | 0.4391 | 0.1537 | Vertical head clearance divided by shoulder width. |
| 9 | `body_asymmetry_score` | Core 2D | 0.0837 | 0.0948 | Composite bilateral shoulder height & elbow asymmetry $[0, 1]$. |
| 10 | `neck_forward_pitch_deg` | Laptop 3D | 19.6855 | 18.9401 | Forward sagittal head pitch angle in $y\text{–}z$ plane ($^\circ$). |
| 11 | `head_depth_ratio` | Laptop 3D | 0.1190 | 0.1510 | Forward $z$-depth protrusion normalized by shoulder width. |
| 12 | `head_scale_ratio` | Laptop 3D | 0.2177 | 0.0701 | Eye/ear span relative to shoulder width (increases near camera). |
| 13 | `nose_shoulder_vertical_ratio` | Laptop 3D | 0.4246 | 0.1938 | Nose-to-shoulder vertical clearance divided by shoulder width. |
| 14 | `hips_visible` | Occlusion | 0.1881 | 0.3908 | `1.0` if both hips visibility $\ge 0.50$, else `0.0`. |
| 15 | `arms_visible` | Occlusion | 0.4113 | 0.4921 | `1.0` if at least one elbow+wrist pair visibility $\ge 0.50$, else `0.0`. |
| 16 | `delta_neck_pitch_deg` | Calibration | 7.0108 | 17.5659 | `neck_forward_pitch_deg` offset from upright baseline. |
| 17 | `delta_head_shoulder_ratio` | Calibration | -0.0876 | 0.1277 | `head_shoulder_ratio` offset from upright baseline. |
| 18 | `delta_shoulder_tilt_deg` | Calibration | 2.2106 | 4.3240 | `shoulder_tilt_deg` offset from upright baseline. |

### 1.4 Cleaning, Leak-Free Split & Train-Only Augmentation
- **Cleaning (`clean_dataset`):** Dropped `475` physiological outliers (`0` missing, `0` low visibility) $\rightarrow$ **16,925** clean rows.
- **Temporal Segment Purge (`assign_temporal_segment_groups`):** Contiguous single-session runs (`real_webcam`, `soulsync`) chunked into `<= 160`-frame blocks separated by **10-frame dropped purge buffers** (`253` frames purged $\rightarrow$ **16,672** rows across `373` `eval_group`s). Multi-subject datasets (`mp_subj_*`, `op_subj_*`, `bio_user_*`) preserve strict whole-subject groups.
- **Group-Aware Split (`StratifiedGroupKFold`, `test_size=0.22`):** `13,180` pre-augmentation train rows / **3,492** held-out test rows.
- **Train-Only Augmentation (`augment_v2_training_rows`, `copies_per_row=1`):** Mirroring, camera scale `0.72–1.12`, Gaussian jitter $\sigma=0.004$, and simulated desk occlusion added `+10,136` rows (`soulsync`: +4,079, `real_webcam`: +2,782, `multiposture`: +2,506, `office_posture`: +769):
  - **Final `dataset/processed/train_v2.csv`:** **23,316 rows** (`POOR`: `9,415`, `GOOD`: `7,598`, `WARNING`: `6,303`).
  - **Final `dataset/processed/test_v2.csv`:** **3,492 rows** (`POOR`: `1,387`, `GOOD`: `1,108`, `WARNING`: `997`; unaugmented).

---

## 2. Models & Algorithms Used

1. **Upstream Pose Landmarker:** **Google MediaPipe Pose Landmarker Lite** (`models/pose_landmarker_lite.task`, `5.78 MB`) via `PoseDetector` (`computer_vision/pose_detector.py`) extracting 33 2D+3D landmarks, filtered per coordinate with a **One-Euro Low-Pass Filter** (`min_cutoff=1.2`, `beta=0.04`).
2. **Production ML Classifier (`StackingHybridEnsemble`, `ml/models/posture_model.joblib`):**
   - **Base Estimator 1 — `XGBClassifier`** (`xgboost 3.2.0`): `n_estimators=240`, `max_depth=6`, `learning_rate=0.06`, `subsample=0.85`, `colsample_bytree=0.85`, `reg_lambda=1.5`, `eval_metric="mlogloss"`.
   - **Base Estimator 2 — `LGBMClassifier`** (`lightgbm 4.7.0`): `n_estimators=240`, `max_depth=7`, `num_leaves=31`, `learning_rate=0.06`, `subsample=0.85`, `colsample_bytree=0.85`, `class_weight="balanced"`.
   - **Meta-Learner — `LogisticRegression`** (`C=1.0`, `solver="lbfgs"`, `max_iter=1000`): Trained on 3-fold `StratifiedGroupKFold` out-of-fold `predict_proba` outputs (`6` meta-features). Learned weights:
     - `GOOD`: `[+1.6700, -0.9943, -0.9347, +1.0243, -1.0071, -0.2762]`, intercept `-0.2798`
     - `POOR`: `[-0.6888, +1.9226, -1.1304, -0.4696, +0.3462, +0.2267]`, intercept `+0.1123`
     - `WARNING`: `[-0.9811, -0.9283, +2.0651, -0.5548, +0.6609, +0.0495]`, intercept `+0.1675`
3. **Post-ML Smoothing, Explainability & RSI Risk:** Motion gating (`> 0.06` shoulder displacement), 10-frame `TemporalSmoother` with hysteresis, threshold-based `PostureRuleEngine` (`computer_vision/posture_rules.py`), and weighted RSI Risk Engine (`backend/models/posture_models.py`).

---

## 3. ML Model Results (Accuracy, F1-Score, Slices & Benchmarks)

### 3.1 Production Model Overall Results (`ml/models/posture_model.joblib`)
- **Training Accuracy (`n=23,316`):** **98.75%** (`0.9875`)
- **Held-Out Test Accuracy (`n=3,492`):** **95.48%** (`0.9548`)
- **Macro F1-Score:** **0.9539** (Macro Precision: `0.9527`, Macro Recall: `0.9552`)
- **Weighted F1-Score:** **0.9548** (Weighted Precision: `0.9551`, Weighted Recall: `0.9548`)
- **Mean Multi-Class Brier Score:** **0.0258**
- **Single-Frame Latency:** **2.81 ms** (`evaluate.py`)

#### Per-Class Metrics (`n = 3,492`)

| Class | Precision | Recall | F1-Score | Support |
| :--- | :---: | :---: | :---: | :---: |
| **`GOOD`** | 0.9606 | 0.9684 | **0.9645** | 1,108 |
| **`POOR`** | 0.9719 | 0.9474 | **0.9595** | 1,387 |
| **`WARNING`** | 0.9257 | 0.9498 | **0.9376** | 997 |

#### Confusion Matrix (`n = 3,492`)

| Actual \ Predicted | Pred `GOOD` | Pred `POOR` | Pred `WARNING` |
| :--- | :---: | :---: | :---: |
| **Actual `GOOD`** | **1,073** | 17 | 18 |
| **Actual `POOR`** | 15 | **1,314** | 58 |
| **Actual `WARNING`** | 29 | 21 | **947** |

### 3.2 Slice Evaluations & Pure-Real Ablation
- **`multiposture` (unseen subjects, `n=734`):** Accuracy **96.87%**, Macro-F1 **0.9467**
- **`soulsync` (unseen segments, `n=1,062`):** Accuracy **93.60%**, Macro-F1 **0.9139**
- **`office_posture` (unseen subjects, `n=162`):** Accuracy **93.83%**, Macro-F1 **0.9068**
- **`real_webcam` (unseen segments, `n=528`):** Accuracy **89.96%**, Macro-F1 **0.8603**
- **`biomechanical_baseline` (unseen users, `n=990`):** Accuracy **99.60%**, Macro-F1 **0.9960**
- **Desk-Occluded (`hips_visible = 0`, `n=2,557`):** Macro-F1 **0.9428**
- **Front-Camera Text-Neck (`n=1,085`):** Accuracy **90.78%**
- **Pure Real Ablation (`--no-baseline`, 0 synthetic rows; `20,347` train / `2,502` test):** Accuracy **90.97%**, Macro-F1 **0.9083**, Weighted-F1 **0.9097**, Brier **0.0485**.

### 3.3 10-Model Candidate Benchmark (`train_v2.csv` / `test_v2.csv`)

| Model Candidate | CV F1 (Mean ± Std) | Test Accuracy | Macro F1 | Latency (ms) |
| :--- | :---: | :---: | :---: | :---: |
| **HistGradientBoosting** | 0.859 ± 0.043 | **95.93%** | **0.958** | 5.995 ms |
| **Soft Voting Ensemble** (`XGB + LGBM`) | **0.860 ± 0.045** | 95.82% | 0.957 | 1.494 ms |
| **XGBoost** | 0.858 ± 0.045 | 95.82% | 0.957 | 0.721 ms |
| **LightGBM** | 0.858 ± 0.042 | 95.76% | 0.957 | 0.513 ms |
| **Stacking Ensemble (Production)** | OOF 3-fold SGKF | **95.48%** | **0.954** | 1.636 ms *(2.81 ms `evaluate.py`)* |
| **Random Forest** | 0.853 ± 0.047 | 95.45% | 0.954 | 8.302 ms |
| **Extra Trees** | 0.835 ± 0.050 | 94.13% | 0.940 | 9.121 ms |
| **MLP Neural Net** | 0.832 ± 0.041 | 91.58% | 0.915 | 0.131 ms |
| **Decision Tree** | 0.817 ± 0.039 | 90.26% | 0.902 | 0.107 ms |
| **Logistic Regression** | 0.782 ± 0.052 | 82.65% | 0.826 | 0.131 ms |

### 3.4 Top Feature Importances
`delta_head_shoulder_ratio` (12.8%), `neck_inclination_deg` (11.1%), `head_shoulder_ratio` (9.4%), `shoulder_tilt_deg` (7.9%), `nose_shoulder_vertical_ratio` (7.4%), `neck_forward_pitch_deg` (6.6%), `head_scale_ratio` (5.8%), `arms_visible` (5.5%), `delta_neck_pitch_deg` (5.0%), `shoulder_width_norm` (4.9%).

### 3.5 Automated Tests
`.venv\Scripts\python.exe -m pytest tests/ -v` $\rightarrow$ **62 / 62 tests passed**.

---

## 4. Where All Data Is Stored

### 4.1 Datasets (Filesystem CSVs)
- **External Raw Public Datasets:**
  - `dataset/external/multiposture/data.csv` (`9,327,935 B`)
  - `dataset/external/soulsync/soulsync_raw_data.csv` (`2,025,024 B`)
  - `dataset/external/office_posture/archives_data/` (`archives_data.zip`, `2,883,414 B`, containing `keypoints/*.json`, `keypoints_augmented/*.json`, `frames/`, `labels/labels_for_train.csv`)
- **Schema-Aligned v2 Raw Datasets:**
  - `dataset/raw/multiposture_v2.csv` (`7,500,601 B`)
  - `dataset/raw/soulsync_v2.csv` (`5,206,620 B`)
  - `dataset/raw/office_posture_v2.csv` (`1,905,224 B`)
  - `dataset/raw/posture_v2.csv` (`7,813,372 B`, webcam recordings)
  - `dataset/raw/posture_data.csv` (`9,653 B`, legacy v1)
- **Processed Train/Test Splits:**
  - `dataset/processed/train_v2.csv` (`35,720,371 B`, `23,316` rows)
  - `dataset/processed/test_v2.csv` (`4,448,260 B`, `3,492` rows)
  - `dataset/processed/train.csv` (`6,487 B`, 60 rows) and `dataset/processed/test.csv` (`3,358 B`, 30 rows) — legacy v1

### 4.2 Serialized Models & Configurations
- `ml/models/posture_model.joblib` (`4,886,340 B`) — fitted `StackingClassifier`
- `ml/models/preprocessor.joblib` (`1,763 B`) — fitted `StandardScaler` + `LabelEncoder`
- `ml/models/model_metadata.json` — training metadata & source breakdown
- `models/pose_landmarker_lite.task` (`5,777,746 B`) — MediaPipe Pose model
- `computer_vision/posture_config.json` (`701 B`) — rule thresholds
- `computer_vision/user_calibration.json` *(optional runtime file created when pressing `C` during live monitoring)*

### 4.3 Backend SQLite Telemetry Database
- **File:** `backend/database/postureguard.db` (`495,616 B`), managed by `PostureDatabase` (`backend/database/db.py`).
- **Table `telemetry_logs`:** `1,948` stored rows across 7 `session_id`s (`webcam_live`: `1,888`, test sessions: `60`; classes: `GOOD`: `721`, `WARNING`: `687`, `POOR`: `540`).
- **Live RAM Cache:** `BackendInferenceService._latest_result` (`backend/services/inference_service.py`) serves `/api/v1/latest` to the mobile app.

### 4.4 Android Companion App On-Device Storage
- **`postureguard_sessions.db`** (Room v2, `app/src/main/java/com/example/data/local/PostureDatabase.kt`): `users` (with PBKDF2-HMAC-SHA256 salted hashes), `posture_sessions`, `exercise_completions`, `rsi_screenings`.
- **`postureguard_wellness.db`** (Room v1, `app/src/main/java/com/example/wellness/data/WellnessDatabase.kt`): `wellness_sessions`, `mood_check_ins`.
- **`SharedPreferences`:** `postureguard_prefs` (`dark_theme`, `backend_url`, `break_reminder_min`, `notifications_enabled`, `sound_enabled`) and `postureguard_wellness_prefs` (`reduced_motion`).
- **PDF Exports:** Saved to Android `Downloads/PostureGuard_Report_<timestamp>.pdf` or app `Documents/` via `app/src/main/java/com/example/domain/PdfReportExporter.kt`.
