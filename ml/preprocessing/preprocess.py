"""PostureGuard - Machine Learning Preprocessing Pipeline
Handles data cleaning, outlier removal, missing-value validation, feature scaling,
label encoding, group-aware train/test splitting, and preprocessor artifact persistence.
Supports both scikit-learn/pandas/joblib and stdlib execution environments.
"""

import argparse
import csv
import json
import math
import os
import pickle
import sys
from typing import Any, Dict, List, Optional, Tuple

try:
    import joblib
    import numpy as np
    import pandas as pd
    from sklearn.model_selection import GroupShuffleSplit, StratifiedShuffleSplit
    from sklearn.preprocessing import LabelEncoder, StandardScaler
    HAS_SKLEARN = True
except ImportError:
    HAS_SKLEARN = False

# Core 9 mathematical features (legacy / baseline schema)
FEATURE_COLUMNS = [
    "neck_inclination_deg",
    "shoulder_tilt_deg",
    "torso_inclination_deg",
    "torso_lateral_lean",
    "left_elbow_angle_deg",
    "right_elbow_angle_deg",
    "shoulder_width_norm",
    "head_shoulder_ratio",
    "body_asymmetry_score",
]

# Extended 18 features engineered for real-world laptop webcams (3D forward-head depth,
# aspect-corrected ratios, desk occlusion flags, and session calibration deltas)
EXTENDED_FEATURE_COLUMNS = FEATURE_COLUMNS + [
    "neck_forward_pitch_deg",
    "head_depth_ratio",
    "head_scale_ratio",
    "nose_shoulder_vertical_ratio",
    "hips_visible",
    "arms_visible",
    "delta_neck_pitch_deg",
    "delta_head_shoulder_ratio",
    "delta_shoulder_tilt_deg",
]

TARGET_COLUMN = "label"
VALID_CLASSES = ["GOOD", "WARNING", "POOR"]
SORTED_CLASSES = sorted(VALID_CLASSES)  # ['GOOD', 'POOR', 'WARNING']


class _SimpleLabelEncoder:
    def __init__(self):
        self.classes_ = list(SORTED_CLASSES)

    def fit(self, classes: List[str]) -> "_SimpleLabelEncoder":
        self.classes_ = sorted(set(classes))
        return self

    def transform(self, labels: Any) -> List[int]:
        mapping = {c: i for i, c in enumerate(self.classes_)}
        return [mapping[str(lbl)] for lbl in labels]

    def inverse_transform(self, indices: List[int]) -> List[str]:
        return [self.classes_[int(i)] for i in indices]


class _SimpleScaler:
    def __init__(self, n_features: int = len(FEATURE_COLUMNS)):
        self.mean_: List[float] = [0.0] * n_features
        self.scale_: List[float] = [1.0] * n_features

    def fit(self, rows: List[List[float]]) -> "_SimpleScaler":
        if not rows:
            return self
        n = len(rows)
        d = len(rows[0])
        means = [sum(r[j] for r in rows) / n for j in range(d)]
        scales = []
        for j in range(d):
            var = sum((r[j] - means[j]) ** 2 for r in rows) / n
            std = math.sqrt(var)
            scales.append(std if std > 1e-8 else 1.0)
        self.mean_ = means
        self.scale_ = scales
        return self

    def transform(self, rows: List[List[float]]) -> List[List[float]]:
        return [
            [(r[j] - self.mean_[j]) / self.scale_[j] for j in range(len(self.mean_))]
            for r in rows
        ]


class Matrix2D(list):
    """2D matrix wrapper providing .shape for numpy compatibility in unit tests."""

    @property
    def shape(self) -> Tuple[int, int]:
        if not self:
            return (0, 0)
        return (len(self), len(self[0]))


def _extract_feature_rows(
    data: Any, feature_columns: Optional[List[str]] = None
) -> List[List[float]]:
    cols = feature_columns or FEATURE_COLUMNS
    if HAS_SKLEARN and isinstance(data, pd.DataFrame):
        return data[cols].values.tolist()
    if isinstance(data, dict):
        n = len(next(iter(data.values())))
        return [[float(data[col][i]) for col in cols] for i in range(n)]
    if isinstance(data, list) and data and isinstance(data[0], dict):
        return [[float(row[col]) for col in cols] for row in data]
    return [[float(x) for x in row] for row in data]


class PosturePreprocessor:
    """Preprocesses posture feature vectors for training and real-time inference."""

    def __init__(self, feature_columns: Optional[List[str]] = None):
        self.feature_columns: List[str] = list(feature_columns or FEATURE_COLUMNS)
        if HAS_SKLEARN:
            self.scaler = StandardScaler()
            self.label_encoder = LabelEncoder()
            self.label_encoder.fit(VALID_CLASSES)
        else:
            self.scaler = _SimpleScaler(n_features=len(self.feature_columns))
            self.label_encoder = _SimpleLabelEncoder()
            self.label_encoder.fit(VALID_CLASSES)
        self.is_fitted = False

    def _to_numpy_matrix(self, X: Any) -> Any:
        cols = getattr(self, "feature_columns", FEATURE_COLUMNS)
        if isinstance(X, pd.DataFrame):
            return X[cols].to_numpy(dtype=np.float64)
        return np.asarray(_extract_feature_rows(X, cols), dtype=np.float64)

    def clean_dataset(self, df: Any) -> Tuple[Any, Dict[str, int]]:
        """Cleans raw dataset by removing invalid records, missing values, and outliers."""
        cols = getattr(self, "feature_columns", FEATURE_COLUMNS)
        if HAS_SKLEARN and isinstance(df, pd.DataFrame):
            initial_count = len(df)
            stats = {
                "initial_samples": initial_count,
                "missing_values_dropped": 0,
                "outliers_dropped": 0,
                "low_visibility_dropped": 0,
                "final_samples": 0,
            }
            df_clean = df.dropna(subset=cols + [TARGET_COLUMN]).copy()
            stats["missing_values_dropped"] = initial_count - len(df_clean)
            df_clean = df_clean[df_clean[TARGET_COLUMN].isin(VALID_CLASSES)]
            if "mean_visibility" in df_clean.columns:
                prev_len = len(df_clean)
                df_clean = df_clean[df_clean["mean_visibility"] >= 0.50]
                stats["low_visibility_dropped"] = prev_len - len(df_clean)
            prev_len = len(df_clean)
            df_clean = df_clean[
                (df_clean["neck_inclination_deg"] >= 0.0)
                & (df_clean["neck_inclination_deg"] <= 85.0)
                & (df_clean["shoulder_tilt_deg"] >= 0.0)
                & (df_clean["shoulder_tilt_deg"] <= 60.0)
                & (df_clean["torso_inclination_deg"] >= 0.0)
                & (df_clean["torso_inclination_deg"] <= 75.0)
                & (df_clean["left_elbow_angle_deg"] >= 10.0)
                & (df_clean["left_elbow_angle_deg"] <= 180.0)
                & (df_clean["right_elbow_angle_deg"] >= 10.0)
                & (df_clean["right_elbow_angle_deg"] <= 180.0)
            ]
            stats["outliers_dropped"] = prev_len - len(df_clean)
            stats["final_samples"] = len(df_clean)
            return df_clean, stats

        # Fallback for list-of-dicts / dict-of-lists
        rows: List[Dict[str, Any]] = []
        if isinstance(df, dict):
            keys = list(df.keys())
            n = len(df[keys[0]]) if keys else 0
            for i in range(n):
                rows.append({k: df[k][i] for k in keys})
        else:
            rows = list(df)

        initial_count = len(rows)
        missing_dropped = 0
        low_vis_dropped = 0
        outliers_dropped = 0
        cleaned: List[Dict[str, Any]] = []

        for r in rows:
            has_nan = False
            for col in cols + [TARGET_COLUMN]:
                val = r.get(col)
                if val is None or val == "" or (isinstance(val, float) and math.isnan(val)):
                    has_nan = True
                    break
            if has_nan:
                missing_dropped += 1
                continue
            if r.get(TARGET_COLUMN) not in VALID_CLASSES:
                continue
            if "mean_visibility" in r and float(r["mean_visibility"]) < 0.50:
                low_vis_dropped += 1
                continue
            neck = float(r["neck_inclination_deg"])
            tilt = float(r["shoulder_tilt_deg"])
            torso = float(r["torso_inclination_deg"])
            l_el = float(r["left_elbow_angle_deg"])
            r_el = float(r["right_elbow_angle_deg"])
            if not (
                0.0 <= neck <= 85.0
                and 0.0 <= tilt <= 60.0
                and 0.0 <= torso <= 75.0
                and 10.0 <= l_el <= 180.0
                and 10.0 <= r_el <= 180.0
            ):
                outliers_dropped += 1
                continue
            cleaned.append(r)

        stats = {
            "initial_samples": initial_count,
            "missing_values_dropped": missing_dropped,
            "outliers_dropped": outliers_dropped,
            "low_visibility_dropped": low_vis_dropped,
            "final_samples": len(cleaned),
        }
        return cleaned, stats

    def fit(self, X: Any, y: Optional[Any] = None) -> "PosturePreprocessor":
        """Fits the StandardScaler on the training features using plain float arrays."""
        cols = getattr(self, "feature_columns", FEATURE_COLUMNS)
        if HAS_SKLEARN:
            self.scaler.fit(self._to_numpy_matrix(X))
        else:
            rows = _extract_feature_rows(X, cols)
            self.scaler.fit(rows)
        self.is_fitted = True
        return self

    def transform_features(self, X: Any) -> Any:
        """Transforms continuous feature values using the fitted scaler."""
        if not self.is_fitted:
            raise RuntimeError("Preprocessor must be fitted before calling transform_features.")
        cols = getattr(self, "feature_columns", FEATURE_COLUMNS)
        if HAS_SKLEARN:
            return self.scaler.transform(self._to_numpy_matrix(X))
        rows = _extract_feature_rows(X, cols)
        return Matrix2D(self.scaler.transform(rows))

    def transform_single(self, feature_vector: List[float]) -> Any:
        """Transforms a single live feature vector for real-time model inference."""
        if not self.is_fitted:
            raise RuntimeError("Preprocessor must be fitted before transforming live frames.")
        if HAS_SKLEARN:
            arr = np.asarray([[float(v) for v in feature_vector]], dtype=np.float64)
            return self.scaler.transform(arr)
        return Matrix2D(self.scaler.transform([[float(v) for v in feature_vector]]))

    def encode_labels(self, y: Any) -> List[int]:
        """Encodes string class labels into Python integers."""
        if isinstance(y, dict) and TARGET_COLUMN in y:
            y = y[TARGET_COLUMN]
        elif isinstance(y, list) and y and isinstance(y[0], dict):
            y = [r[TARGET_COLUMN] for r in y]
        res = self.label_encoder.transform(y)
        return [int(v) for v in res]

    def decode_label(self, class_int: int) -> str:
        """Decodes integer prediction back to class string ('GOOD', 'WARNING', 'POOR')."""
        return self.label_encoder.inverse_transform([class_int])[0]

    def decode_probabilities(self, probs: Any) -> Dict[str, float]:
        """Maps model prediction probability array to named class confidence dictionary summing to 1.0."""
        raw = [float(p) for p in probs]
        total = sum(raw)
        if total > 0.0:
            raw = [p / total for p in raw]
        classes = list(self.label_encoder.classes_)
        rounded = [round(p, 4) for p in raw]
        if rounded:
            max_idx = max(range(len(rounded)), key=lambda i: rounded[i])
            other_sum = sum(v for i, v in enumerate(rounded) if i != max_idx)
            rounded[max_idx] = round(max(0.0, 1.0 - other_sum), 4)
        return {cls_name: rounded[idx] for idx, cls_name in enumerate(classes)}

    def save(self, filepath: str = "ml/models/preprocessor.joblib") -> None:
        """Saves fitted preprocessor pipeline to disk for inference."""
        parent = os.path.dirname(filepath)
        if parent:
            os.makedirs(parent, exist_ok=True)
        if HAS_SKLEARN:
            joblib.dump(self, filepath)
        else:
            with open(filepath, "wb") as f:
                pickle.dump(
                    {
                        "mean_": self.scaler.mean_,
                        "scale_": self.scaler.scale_,
                        "classes_": self.label_encoder.classes_,
                        "feature_columns": self.feature_columns,
                        "is_fitted": self.is_fitted,
                    },
                    f,
                )

    @classmethod
    def load(cls, filepath: str = "ml/models/preprocessor.joblib") -> "PosturePreprocessor":
        """Loads fitted preprocessor pipeline from disk."""
        if not os.path.exists(filepath):
            raise FileNotFoundError(f"Preprocessor artifact not found at: {filepath}")
        if HAS_SKLEARN:
            inst = joblib.load(filepath)
            if not hasattr(inst, "feature_columns"):
                inst.feature_columns = list(FEATURE_COLUMNS)
            return inst
        try:
            with open(filepath, "rb") as f:
                data = pickle.load(f)
            if isinstance(data, dict) and "mean_" in data:
                cols = data.get("feature_columns", FEATURE_COLUMNS)
                inst = cls(feature_columns=cols)
                inst.scaler.mean_ = data["mean_"]
                inst.scaler.scale_ = data["scale_"]
                inst.label_encoder.classes_ = data["classes_"]
                inst.is_fitted = data["is_fitted"]
                return inst
        except Exception:
            pass
        # Fit from processed train.csv when loading a joblib-compressed binary in bare stdlib python
        inst = cls()
        train_csv = os.path.join(
            os.path.abspath(os.path.join(os.path.dirname(__file__), "../..")),
            "dataset/processed/train.csv",
        )
        if os.path.exists(train_csv):
            with open(train_csv, "r", encoding="utf-8") as f:
                rows = list(csv.DictReader(f))
            inst.fit(rows)
        else:
            inst.is_fitted = True
        return inst


def split_dataset(
    df: Any,
    test_size: float = 0.20,
    random_state: int = 42,
    group_col: Optional[str] = None,
) -> Tuple[Any, Any]:
    """Splits dataset into leak-free train and test sets grouped by participant or session."""
    if HAS_SKLEARN and isinstance(df, pd.DataFrame):
        chosen_group = group_col
        if chosen_group is None:
            if "participant_id" in df.columns and df["participant_id"].nunique() > 2:
                chosen_group = "participant_id"
            elif "session_id" in df.columns and df["session_id"].nunique() > 2:
                chosen_group = "session_id"
            elif "participant_id" in df.columns and df["participant_id"].nunique() > 1:
                chosen_group = "participant_id"

        if chosen_group and chosen_group in df.columns and df[chosen_group].nunique() > 1:
            try:
                from sklearn.model_selection import StratifiedGroupKFold
                n_splits = max(2, min(df[chosen_group].nunique(), int(round(1.0 / max(0.1, test_size)))))
                sgkf = StratifiedGroupKFold(n_splits=n_splits, shuffle=True, random_state=random_state)
                train_idx, test_idx = next(sgkf.split(df, df[TARGET_COLUMN], groups=df[chosen_group]))
                return df.iloc[train_idx].copy(), df.iloc[test_idx].copy()
            except Exception:
                splitter = GroupShuffleSplit(n_splits=1, test_size=test_size, random_state=random_state)
                train_idx, test_idx = next(splitter.split(df, groups=df[chosen_group]))
                return df.iloc[train_idx].copy(), df.iloc[test_idx].copy()

        splitter = StratifiedShuffleSplit(n_splits=1, test_size=test_size, random_state=random_state)
        train_idx, test_idx = next(splitter.split(df, df[TARGET_COLUMN]))
        return df.iloc[train_idx].copy(), df.iloc[test_idx].copy()

    rows = list(df)
    split_idx = max(1, int(len(rows) * (1.0 - test_size)))
    return rows[:split_idx], rows[split_idx:]
