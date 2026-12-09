"""Unit tests for PostureGuard Posture Rule Engine
Verifies rule-based classification into GOOD, WARNING, and POOR states,
anomaly category assignment, and explainability strings.
"""

import os
import sys
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../computer_vision")))

from features import PostureFeatures
from posture_rules import (
    PostureCategory,
    PostureRuleEngine,
    PostureState,
    RuleConfig,
)


class TestPostureRuleEngine(unittest.TestCase):
    def setUp(self):
        self.config = RuleConfig()
        self.engine = PostureRuleEngine(self.config)

    def _make_features(
        self,
        neck=8.0,
        shoulder_tilt=2.0,
        torso=5.0,
        lateral_lean=0.01,
        left_elbow=95.0,
        right_elbow=95.0,
        head_ratio=0.60,
        is_valid=True,
        missing=None,
    ) -> PostureFeatures:
        return PostureFeatures(
            neck_inclination_deg=neck,
            shoulder_tilt_deg=shoulder_tilt,
            torso_inclination_deg=torso,
            torso_lateral_lean=lateral_lean,
            left_elbow_angle_deg=left_elbow,
            right_elbow_angle_deg=right_elbow,
            shoulder_width_norm=0.25,
            head_shoulder_ratio=head_ratio,
            body_asymmetry_score=0.05,
            is_valid=is_valid,
            missing_landmarks=missing or [],
        )

    def test_good_posture_classification(self):
        """Test ideal upright posture evaluates to GOOD."""
        features = self._make_features()
        result = self.engine.evaluate(features)

        self.assertEqual(result.overall_state, PostureState.GOOD)
        self.assertEqual(result.primary_category, PostureCategory.GOOD_POSTURE)
        self.assertEqual(result.neck_status, PostureState.GOOD)
        self.assertEqual(result.shoulder_status, PostureState.GOOD)
        self.assertEqual(result.torso_status, PostureState.GOOD)
        self.assertEqual(result.arm_status, PostureState.GOOD)
        self.assertTrue(any("neutral" in exp for exp in result.explanations))

    def test_forward_head_poor_classification(self):
        """Test severe forward head posture (> 25 deg) triggers POOR and FORWARD_HEAD."""
        features = self._make_features(neck=28.5)
        result = self.engine.evaluate(features)

        self.assertEqual(result.overall_state, PostureState.POOR)
        self.assertEqual(result.primary_category, PostureCategory.FORWARD_HEAD)
        self.assertEqual(result.neck_status, PostureState.POOR)
        self.assertTrue(any("neck inclination" in exp.lower() for exp in result.explanations))

    def test_shoulder_tilt_warning_classification(self):
        """Test moderate shoulder tilt triggers WARNING."""
        features = self._make_features(shoulder_tilt=7.5)
        result = self.engine.evaluate(features)

        self.assertEqual(result.overall_state, PostureState.WARNING)
        self.assertEqual(result.shoulder_status, PostureState.WARNING)
        self.assertEqual(result.primary_category, PostureCategory.ROUNDED_SHOULDERS)

    def test_slouching_classification(self):
        """Test excessive torso inclination and compression triggers SLOUCHING."""
        features = self._make_features(torso=24.0, head_ratio=0.30)
        result = self.engine.evaluate(features)

        self.assertEqual(result.overall_state, PostureState.POOR)
        self.assertEqual(result.torso_status, PostureState.POOR)
        self.assertEqual(result.primary_category, PostureCategory.SLOUCHING)

    def test_arm_position_risk(self):
        """Test extreme acute elbow angle triggers ARM_POSITION_RISK."""
        features = self._make_features(left_elbow=45.0, right_elbow=48.0)
        result = self.engine.evaluate(features)

        self.assertEqual(result.overall_state, PostureState.WARNING)
        self.assertEqual(result.arm_status, PostureState.WARNING)
        self.assertEqual(result.primary_category, PostureCategory.ARM_POSITION_RISK)

    def test_missing_landmarks_safety(self):
        """Test missing landmarks yields UNKNOWN state safely."""
        features = self._make_features(is_valid=False, missing=["left_shoulder"])
        result = self.engine.evaluate(features)

        self.assertEqual(result.overall_state, PostureState.UNKNOWN)
        self.assertEqual(result.primary_category, PostureCategory.UNKNOWN)
        self.assertTrue(any("missing" in exp for exp in result.explanations))

    def test_config_from_json(self):
        """Test loading configuration from JSON file."""
        cfg_path = os.path.join(os.path.dirname(__file__), "../../computer_vision/posture_config.json")
        loaded_cfg = RuleConfig.from_json(cfg_path)
        self.assertEqual(loaded_cfg.neck_poor_deg, 25.0)
        self.assertEqual(loaded_cfg.shoulder_tilt_poor_deg, 10.0)

    def test_calibrated_3d_pitch_evaluation(self):
        """Test calibrated sessions avoid false alerts from camera angle while catching real forward drops."""
        calibrated_good = PostureFeatures(
            neck_inclination_deg=3.0,
            shoulder_tilt_deg=2.5,
            torso_inclination_deg=0.0,
            torso_lateral_lean=0.0,
            left_elbow_angle_deg=90.0,
            right_elbow_angle_deg=90.0,
            shoulder_width_norm=0.58,
            head_shoulder_ratio=0.63,
            body_asymmetry_score=0.03,
            is_valid=True,
            missing_landmarks=[],
            neck_forward_pitch_deg=15.5,
            delta_neck_pitch_deg=0.2,
            delta_head_shoulder_ratio=0.01,
            has_calibration=True,
        )
        res_good = self.engine.evaluate(calibrated_good)
        self.assertEqual(res_good.overall_state, PostureState.GOOD)

        calibrated_poor = PostureFeatures(
            neck_inclination_deg=6.0,
            shoulder_tilt_deg=2.5,
            torso_inclination_deg=0.0,
            torso_lateral_lean=0.0,
            left_elbow_angle_deg=90.0,
            right_elbow_angle_deg=90.0,
            shoulder_width_norm=0.58,
            head_shoulder_ratio=0.38,
            body_asymmetry_score=0.03,
            is_valid=True,
            missing_landmarks=[],
            neck_forward_pitch_deg=36.0,
            delta_neck_pitch_deg=20.5,
            delta_head_shoulder_ratio=-0.24,
            has_calibration=True,
        )
        res_poor = self.engine.evaluate(calibrated_poor)
        self.assertEqual(res_poor.overall_state, PostureState.POOR)


if __name__ == "__main__":
    unittest.main()
