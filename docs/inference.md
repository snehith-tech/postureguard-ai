# PostureGuard — Real-Time ML Inference & Temporal Smoothing

## 1. Overview
The real-time inference pipeline (`computer_vision/posture_monitor.py` and `computer_vision/main.py`) coordinates the complete end-to-end computer vision loop:

$$\text{Webcam Frame} \longrightarrow \text{MediaPipe Pose} \longrightarrow \text{Landmarks} \longrightarrow \text{Feature Extraction} \longrightarrow \text{Standardization} \longrightarrow \text{ML Inference} \longrightarrow \text{Temporal Smoothing} \longrightarrow \text{Explainable HUD}$$

---

## 2. Pipeline Stages

### Stage 1: Pose Landmark Extraction
- Receives BGR frames from `CameraManager` (mirrored for natural mirror view).
- Runs Google MediaPipe Pose to extract 33 anatomical landmark points ($x, y, z, \text{visibility}$).
- Validates confidence threshold ($> 0.50$); discards obscured/low-visibility frames safely.

### Stage 2: Geometric Feature Extraction
- Computes 9 mathematical ergonomic features (`neck_inclination_deg`, `shoulder_tilt_deg`, `torso_inclination_deg`, `torso_lateral_lean`, `left_elbow_angle_deg`, `right_elbow_angle_deg`, `shoulder_width_norm`, `head_shoulder_ratio`, `body_asymmetry_score`).

### Stage 3: Z-Score Standardization
- Applies `PosturePreprocessor.transform_single(features.to_ml_vector())` using the saved parameters ($\mu, \sigma$) from `ml/models/preprocessor.joblib`.

### Stage 4: Machine Learning Inference
- Passes standardized features into the trained `RandomForestClassifier` (`ml/models/posture_model.joblib`).
- Outputs instant class probabilities:
  $$P(\text{GOOD}), \quad P(\text{WARNING}), \quad P(\text{POOR})$$

### Stage 5: Temporal Smoothing
- **Problem**: Instantaneous single-frame classification can jitter due to lighting micro-fluctuations or momentary transient movement (e.g., reaching for a cup or adjusting glasses).
- **Solution**: A rolling buffer of window size $W = 10$ frames computes the windowed average probability vector:
  $$\bar{P}(C) = \frac{1}{W}\sum_{i=1}^W P_i(C)$$
- The smoothed state is selected as $\text{argmax}_C \bar{P}(C)$.
- If the maximum probability falls below the uncertainty threshold ($0.50$), an `is_uncertain` flag is raised, avoiding false alerts.

### Stage 6: Explainable Diagnostics
- Integrates with the `PostureRuleEngine` to produce human-readable biomechanical explanations (e.g., "Severe neck inclination ($28.5^\circ$) exceeds poor threshold ($25.0^\circ$)").

---

## 3. Running Real-Time Inference

### Live Camera Mode:
```bash
python computer_vision/main.py
```

### Synthetic Mock Mode (Headless / Testing):
```bash
python computer_vision/main.py --mock --max-frames 30
```

### Options:
- `--window-size 15`: Adjust temporal smoothing window (default: 10 frames).
- `--camera-index 1`: Select external USB camera.
- `--no-mirror`: Disable mirror preview.

### Keyboard Controls:
- **`q`** or **`ESC`**: Safely close camera stream and exit.
- **`r`**: Reset temporal smoothing buffer.
