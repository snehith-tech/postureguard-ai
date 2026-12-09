"""Unit tests for PostureGuard MediaPipe Pose Detector Module
Verifies initialization, landmark extraction, skeleton drawing, and error resilience.
"""

import os
import sys
import unittest
# Ensure computer_vision is on the Python path
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../computer_vision")))

from camera import np
from pose_detector import PoseDetector, LandmarkPoint, KEY_SKELETON_CONNECTIONS, LANDMARK_NAMES


class TestPoseDetector(unittest.TestCase):
    def setUp(self):
        self.detector = PoseDetector(mock_mode=True)
        self.test_frame = np.zeros((480, 640, 3), dtype=np.uint8)

    def tearDown(self):
        self.detector.close()

    def test_detector_initialization(self):
        """Test default parameters for PoseDetector."""
        self.assertEqual(self.detector.model_complexity, 1)
        self.assertTrue(self.detector.smooth_landmarks)
        self.assertEqual(self.detector.min_detection_confidence, 0.5)

    def test_landmark_extraction(self):
        """Test that all required ergonomic landmarks are extracted with normalized coordinates."""
        annotated_frame, has_pose, landmarks = self.detector.process_frame(self.test_frame, draw=True)

        self.assertTrue(has_pose)
        self.assertIsInstance(landmarks, dict)

        required_landmarks = [
            "nose",
            "left_shoulder",
            "right_shoulder",
            "left_elbow",
            "right_elbow",
            "left_wrist",
            "right_wrist",
            "left_hip",
            "right_hip",
            "left_knee",
            "right_knee",
            "left_ankle",
            "right_ankle",
        ]

        for name in required_landmarks:
            self.assertIn(name, landmarks, f"Missing required ergonomic landmark: {name}")
            pt = landmarks[name]
            self.assertIsInstance(pt, LandmarkPoint)
            self.assertGreaterEqual(pt.x, 0.0)
            self.assertLessEqual(pt.x, 1.0)
            self.assertGreaterEqual(pt.y, 0.0)
            self.assertLessEqual(pt.y, 1.0)
            self.assertGreaterEqual(pt.visibility, 0.0)
            self.assertLessEqual(pt.visibility, 1.0)

    def test_skeleton_drawing(self):
        """Test that skeleton rendering preserves input dimensions and alters pixel values."""
        clean_frame = np.zeros((480, 640, 3), dtype=np.uint8)
        annotated_frame, has_pose, _ = self.detector.process_frame(clean_frame, draw=True)

        self.assertEqual(annotated_frame.shape, clean_frame.shape)
        # Annotated frame should contain drawn lines/circles (non-zero pixels)
        self.assertGreater(np.count_nonzero(annotated_frame), 0)

    def test_context_manager(self):
        """Test that PoseDetector works cleanly in a 'with' block."""
        with PoseDetector(mock_mode=True) as detector:
            _, has_pose, landmarks = detector.process_frame(self.test_frame, draw=False)
            self.assertTrue(has_pose)
            self.assertGreater(len(landmarks), 0)

    def test_key_skeleton_connections_defined(self):
        """Verify that skeleton connection graph contains valid landmark names."""
        for start_name, end_name in KEY_SKELETON_CONNECTIONS:
            self.assertIn(start_name, LANDMARK_NAMES.values())
            self.assertIn(end_name, LANDMARK_NAMES.values())


if __name__ == "__main__":
    unittest.main()
