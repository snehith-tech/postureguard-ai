"""Unit tests for PostureGuard Machine Learning Training & Inference
Verifies model artifact existence, prediction outputs, probability distributions, and metadata validity.
"""

import json
import os
import sys
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../computer_vision")))
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../ml/preprocessing")))

from features import PostureFeatures
from posture_monitor import MLPostureInference
from preprocess import EXTENDED_FEATURE_COLUMNS, FEATURE_COLUMNS, PosturePreprocessor


class TestModelTraining(unittest.TestCase):
    def setUp(self):
        self.model_path = "ml/models/posture_model.joblib"
        self.preprocessor_path = "ml/models/preprocessor.joblib"
        self.metadata_path = "ml/models/model_metadata.json"
        self.inference = MLPostureInference(
            model_path=self.model_path,
            preprocessor_path=self.preprocessor_path,
        )

    def test_artifacts_exist(self):
        """Verify that model, preprocessor, and metadata artifacts exist."""
        self.assertTrue(os.path.exists(self.model_path), f"Missing {self.model_path}")
        self.assertTrue(os.path.exists(self.preprocessor_path), f"Missing {self.preprocessor_path}")
        self.assertTrue(os.path.exists(self.metadata_path), f"Missing {self.metadata_path}")
        self.assertTrue(self.inference.is_loaded)

    def test_model_inference_on_single_sample(self):
        """Test model inference on upright and poor posture feature vectors."""
        upright_features = PostureFeatures(
            neck_inclination_deg=6.0,
            shoulder_tilt_deg=1.2,
            torso_inclination_deg=3.0,
            torso_lateral_lean=0.01,
            left_elbow_angle_deg=95.0,
            right_elbow_angle_deg=95.0,
            shoulder_width_norm=0.28,
            head_shoulder_ratio=0.58,
            body_asymmetry_score=0.03,
            is_valid=True,
            missing_landmarks=[],
        )
        pred_label, _, _ = self.inference.predict(upright_features)
        self.assertEqual(pred_label, "GOOD")

        poor_features = PostureFeatures(
            neck_inclination_deg=32.0,
            shoulder_tilt_deg=6.0,
            torso_inclination_deg=26.0,
            torso_lateral_lean=0.06,
            left_elbow_angle_deg=60.0,
            right_elbow_angle_deg=65.0,
            shoulder_width_norm=0.27,
            head_shoulder_ratio=0.29,
            body_asymmetry_score=0.32,
            is_valid=True,
            missing_landmarks=[],
        )
        pred_poor_label, _, _ = self.inference.predict(poor_features)
        self.assertEqual(pred_poor_label, "POOR")

    def test_probability_distribution(self):
        """Test predict outputs valid probabilities summing to 1.0."""
        warn_features = PostureFeatures(
            neck_inclination_deg=18.0,
            shoulder_tilt_deg=3.5,
            torso_inclination_deg=8.0,
            torso_lateral_lean=0.03,
            left_elbow_angle_deg=80.0,
            right_elbow_angle_deg=82.0,
            shoulder_width_norm=0.28,
            head_shoulder_ratio=0.48,
            body_asymmetry_score=0.12,
            is_valid=True,
            missing_landmarks=[],
        )
        pred_class, prob_dict, conf = self.inference.predict(warn_features)

        self.assertEqual(len(prob_dict), 3)
        self.assertAlmostEqual(sum(prob_dict.values()), 1.0, places=4)
        self.assertIn("GOOD", prob_dict)
        self.assertIn("WARNING", prob_dict)
        self.assertIn("POOR", prob_dict)
        self.assertEqual(pred_class, "WARNING")
        self.assertGreater(conf, 0.5)

    def test_metadata_structure(self):
        """Verify model metadata structure and parameters."""
        with open(self.metadata_path, "r", encoding="utf-8") as f:
            meta = json.load(f)

        self.assertIn(
            meta["model_type"],
            {"StackingHybridEnsemble", "SoftVotingHybridEnsemble", "RandomForestClassifier"},
        )
        self.assertEqual(meta["features"], EXTENDED_FEATURE_COLUMNS)
        self.assertEqual(len(meta["classes"]), 3)
        self.assertGreater(meta["training_accuracy"], 0.85)
        if meta["model_type"] != "RandomForestClassifier":
            self.assertIn("ensemble_members", meta)
            self.assertGreaterEqual(len(meta["ensemble_members"]), 2)
        if "source_breakdown" in meta:
            self.assertGreater(meta["source_breakdown"].get("real_webcam", 0), 0)
            self.assertGreater(meta["source_breakdown"].get("multiposture", 0), 0)

    def test_multiposture_ingested_dataset_valid(self):
        """Verify MultiPosture converted dataset exists and matches 18-feature schema cleanly."""
        import pandas as pd

        mp_path = "dataset/raw/multiposture_v2.csv"
        self.assertTrue(os.path.exists(mp_path), f"Missing {mp_path}")
        df = pd.read_csv(mp_path)
        self.assertGreater(len(df), 2000)
        for col in EXTENDED_FEATURE_COLUMNS + ["label", "participant_id"]:
            self.assertIn(col, df.columns)
            self.assertFalse(df[col].isna().any(), f"NaN detected in {col}")
        self.assertEqual(set(df["label"].unique()), {"GOOD", "WARNING", "POOR"})

    def test_public_soulsync_and_office_posture_datasets_valid(self):
        """Verify ingested SoulSync and Office Posture public datasets match 18-feature schema cleanly."""
        import pandas as pd

        for path, min_rows in [
            ("dataset/raw/soulsync_v2.csv", 4000),
            ("dataset/raw/office_posture_v2.csv", 500),
        ]:
            self.assertTrue(os.path.exists(path), f"Missing {path}")
            df = pd.read_csv(path)
            self.assertGreater(len(df), min_rows)
            for col in EXTENDED_FEATURE_COLUMNS + ["label", "participant_id"]:
                self.assertIn(col, df.columns)
                self.assertFalse(df[col].isna().any(), f"NaN detected in {col} ({path})")
            self.assertEqual(set(df["label"].unique()), {"GOOD", "WARNING", "POOR"})

    def test_front_facing_text_neck_and_desk_occlusion(self):
        """Verify 3D forward-head detection works even when hips/arms are cropped below desk."""
        upright_desk = PostureFeatures(
            neck_inclination_deg=5.0,
            shoulder_tilt_deg=1.5,
            torso_inclination_deg=0.0,
            torso_lateral_lean=0.0,
            left_elbow_angle_deg=90.0,
            right_elbow_angle_deg=90.0,
            shoulder_width_norm=0.34,
            head_shoulder_ratio=0.44,
            body_asymmetry_score=0.03,
            is_valid=True,
            missing_landmarks=[],
            neck_forward_pitch_deg=6.0,
            head_depth_ratio=0.05,
            head_scale_ratio=0.24,
            nose_shoulder_vertical_ratio=0.49,
            hips_visible=0.0,
            arms_visible=0.0,
        )
        pred_upright, _, _ = self.inference.predict(upright_desk)
        self.assertEqual(pred_upright, "GOOD")

        severe_text_neck_desk = PostureFeatures(
            neck_inclination_deg=6.5,
            shoulder_tilt_deg=2.0,
            torso_inclination_deg=0.0,
            torso_lateral_lean=0.0,
            left_elbow_angle_deg=90.0,
            right_elbow_angle_deg=90.0,
            shoulder_width_norm=0.33,
            head_shoulder_ratio=0.25,
            body_asymmetry_score=0.05,
            is_valid=True,
            missing_landmarks=[],
            neck_forward_pitch_deg=33.0,
            head_depth_ratio=0.22,
            head_scale_ratio=0.34,
            nose_shoulder_vertical_ratio=0.29,
            hips_visible=0.0,
            arms_visible=0.0,
        )
        pred_text_neck, _, _ = self.inference.predict(severe_text_neck_desk)
        self.assertEqual(pred_text_neck, "POOR")


if __name__ == "__main__":
    unittest.main()
