"""PostureGuard - Machine Learning Training Script
Trains and calibrates the production posture classifier on standardized ergonomic
features and exports the serialized model artifact for real-time inference.
"""

import argparse
import json
import os
import sys
import time
from typing import Any, Dict, List, Optional
import joblib
import numpy as np
import pandas as pd
from sklearn.calibration import CalibratedClassifierCV
from sklearn.ensemble import RandomForestClassifier
from sklearn.metrics import accuracy_score
from sklearn.model_selection import StratifiedGroupKFold

_training_dir = os.path.abspath(os.path.dirname(__file__))
_preproc_dir = os.path.abspath(os.path.join(_training_dir, "../preprocessing"))
for _p in (_training_dir, _preproc_dir):
    if _p not in sys.path:
        sys.path.insert(0, _p)

from compare_models import build_hybrid_ensemble
from preprocess import FEATURE_COLUMNS, TARGET_COLUMN, VALID_CLASSES, PosturePreprocessor


def _resolve_group_cv(train_df: pd.DataFrame, X_train: np.ndarray, y_train: np.ndarray, n_splits: int = 3) -> Any:
    grp_col = None
    if "eval_group" in train_df.columns and train_df["eval_group"].nunique() >= n_splits:
        grp_col = "eval_group"
    elif "participant_id" in train_df.columns and train_df["participant_id"].nunique() >= n_splits:
        grp_col = "participant_id"
    if grp_col is not None:
        splits = min(n_splits, int(train_df[grp_col].nunique()))
        sgkf = StratifiedGroupKFold(n_splits=splits)
        return list(sgkf.split(X_train, y_train, groups=train_df[grp_col].to_numpy()))
    return n_splits


def train_production_model(
    train_csv: str = "dataset/processed/train.csv",
    preprocessor_path: str = "ml/models/preprocessor.joblib",
    model_output: str = "ml/models/posture_model.joblib",
    metadata_output: str = "ml/models/model_metadata.json",
    n_estimators: int = 160,
    max_depth: int = 12,
    min_samples_leaf: int = 2,
    calibrate: bool = True,
    model_kind: str = "stacking",
    dataset_source: str = "processed_csv",
    real_samples: int = 0,
    source_breakdown: Optional[Dict[str, int]] = None,
    random_state: int = 42,
) -> Any:
    """Trains, calibrates, and serializes the production posture model."""
    print("Loading training dataset...")
    train_df = pd.read_csv(train_csv)
    preprocessor = PosturePreprocessor.load(preprocessor_path)
    cols = getattr(preprocessor, "feature_columns", FEATURE_COLUMNS)

    X_train = preprocessor.transform_features(train_df)
    y_train = np.asarray(preprocessor.encode_labels(train_df[TARGET_COLUMN]))

    print(f"Training features shape: {X_train.shape} ({len(cols)} features)")
    print(f"Target distribution: {pd.Series(y_train).value_counts().to_dict()}")

    ensemble_members: List[str] = []
    cv_arg = _resolve_group_cv(train_df, X_train, y_train, n_splits=3) if len(train_df) >= 30 else 2

    if model_kind == "stacking" and len(train_df) >= 45:
        model: Any
        model, ensemble_members = build_hybrid_ensemble(
            kind="stacking",
            cv=cv_arg,
            random_state=random_state,
            include_mlp=False,
        )
        model_type_name = "StackingHybridEnsemble"
        is_calibrated = True
    elif model_kind == "voting":
        base_clf, ensemble_members = build_hybrid_ensemble(
            kind="voting",
            random_state=random_state,
            include_mlp=False,
        )
        if calibrate and len(train_df) >= 90:
            model = CalibratedClassifierCV(estimator=base_clf, method="sigmoid", cv=cv_arg)
            is_calibrated = True
        else:
            model = base_clf
            is_calibrated = False
        model_type_name = "SoftVotingHybridEnsemble"
    else:
        base_rf = RandomForestClassifier(
            n_estimators=n_estimators,
            max_depth=max_depth,
            min_samples_split=4,
            min_samples_leaf=min_samples_leaf,
            class_weight="balanced_subsample",
            random_state=random_state,
            n_jobs=1,
        )
        if calibrate and len(train_df) >= 90:
            model = CalibratedClassifierCV(estimator=base_rf, method="sigmoid", cv=cv_arg)
            is_calibrated = True
        else:
            model = base_rf
            is_calibrated = False
        model_type_name = "RandomForestClassifier"
        ensemble_members = ["Random Forest"]

    t0 = time.time()
    model.fit(X_train, y_train)
    train_time = time.time() - t0
    print(f"Model training ({model_type_name}) completed in {train_time:.3f} seconds.")

    y_pred = model.predict(X_train)
    train_acc = accuracy_score(y_train, y_pred)
    print(f"Training Set Accuracy: {train_acc * 100:.2f}%")

    os.makedirs(os.path.dirname(model_output), exist_ok=True)
    joblib.dump(model, model_output)
    print(f"Production model saved to: {model_output}")

    metadata: Dict[str, Any] = {
        "model_type": model_type_name,
        "ensemble_members": ensemble_members,
        "calibrated": is_calibrated,
        "n_estimators": n_estimators,
        "max_depth": max_depth,
        "features": list(cols),
        "classes": list(preprocessor.label_encoder.classes_),
        "training_accuracy": round(float(train_acc), 4),
        "training_samples": len(train_df),
        "real_samples": int(real_samples),
        "dataset_source": dataset_source,
        "trained_at": time.strftime("%Y-%m-%d %H:%M:%SZ", time.gmtime()),
    }
    if source_breakdown:
        metadata["source_breakdown"] = {k: int(v) for k, v in source_breakdown.items()}
    with open(metadata_output, "w", encoding="utf-8") as f:
        json.dump(metadata, f, indent=2)
    print(f"Model metadata exported to: {metadata_output}")

    return model


def main():
    parser = argparse.ArgumentParser(description="PostureGuard - Model Training")
    parser.add_argument("--train-data", type=str, default="dataset/processed/train.csv")
    parser.add_argument("--preprocessor", type=str, default="ml/models/preprocessor.joblib")
    parser.add_argument("--output", type=str, default="ml/models/posture_model.joblib")
    parser.add_argument("--metadata", type=str, default="ml/models/model_metadata.json")
    parser.add_argument("--model-kind", type=str, default="stacking", choices=["stacking", "voting", "random_forest"])
    parser.add_argument("--n-estimators", type=int, default=160)
    parser.add_argument("--max-depth", type=int, default=12)

    args = parser.parse_args()

    print("==================================================")
    print("  PostureGuard: Training Production ML Model      ")
    print("==================================================")

    train_production_model(
        train_csv=args.train_data,
        preprocessor_path=args.preprocessor,
        model_output=args.output,
        metadata_output=args.metadata,
        model_kind=args.model_kind,
        n_estimators=args.n_estimators,
        max_depth=args.max_depth,
    )
    print("==================================================")
    print("  Model Training Complete & Ready for Evaluation  ")
    print("==================================================")


if __name__ == "__main__":
    main()
