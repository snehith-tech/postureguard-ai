"""PostureGuard - Machine Learning Evaluation Script
Evaluates the trained posture model on held-out test data, printing full metrics,
confusion matrix, and feature importances for model explainability.
"""

import argparse
import os
import sys
import time
import joblib
import numpy as np
import pandas as pd
from sklearn.metrics import brier_score_loss, classification_report, confusion_matrix, f1_score

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../preprocessing")))
from preprocess import FEATURE_COLUMNS, TARGET_COLUMN, PosturePreprocessor


def _extract_feature_importances(model):
    """Recursively extracts normalized feature importances from single or ensemble models."""
    if hasattr(model, "feature_importances_"):
        raw = np.asarray(model.feature_importances_, dtype=np.float64)
        total = float(np.sum(raw))
        return raw / total if total > 0.0 else raw

    sub_models = []
    if hasattr(model, "calibrated_classifiers_") and model.calibrated_classifiers_:
        sub_models.extend(cc.estimator for cc in model.calibrated_classifiers_)
    elif hasattr(model, "estimators_") and model.estimators_:
        for est in model.estimators_:
            # Stacking/Voting store either (name, est) tuples or fitted estimators
            sub_models.append(est[1] if isinstance(est, tuple) else est)

    collected = []
    for sub in sub_models:
        sub_imp = _extract_feature_importances(sub)
        if sub_imp is not None:
            collected.append(sub_imp)

    if collected:
        avg = np.mean(collected, axis=0)
        total = float(np.sum(avg))
        return avg / total if total > 0.0 else avg
    return None


def _print_slice_report(name: str, mask: np.ndarray, y_test: np.ndarray, y_pred: np.ndarray, class_names):
    if not np.any(mask):
        return
    acc = float(np.mean(y_test[mask] == y_pred[mask]))
    macro_f1 = f1_score(y_test[mask], y_pred[mask], average="macro", zero_division=0)
    print(f"\n--- {name} (n={int(np.sum(mask))}) ---")
    print(f"Accuracy: {acc*100:.2f}% | Macro-F1: {macro_f1:.4f}")
    print(
        classification_report(
            y_test[mask],
            y_pred[mask],
            labels=list(range(len(class_names))),
            target_names=class_names,
            digits=4,
            zero_division=0,
        )
    )


def evaluate_model(
    test_csv: str = "dataset/processed/test.csv",
    model_path: str = "ml/models/posture_model.joblib",
    preprocessor_path: str = "ml/models/preprocessor.joblib",
):
    """Evaluates the serialized model on the held-out test split and laptop edge slices."""
    if not os.path.exists(test_csv) or not os.path.exists(model_path):
        print("[ERROR] Required test dataset or model artifact not found.")
        sys.exit(1)

    test_df = pd.read_csv(test_csv)
    preprocessor = PosturePreprocessor.load(preprocessor_path)
    cols = getattr(preprocessor, "feature_columns", FEATURE_COLUMNS)
    model = joblib.load(model_path)

    X_test = preprocessor.transform_features(test_df)
    y_test = np.asarray(preprocessor.encode_labels(test_df[TARGET_COLUMN]))

    t0 = time.perf_counter()
    for _ in range(100):
        if hasattr(model, "predict_proba"):
            _ = model.predict_proba(X_test[0:1])
        else:
            _ = model.predict(X_test[0:1])
    latency_ms = ((time.perf_counter() - t0) / 100.0) * 1000.0

    y_pred = model.predict(X_test)
    class_names = list(preprocessor.label_encoder.classes_)

    print("==================================================")
    print("        POSTUREGUARD MODEL EVALUATION REPORT      ")
    print("==================================================")
    print(f"Test Set Size: {len(test_df)} samples ({len(cols)} features)")
    print(f"Single-Frame Inference Latency: {latency_ms:.2f} ms\n")

    print("--- 1. Classification Metrics Report ---")
    print(classification_report(y_test, y_pred, target_names=class_names, digits=4))

    print("--- 2. Confusion Matrix ---")
    cm = confusion_matrix(y_test, y_pred)
    cm_df = pd.DataFrame(
        cm,
        index=[f"Actual {c}" for c in class_names],
        columns=[f"Pred {c}" for c in class_names],
    )
    print(cm_df)

    if hasattr(model, "predict_proba"):
        probs = model.predict_proba(X_test)
        briers = [brier_score_loss((y_test == i).astype(int), probs[:, i]) for i in range(len(class_names))]
        print(f"\nMean Multi-Class Brier Score: {float(np.mean(briers)):.4f} (lower = better calibrated)")

    if "hips_visible" in test_df.columns:
        occ_mask = test_df["hips_visible"].to_numpy() == 0.0
        if np.any(occ_mask):
            occ_f1 = f1_score(y_test[occ_mask], y_pred[occ_mask], average="macro", zero_division=0)
            print(f"Desk-Occluded Slice (hips_visible=0, n={int(np.sum(occ_mask))}): Macro-F1 = {occ_f1:.4f}")

    if "neck_forward_pitch_deg" in test_df.columns and "neck_inclination_deg" in test_df.columns:
        fwd_mask = (test_df["neck_forward_pitch_deg"] >= 16.0) & (test_df["neck_inclination_deg"] < 14.0)
        if np.any(fwd_mask):
            fwd_acc = float(np.mean(y_test[fwd_mask] == y_pred[fwd_mask]))
            print(f"Front-Camera Text-Neck Slice (n={int(np.sum(fwd_mask))}): Accuracy = {fwd_acc*100:.2f}%")

    if "data_source" in test_df.columns:
        _print_slice_report(
            "Real Webcam Unseen-Segment Slice",
            (test_df["data_source"] == "real_webcam").to_numpy(),
            y_test,
            y_pred,
            class_names,
        )
        _print_slice_report(
            "MultiPosture Unseen-Subject Slice",
            (test_df["data_source"] == "multiposture").to_numpy(),
            y_test,
            y_pred,
            class_names,
        )
        _print_slice_report(
            "SoulSync Public Webcam Unseen-Segment Slice",
            (test_df["data_source"] == "soulsync").to_numpy(),
            y_test,
            y_pred,
            class_names,
        )
        _print_slice_report(
            "Office Posture Unseen-Subject Slice",
            (test_df["data_source"] == "office_posture").to_numpy(),
            y_test,
            y_pred,
            class_names,
        )
        _print_slice_report(
            "Biomechanical Baseline Unseen-User Slice",
            (test_df["data_source"] == "biomechanical_baseline").to_numpy(),
            y_test,
            y_pred,
            class_names,
        )

    importances = _extract_feature_importances(model)
    if importances is not None:
        print("\n--- 3. Biomechanical Feature Importances (Explainability) ---")
        sorted_indices = np.argsort(importances)[::-1]
        for rank, idx in enumerate(sorted_indices, 1):
            feat_name = cols[idx]
            imp = importances[idx]
            bar = "#" * int(imp * 40)
            print(f"  {rank:2d}. {feat_name:<28}: {imp*100:>5.1f}%  {bar}")

    print("==================================================")
    print("  Evaluation Complete & Verified                  ")
    print("==================================================")


def main():
    parser = argparse.ArgumentParser(description="PostureGuard Phase 9 - Model Evaluation")
    parser.add_argument("--test-data", type=str, default="dataset/processed/test.csv")
    parser.add_argument("--model", type=str, default="ml/models/posture_model.joblib")
    parser.add_argument("--preprocessor", type=str, default="ml/models/preprocessor.joblib")

    args = parser.parse_args()
    evaluate_model(args.test_data, args.model, args.preprocessor)


if __name__ == "__main__":
    main()
