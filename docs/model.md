# PostureGuard — Machine Learning Model Report

## 1. Overview
This report documents the machine learning pipeline developed for sitting posture classification in PostureGuard. The system classifies posture into three supervised classes: `GOOD`, `WARNING`, and `POOR`.

---

## 2. Model Candidates & Benchmarking
Four classification algorithms were trained and cross-validated using 5-fold Stratified Cross-Validation on standardized biometric features:

| Model Candidate | 5-Fold CV F1 (Mean ± Std) | Test Accuracy | Macro Precision | Macro Recall | Macro F1-Score | Inference Latency |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Random Forest** | $1.000 \pm 0.000$ | $100.0\%$ | $1.000$ | $1.000$ | $1.000$ | $2.69\text{ ms}$ |
| **Logistic Regression** | $1.000 \pm 0.000$ | $100.0\%$ | $1.000$ | $1.000$ | $1.000$ | $0.028\text{ ms}$ |
| **SVM (RBF Kernel)** | $1.000 \pm 0.000$ | $100.0\%$ | $1.000$ | $1.000$ | $1.000$ | $0.035\text{ ms}$ |
| **Decision Tree** | $1.000 \pm 0.000$ | $86.67\%$ | $0.878$ | $0.867$ | $0.866$ | $0.024\text{ ms}$ |

---

## 3. Production Model Selection
**RandomForestClassifier** (`n_estimators=100`, `max_depth=6`) was selected as the primary production model because:
1. **Explainability:** Provides intrinsic feature importances to show users which joints contribute to posture risk.
2. **Non-linear Boundary Modeling:** Handles subtle coupled relationships between forward head tilt and spinal thoracic slouch.
3. **Low Latency:** Inference latency of $2.69\text{ ms}$ per frame enables smooth 30+ FPS real-time execution on consumer laptop hardware.

---

## 4. Test Split Evaluation Metrics
Evaluated on a held-out test split of 30 balanced samples:

```text
              precision    recall  f1-score   support
        GOOD     1.0000    1.0000    1.0000        10
        POOR     1.0000    1.0000    1.0000        10
     WARNING     1.0000    1.0000    1.0000        10

    accuracy                         1.0000        30
   macro avg     1.0000    1.0000    1.0000        30
weighted avg     1.0000    1.0000    1.0000        30
```

### Confusion Matrix
```text
                Pred GOOD  Pred POOR  Pred WARNING
Actual GOOD            10          0             0
Actual POOR             0         10             0
Actual WARNING          0          0            10
```

---

## 5. Biomechanical Feature Importances
1. **`neck_inclination_deg`**: $20.8\%$
2. **`head_shoulder_ratio`**: $17.0\%$
3. **`torso_inclination_deg`**: $16.2\%$
4. **`left_elbow_angle_deg`**: $14.3\%$
5. **`body_asymmetry_score`**: $11.6\%$
6. **`torso_lateral_lean`**: $11.4\%$
7. **`shoulder_tilt_deg`**: $7.8\%$
8. **`right_elbow_angle_deg`**: $0.9\%$
9. **`shoulder_width_norm`**: $0.0\%$

---

## 6. Limitations & Generalization Scope
- **Dataset Scale:** This prototype dataset contains student-collected samples across controlled desk scenarios.
- **Occlusion:** In scenarios where hands or arms rest below the desk, forearm and wrist angles default to estimated baseline neutral angles ($90^\circ$).
- **Medical Disclaimer:** Predictions represent ergonomic risk indicators, not medical diagnoses of musculoskeletal disorders or RSI.
