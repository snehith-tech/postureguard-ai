"""PostureGuard - Model Comparison & Selection
Trains and benchmarks multiple classification models using leak-free group-aware
cross-validation (StratifiedGroupKFold) with per-fold scaling pipelines:
- Logistic Regression, Decision Tree, Random Forest, Extra Trees
- HistGradientBoosting, XGBoost, LightGBM, MLP Neural Classifier
- Soft Voting Ensemble & Stacking Ensemble
"""

import argparse
import os
import sys
import time
from typing import Any, Dict, List, Optional, Tuple
import numpy as np
import pandas as pd
from sklearn.ensemble import (
    ExtraTreesClassifier,
    HistGradientBoostingClassifier,
    RandomForestClassifier,
    StackingClassifier,
    VotingClassifier,
)
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import (
    accuracy_score,
    confusion_matrix,
    f1_score,
    precision_score,
    recall_score,
)
from sklearn.model_selection import StratifiedGroupKFold, StratifiedKFold, cross_val_score
from sklearn.neural_network import MLPClassifier
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler
from sklearn.tree import DecisionTreeClassifier

# Add ml/preprocessing to path
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../preprocessing")))
from preprocess import FEATURE_COLUMNS, TARGET_COLUMN, VALID_CLASSES, PosturePreprocessor


def _resolve_cv_splitter(train_df: pd.DataFrame, y_train: Any):
    group_col: Optional[str] = None
    if "eval_group" in train_df.columns and train_df["eval_group"].nunique() >= 3:
        group_col = "eval_group"
    elif "participant_id" in train_df.columns and train_df["participant_id"].nunique() >= 3:
        group_col = "participant_id"
    elif "session_id" in train_df.columns and train_df["session_id"].nunique() >= 3:
        group_col = "session_id"

    if group_col is not None:
        n_groups = train_df[group_col].nunique()
        n_splits = min(5, n_groups)
        return StratifiedGroupKFold(n_splits=n_splits, shuffle=True, random_state=42), train_df[group_col].to_numpy()

    return StratifiedKFold(n_splits=5, shuffle=True, random_state=42), None


def _make_base_learners(random_state: int = 42) -> Dict[str, Any]:
    """Creates fresh instances of all configured candidate classifiers."""
    learners: Dict[str, Any] = {
        "Logistic Regression": LogisticRegression(
            max_iter=1500, class_weight="balanced", random_state=random_state
        ),
        "Decision Tree": DecisionTreeClassifier(
            max_depth=6, min_samples_leaf=3, class_weight="balanced", random_state=random_state
        ),
        "Random Forest": RandomForestClassifier(
            n_estimators=160,
            max_depth=12,
            min_samples_leaf=2,
            class_weight="balanced_subsample",
            random_state=random_state,
            n_jobs=1,
        ),
        "Extra Trees": ExtraTreesClassifier(
            n_estimators=180,
            max_depth=14,
            min_samples_leaf=2,
            class_weight="balanced",
            random_state=random_state,
            n_jobs=1,
        ),
        "HistGradientBoosting": HistGradientBoostingClassifier(
            max_depth=6,
            learning_rate=0.06,
            max_iter=180,
            l2_regularization=0.5,
            random_state=random_state,
        ),
        "MLP Neural Net": MLPClassifier(
            hidden_layer_sizes=(96, 48),
            max_iter=120,
            alpha=1e-3,
            early_stopping=True,
            random_state=random_state,
        ),
    }

    try:
        from xgboost import XGBClassifier

        learners["XGBoost"] = XGBClassifier(
            n_estimators=240,
            max_depth=6,
            learning_rate=0.06,
            subsample=0.85,
            colsample_bytree=0.85,
            reg_lambda=1.5,
            eval_metric="mlogloss",
            n_jobs=1,
            random_state=random_state,
        )
    except ImportError:
        pass

    try:
        from lightgbm import LGBMClassifier

        learners["LightGBM"] = LGBMClassifier(
            n_estimators=240,
            max_depth=7,
            num_leaves=31,
            learning_rate=0.06,
            subsample=0.85,
            subsample_freq=1,
            colsample_bytree=0.85,
            class_weight="balanced",
            n_jobs=1,
            verbose=-1,
            random_state=random_state,
        )
    except ImportError:
        pass

    return learners


def build_hybrid_ensemble(
    kind: str = "stacking",
    cv: Any = 3,
    random_state: int = 42,
    include_mlp: bool = False,
) -> Tuple[Any, List[str]]:
    """Builds a low-latency GBDT hybrid ensemble (XGBoost + LightGBM, with sklearn fallback)."""
    fresh = _make_base_learners(random_state=random_state)
    if "XGBoost" in fresh and "LightGBM" in fresh:
        preferred_order = ["XGBoost", "LightGBM"]
    else:
        preferred_order = [k for k in ("XGBoost", "LightGBM", "HistGradientBoosting", "Extra Trees") if k in fresh]
    if include_mlp and "MLP Neural Net" in fresh:
        preferred_order.append("MLP Neural Net")

    weight_map = {
        "XGBoost": 1.2,
        "LightGBM": 1.0,
        "HistGradientBoosting": 1.2,
        "Extra Trees": 1.0,
        "MLP Neural Net": 0.6,
    }
    estimators = []
    weights = []
    member_names = []
    for name in preferred_order:
        slug = name.lower().replace(" ", "_")
        estimators.append((slug, fresh[name]))
        weights.append(weight_map[name])
        member_names.append(name)

    if kind == "voting":
        return VotingClassifier(estimators=estimators, voting="soft", weights=weights, n_jobs=1), member_names

    return (
        StackingClassifier(
            estimators=estimators,
            final_estimator=LogisticRegression(max_iter=1000, C=1.0, random_state=random_state),
            cv=cv,
            stack_method="predict_proba",
            n_jobs=1,
        ),
        member_names,
    )


def benchmark_models(
    train_df: pd.DataFrame,
    test_df: pd.DataFrame,
    preprocessor: PosturePreprocessor,
) -> Dict[str, Dict[str, Any]]:
    """Trains each candidate model using leak-free per-fold scaling and group CV."""
    cols = getattr(preprocessor, "feature_columns", FEATURE_COLUMNS)
    X_raw_train = train_df[cols].to_numpy(dtype=np.float64)
    y_train = np.asarray(preprocessor.encode_labels(train_df[TARGET_COLUMN]))
    X_train = preprocessor.transform_features(train_df)
    X_test = preprocessor.transform_features(test_df)
    y_test = np.asarray(preprocessor.encode_labels(test_df[TARGET_COLUMN]))

    candidates = _make_base_learners(random_state=42)
    voting_ens, _ = build_hybrid_ensemble(kind="voting", random_state=42)
    stack_ens, _ = build_hybrid_ensemble(kind="stacking", cv=3, random_state=42)
    candidates["Soft Voting Ensemble"] = voting_ens
    candidates["Stacking Ensemble"] = stack_ens

    results = {}
    cv, groups = _resolve_cv_splitter(train_df, y_train)

    for name, clf in candidates.items():
        t_start = time.perf_counter()
        print(f"  -> Benchmarking {name}...", flush=True)
        pipe = Pipeline([("scaler", StandardScaler()), ("clf", clf)])
        if groups is not None:
            cv_scores = cross_val_score(pipe, X_raw_train, y_train, cv=cv, groups=groups, scoring="f1_macro")
        else:
            cv_scores = cross_val_score(pipe, X_raw_train, y_train, cv=cv, scoring="f1_macro")

        # Fit on full scaled training split
        clf.fit(X_train, y_train)

        # Measure predict_proba latency per sample (matches live inference)
        t0 = time.perf_counter()
        for _ in range(100):
            if hasattr(clf, "predict_proba"):
                _ = clf.predict_proba(X_test[0:1])
            else:
                _ = clf.predict(X_test[0:1])
        latency_ms = ((time.perf_counter() - t0) / 100.0) * 1000.0

        y_pred = clf.predict(X_test)
        acc = accuracy_score(y_test, y_pred)
        prec = precision_score(y_test, y_pred, average="macro", zero_division=0)
        rec = recall_score(y_test, y_pred, average="macro", zero_division=0)
        f1 = f1_score(y_test, y_pred, average="macro", zero_division=0)
        cm = confusion_matrix(y_test, y_pred)
        elapsed = time.perf_counter() - t_start
        print(f"     done in {elapsed:.1f}s | CV F1={np.mean(cv_scores):.4f} | Test Acc={acc*100:.2f}% | Latency={latency_ms:.2f}ms", flush=True)

        results[name] = {
            "model": clf,
            "cv_f1_mean": float(np.mean(cv_scores)),
            "cv_f1_std": float(np.std(cv_scores)),
            "test_accuracy": float(acc),
            "test_precision": float(prec),
            "test_recall": float(rec),
            "test_f1": float(f1),
            "latency_ms": latency_ms,
            "confusion_matrix": cm,
            "predictions": y_pred,
        }

    return results


def print_comparison_table(results: Dict[str, Dict[str, Any]]) -> str:
    """Formats benchmark results into a scannable console report."""
    header = (
        f"{'Model Candidate':<22} | {'CV F1 (Mean±Std)':<18} | "
        f"{'Accuracy':<10} | {'Precision':<10} | {'Recall':<10} | {'F1-Score':<10} | {'Latency (ms)':<12}"
    )
    separator = "-" * len(header)
    print("\n" + separator)
    print("                    MODEL CANDIDATE BENCHMARK RESULTS")
    print(separator)
    print(header)
    print(separator)

    best_name = None
    best_f1 = -1.0

    for name, r in results.items():
        cv_str = f"{r['cv_f1_mean']:.3f} ± {r['cv_f1_std']:.3f}"
        print(
            f"{name:<22} | {cv_str:<18} | "
            f"{r['test_accuracy']*100:>8.2f}% | {r['test_precision']:>9.3f}  | "
            f"{r['test_recall']:>9.3f}  | {r['test_f1']:>9.3f}  | {r['latency_ms']:>10.3f} ms"
        )
        if r["test_f1"] > best_f1:
            best_f1 = r["test_f1"]
            best_name = name

    print(separator)
    print(f"\n[SELECTION] Recommended Production Model: '{best_name}' (Highest Test F1: {best_f1:.3f})\n")
    return best_name


def main():
    parser = argparse.ArgumentParser(description="PostureGuard Phase 9 - Model Comparison")
    parser.add_argument("--train-data", type=str, default="dataset/processed/train.csv")
    parser.add_argument("--test-data", type=str, default="dataset/processed/test.csv")
    parser.add_argument("--preprocessor", type=str, default="ml/models/preprocessor.joblib")

    args = parser.parse_args()

    print("==================================================")
    print("  PostureGuard: Machine Learning Model Benchmark  ")
    print("==================================================")

    if not os.path.exists(args.train_data) or not os.path.exists(args.test_data):
        print("[ERROR] Processed datasets not found. Run 'python ml/preprocessing/preprocess.py' first.")
        sys.exit(1)

    train_df = pd.read_csv(args.train_data)
    test_df = pd.read_csv(args.test_data)
    preprocessor = PosturePreprocessor.load(args.preprocessor)

    results = benchmark_models(train_df, test_df, preprocessor)
    best_model_name = print_comparison_table(results)

    # Print confusion matrix for best model
    best_res = results[best_model_name]
    print(f"--- Confusion Matrix for '{best_model_name}' ---")
    classes = preprocessor.label_encoder.classes_
    cm_df = pd.DataFrame(best_res["confusion_matrix"], index=[f"Actual {c}" for c in classes], columns=[f"Pred {c}" for c in classes])
    print(cm_df)


if __name__ == "__main__":
    main()
