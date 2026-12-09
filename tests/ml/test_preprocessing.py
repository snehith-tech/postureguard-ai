"""Unit tests for PostureGuard Machine Learning Preprocessing Module
Verifies cleaning, scaling, label encoding, single-vector transformation, and persistence.
"""

import math
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../ml/preprocessing")))

from preprocess import (
    FEATURE_COLUMNS,
    HAS_SKLEARN,
    TARGET_COLUMN,
    Matrix2D,
    PosturePreprocessor,
)


class TestPosturePreprocessor(unittest.TestCase):
    def setUp(self):
        self.preprocessor = PosturePreprocessor()
        self.rows = [
            {
                "neck_inclination_deg": 6.0,
                "shoulder_tilt_deg": 1.5,
                "torso_inclination_deg": 3.0,
                "torso_lateral_lean": 0.01,
                "left_elbow_angle_deg": 95.0,
                "right_elbow_angle_deg": 95.0,
                "shoulder_width_norm": 0.28,
                "head_shoulder_ratio": 0.58,
                "body_asymmetry_score": 0.03,
                "mean_visibility": 0.95,
                "participant_id": "u1",
                "label": "GOOD",
            },
            {
                "neck_inclination_deg": 18.0,
                "shoulder_tilt_deg": 4.0,
                "torso_inclination_deg": 8.0,
                "torso_lateral_lean": 0.03,
                "left_elbow_angle_deg": 82.0,
                "right_elbow_angle_deg": 84.0,
                "shoulder_width_norm": 0.27,
                "head_shoulder_ratio": 0.48,
                "body_asymmetry_score": 0.14,
                "mean_visibility": 0.92,
                "participant_id": "u1",
                "label": "WARNING",
            },
            {
                "neck_inclination_deg": 32.0,
                "shoulder_tilt_deg": 8.0,
                "torso_inclination_deg": 24.0,
                "torso_lateral_lean": 0.06,
                "left_elbow_angle_deg": 62.0,
                "right_elbow_angle_deg": 68.0,
                "shoulder_width_norm": 0.26,
                "head_shoulder_ratio": 0.31,
                "body_asymmetry_score": 0.32,
                "mean_visibility": 0.90,
                "participant_id": "u1",
                "label": "POOR",
            },
            {
                "neck_inclination_deg": 7.0,
                "shoulder_tilt_deg": 1.2,
                "torso_inclination_deg": 3.5,
                "torso_lateral_lean": 0.012,
                "left_elbow_angle_deg": 93.0,
                "right_elbow_angle_deg": 94.0,
                "shoulder_width_norm": 0.29,
                "head_shoulder_ratio": 0.59,
                "body_asymmetry_score": 0.04,
                "mean_visibility": 0.96,
                "participant_id": "u2",
                "label": "GOOD",
            },
            {
                "neck_inclination_deg": 19.0,
                "shoulder_tilt_deg": 4.2,
                "torso_inclination_deg": 9.0,
                "torso_lateral_lean": 0.032,
                "left_elbow_angle_deg": 80.0,
                "right_elbow_angle_deg": 83.0,
                "shoulder_width_norm": 0.28,
                "head_shoulder_ratio": 0.47,
                "body_asymmetry_score": 0.15,
                "mean_visibility": 0.93,
                "participant_id": "u2",
                "label": "WARNING",
            },
            {
                "neck_inclination_deg": 31.0,
                "shoulder_tilt_deg": 8.5,
                "torso_inclination_deg": 25.0,
                "torso_lateral_lean": 0.065,
                "left_elbow_angle_deg": 60.0,
                "right_elbow_angle_deg": 67.0,
                "shoulder_width_norm": 0.27,
                "head_shoulder_ratio": 0.30,
                "body_asymmetry_score": 0.33,
                "mean_visibility": 0.89,
                "participant_id": "u2",
                "label": "POOR",
            },
        ]

    def test_clean_dataset_removes_missing_and_outliers(self):
        """Test that NaN values and invalid angles are cleanly removed."""
        dirty_rows = [dict(r) for r in self.rows]
        nan_row = dict(self.rows[0])
        nan_row["neck_inclination_deg"] = float("nan")
        outlier_row = dict(self.rows[0])
        outlier_row["neck_inclination_deg"] = 150.0  # Physically impossible

        dirty_rows.extend([nan_row, outlier_row])
        cleaned, stats = self.preprocessor.clean_dataset(dirty_rows)

        self.assertEqual(len(cleaned), len(self.rows))
        self.assertEqual(stats["missing_values_dropped"], 1)
        self.assertEqual(stats["outliers_dropped"], 1)

    def test_fit_and_transform_pipeline(self):
        """Test standard scaling and label encoding."""
        self.preprocessor.fit(self.rows)
        self.assertTrue(self.preprocessor.is_fitted)

        X_scaled = self.preprocessor.transform_features(self.rows)
        self.assertEqual(X_scaled.shape, (len(self.rows), len(FEATURE_COLUMNS)))

        y_encoded = self.preprocessor.encode_labels(self.rows)
        self.assertEqual(len(y_encoded), len(self.rows))
        self.assertTrue(all(isinstance(v, int) for v in y_encoded))

    def test_transform_single_for_realtime_inference(self):
        """Test transform_single produces scaled 2D array of shape (1, 9)."""
        self.preprocessor.fit(self.rows)
        single_vector = [10.0, 2.0, 4.0, 0.015, 92.0, 93.0, 0.28, 0.55, 0.05]
        scaled = self.preprocessor.transform_single(single_vector)

        self.assertEqual(scaled.shape, (1, 9))

    def test_label_decoding(self):
        """Test decoding integers and probability distributions back to class names."""
        for label_str in ["GOOD", "WARNING", "POOR"]:
            encoded = self.preprocessor.label_encoder.transform([label_str])[0]
            decoded = self.preprocessor.decode_label(encoded)
            self.assertEqual(decoded, label_str)

        probs = [0.80, 0.15, 0.05]
        prob_dict = self.preprocessor.decode_probabilities(probs)
        self.assertEqual(len(prob_dict), 3)

    def test_persistence_roundtrip(self):
        """Test saving and loading preprocessor."""
        self.preprocessor.fit(self.rows)
        with tempfile.NamedTemporaryFile(suffix=".joblib", delete=False) as tmp:
            tmp_path = tmp.name

        try:
            self.preprocessor.save(tmp_path)
            loaded = PosturePreprocessor.load(tmp_path)
            self.assertTrue(loaded.is_fitted)
            test_vec = [10.0, 2.0, 4.0, 0.015, 92.0, 93.0, 0.28, 0.55, 0.05]
            orig_scaled = self.preprocessor.transform_single(test_vec)
            loaded_scaled = loaded.transform_single(test_vec)
            for a, b in zip(orig_scaled[0], loaded_scaled[0]):
                self.assertAlmostEqual(float(a), float(b), places=5)
        finally:
            if os.path.exists(tmp_path):
                os.remove(tmp_path)

    def test_v2_landmark_augmentation_and_occlusion(self):
        """Test train-only landmark mirroring and desk-occlusion augmentation."""
        import json
        import pandas as pd
        from augment import augment_v2_training_rows

        sample_lms = {
            "nose": {"x": 0.50, "y": 0.22, "z": -0.04, "visibility": 0.98},
            "left_eye": {"x": 0.47, "y": 0.20, "z": -0.02, "visibility": 0.97},
            "right_eye": {"x": 0.53, "y": 0.20, "z": -0.02, "visibility": 0.97},
            "left_ear": {"x": 0.44, "y": 0.22, "z": 0.0, "visibility": 0.95},
            "right_ear": {"x": 0.56, "y": 0.22, "z": 0.0, "visibility": 0.95},
            "left_shoulder": {"x": 0.38, "y": 0.38, "z": 0.02, "visibility": 0.96},
            "right_shoulder": {"x": 0.62, "y": 0.38, "z": 0.02, "visibility": 0.96},
            "left_hip": {"x": 0.42, "y": 0.80, "z": 0.0, "visibility": 0.92},
            "right_hip": {"x": 0.58, "y": 0.80, "z": 0.0, "visibility": 0.92},
        }
        df = pd.DataFrame(
            [
                {
                    "participant_id": "u1",
                    "session_id": "s1",
                    "frame_width": 1280,
                    "frame_height": 720,
                    "label": "GOOD",
                    "landmarks_json": json.dumps(sample_lms),
                    "world_landmarks_json": "",
                }
            ]
        )
        aug_df = augment_v2_training_rows(df, seed=42, copies_per_row=2)
        self.assertEqual(len(aug_df), 3)
        self.assertIn("neck_forward_pitch_deg", aug_df.columns)
        self.assertIn("hips_visible", aug_df.columns)


if __name__ == "__main__":
    unittest.main()
