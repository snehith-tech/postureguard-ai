"""Unit tests for PostureGuard Angles & Feature Extraction Modules
Verifies geometric angle calculations, vertical/horizontal tilt,
and comprehensive ergonomic feature vector extraction.
"""

import math
import os
import sys
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../computer_vision")))

from angles import (
    calculate_angle_2d,
    calculate_distance_2d,
    calculate_horizontal_angle,
    calculate_vertical_angle,
)
from features import CalibrationBaseline, FeatureExtractor, PostureFeatures
from landmarks import Landmark, PoseFrameLandmarks


class TestGeometryAngles(unittest.TestCase):
    def test_right_angle(self):
        """Test calculation of 90 degree perpendicular angle."""
        a = (0.0, 1.0)
        b = (0.0, 0.0)
        c = (1.0, 0.0)
        angle = calculate_angle_2d(a, b, c)
        self.assertAlmostEqual(angle, 90.0, places=3)

    def test_straight_line_angle(self):
        """Test calculation of 180 degree straight angle."""
        a = (-1.0, 0.0)
        b = (0.0, 0.0)
        c = (1.0, 0.0)
        angle = calculate_angle_2d(a, b, c)
        self.assertAlmostEqual(angle, 180.0, places=3)

    def test_zero_vector_safety(self):
        """Test that zero-length vector doesn't cause ZeroDivisionError."""
        a = (0.0, 0.0)
        b = (0.0, 0.0)
        c = (1.0, 1.0)
        angle = calculate_angle_2d(a, b, c)
        self.assertEqual(angle, 0.0)

    def test_vertical_angle(self):
        """Test vertical inclination angle."""
        # Top directly above bottom: 0 degrees
        top = (0.5, 0.2)
        bottom = (0.5, 0.6)
        angle = calculate_vertical_angle(top, bottom)
        self.assertAlmostEqual(angle, 0.0, places=2)

        # 45 degree tilt (dx == dy)
        top_tilted = (0.9, 0.2)
        bottom_tilted = (0.5, 0.6)
        angle_45 = calculate_vertical_angle(top_tilted, bottom_tilted)
        self.assertAlmostEqual(angle_45, 45.0, places=2)

    def test_horizontal_angle(self):
        """Test horizontal tilt angle."""
        left = (0.3, 0.4)
        right = (0.7, 0.4)
        self.assertAlmostEqual(calculate_horizontal_angle(left, right), 0.0, places=2)

        # Tilted shoulders
        left_tilted = (0.3, 0.3)
        right_tilted = (0.7, 0.7)
        self.assertAlmostEqual(calculate_horizontal_angle(left_tilted, right_tilted), 45.0, places=2)


class TestFeatureExtraction(unittest.TestCase):
    def setUp(self):
        self.extractor = FeatureExtractor(min_visibility=0.5)

    def test_upright_posture_features(self):
        """Test feature extraction on ideal upright sitting pose."""
        frame_lms = PoseFrameLandmarks()
        frame_lms.add_landmark(Landmark("nose", 0.50, 0.20, 0.98))
        frame_lms.add_landmark(Landmark("left_ear", 0.45, 0.20, 0.95))
        frame_lms.add_landmark(Landmark("right_ear", 0.55, 0.20, 0.95))
        frame_lms.add_landmark(Landmark("left_shoulder", 0.40, 0.35, 0.96))
        frame_lms.add_landmark(Landmark("right_shoulder", 0.60, 0.35, 0.96))
        frame_lms.add_landmark(Landmark("left_hip", 0.42, 0.75, 0.94))
        frame_lms.add_landmark(Landmark("right_hip", 0.58, 0.75, 0.94))
        frame_lms.add_landmark(Landmark("left_elbow", 0.35, 0.50, 0.92))
        frame_lms.add_landmark(Landmark("left_wrist", 0.40, 0.65, 0.90))
        frame_lms.add_landmark(Landmark("right_elbow", 0.65, 0.50, 0.92))
        frame_lms.add_landmark(Landmark("right_wrist", 0.60, 0.65, 0.90))

        features = self.extractor.extract(frame_lms)

        self.assertTrue(features.is_valid)
        self.assertEqual(len(features.missing_landmarks), 0)
        # Shoulders are level
        self.assertAlmostEqual(features.shoulder_tilt_deg, 0.0, places=1)
        # Head is centered above shoulders
        self.assertAlmostEqual(features.neck_inclination_deg, 0.0, places=1)
        # Torso is upright
        self.assertAlmostEqual(features.torso_inclination_deg, 0.0, places=1)

        # ML vector structure verification
        vector = features.to_ml_vector()
        self.assertEqual(len(vector), len(PostureFeatures.feature_names()))
        ext_vector = features.to_extended_ml_vector()
        self.assertEqual(len(ext_vector), len(PostureFeatures.extended_feature_names()))

    def test_3d_forward_head_and_desk_occlusion(self):
        """Test 3D sagittal neck pitch, desk occlusion flags, and baseline calibration deltas."""
        frame_lms = PoseFrameLandmarks(frame_width=1280, frame_height=720)
        frame_lms.add_landmark(Landmark("nose", 0.50, 0.25, 0.98))
        frame_lms.add_landmark(Landmark("left_ear", 0.46, 0.24, 0.95))
        frame_lms.add_landmark(Landmark("right_ear", 0.54, 0.24, 0.95))
        frame_lms.add_landmark(Landmark("left_shoulder", 0.40, 0.40, 0.96))
        frame_lms.add_landmark(Landmark("right_shoulder", 0.60, 0.40, 0.96))
        # World landmarks: head pushed forward toward camera (-z) by 12 cm over 16 cm vertical gap
        frame_lms.add_world_landmark(Landmark("left_ear", -0.07, -0.56, visibility=0.95, z=-0.10))
        frame_lms.add_world_landmark(Landmark("right_ear", 0.07, -0.56, visibility=0.95, z=-0.10))
        frame_lms.add_world_landmark(Landmark("left_shoulder", -0.19, -0.40, visibility=0.96, z=0.02))
        frame_lms.add_world_landmark(Landmark("right_shoulder", 0.19, -0.40, visibility=0.96, z=0.02))

        baseline = CalibrationBaseline(
            neck_forward_pitch_deg=5.0,
            head_shoulder_ratio=0.45,
            shoulder_tilt_deg=0.0,
        )
        ext = FeatureExtractor(min_visibility=0.5, baseline=baseline)
        feats = ext.extract(frame_lms)

        self.assertTrue(feats.is_valid)
        self.assertEqual(feats.hips_visible, 0.0)
        self.assertEqual(feats.arms_visible, 0.0)
        self.assertGreater(feats.neck_forward_pitch_deg, 30.0)
        self.assertGreater(feats.delta_neck_pitch_deg, 25.0)

    def test_missing_core_landmarks_safety(self):
        """Test that missing shoulders returns is_valid=False without crashing."""
        frame_lms = PoseFrameLandmarks()
        # Only nose is present, shoulders missing
        frame_lms.add_landmark(Landmark("nose", 0.5, 0.2, 0.9))

        features = self.extractor.extract(frame_lms)
        self.assertFalse(features.is_valid)
        self.assertIn("left_shoulder", features.missing_landmarks)
        self.assertIn("right_shoulder", features.missing_landmarks)
        self.assertEqual(features.neck_inclination_deg, 0.0)


if __name__ == "__main__":
    unittest.main()
