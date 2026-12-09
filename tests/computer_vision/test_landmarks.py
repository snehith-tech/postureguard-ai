"""Unit tests for PostureGuard Landmark Data Model
Verifies Landmark dataclass, reliability checks, pixel conversions,
and PoseFrameLandmarks collection methods.
"""

import os
import sys
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../computer_vision")))

from landmarks import Landmark, PoseFrameLandmarks


class TestLandmarkModel(unittest.TestCase):
    def test_landmark_creation_and_attributes(self):
        """Test Landmark creation and attribute values."""
        lm = Landmark(name="left_shoulder", x=0.42, y=0.31, visibility=0.97, z=-0.05)
        self.assertEqual(lm.name, "left_shoulder")
        self.assertEqual(lm.x, 0.42)
        self.assertEqual(lm.y, 0.31)
        self.assertEqual(lm.visibility, 0.97)
        self.assertEqual(lm.z, -0.05)

    def test_reliability_thresholding(self):
        """Test is_reliable method for high, low, and borderline visibility."""
        reliable_lm = Landmark(name="nose", x=0.5, y=0.2, visibility=0.85)
        unreliable_lm = Landmark(name="left_ankle", x=0.4, y=0.9, visibility=0.32)

        self.assertTrue(reliable_lm.is_reliable(min_visibility=0.5))
        self.assertFalse(unreliable_lm.is_reliable(min_visibility=0.5))
        # Custom threshold
        self.assertTrue(unreliable_lm.is_reliable(min_visibility=0.3))
        self.assertFalse(reliable_lm.is_reliable(min_visibility=0.9))

    def test_nan_coordinates_rejected(self):
        """Test that NaN coordinates are rejected as unreliable."""
        nan_lm = Landmark(name="left_wrist", x=float("nan"), y=0.5, visibility=0.9)
        self.assertFalse(nan_lm.is_reliable())

    def test_pixel_coordinate_conversion(self):
        """Test normalized to pixel coordinate mapping and boundary clamping."""
        lm = Landmark(name="nose", x=0.5, y=0.25, visibility=0.95)
        px, py = lm.to_pixel(640, 480)
        self.assertEqual(px, 320)
        self.assertEqual(py, 120)

        # Clamping out-of-bounds normalized coordinates
        lm_out = Landmark(name="foot", x=1.5, y=-0.2, visibility=0.9)
        px_out, py_out = lm_out.to_pixel(640, 480)
        self.assertEqual(px_out, 639)
        self.assertEqual(py_out, 0)

    def test_pose_frame_landmarks_collection(self):
        """Test adding, retrieving, and reliable checking on PoseFrameLandmarks."""
        frame_lms = PoseFrameLandmarks(frame_width=640, frame_height=480)
        frame_lms.add_landmark(Landmark(name="left_shoulder", x=0.4, y=0.3, visibility=0.95))
        frame_lms.add_landmark(Landmark(name="right_shoulder", x=0.6, y=0.3, visibility=0.92))
        frame_lms.add_landmark(Landmark(name="left_elbow", x=0.35, y=0.5, visibility=0.20)) # Low visibility

        self.assertEqual(frame_lms.count, 3)

        # Reliable retrieval
        self.assertIsNotNone(frame_lms.get_reliable("left_shoulder", min_visibility=0.5))
        self.assertIsNone(frame_lms.get_reliable("left_elbow", min_visibility=0.5))
        self.assertIsNone(frame_lms.get_reliable("non_existent_landmark"))

        # Multiple landmark reliability check
        self.assertTrue(frame_lms.are_reliable("left_shoulder", "right_shoulder"))
        self.assertFalse(frame_lms.are_reliable("left_shoulder", "left_elbow"))

    def test_midpoint_calculation(self):
        """Test shoulder/hip midpoint calculation."""
        frame_lms = PoseFrameLandmarks()
        frame_lms.add_landmark(Landmark(name="left_shoulder", x=0.40, y=0.30, visibility=0.9))
        frame_lms.add_landmark(Landmark(name="right_shoulder", x=0.60, y=0.30, visibility=0.9))

        mid = frame_lms.get_midpoint("left_shoulder", "right_shoulder")
        self.assertIsNotNone(mid)
        self.assertAlmostEqual(mid[0], 0.50)
        self.assertAlmostEqual(mid[1], 0.30)

        # Midpoint with missing landmark returns None
        self.assertIsNone(frame_lms.get_midpoint("left_shoulder", "missing_joint"))

    def test_serialization_dict_and_json(self):
        """Test serialization matching Section 9 format."""
        frame_lms = PoseFrameLandmarks()
        frame_lms.add_landmark(Landmark(name="left_shoulder", x=0.42, y=0.31, visibility=0.97, z=-0.05))

        d = frame_lms.to_dict()
        self.assertIn("left_shoulder", d)
        self.assertEqual(d["left_shoulder"]["x"], 0.42)
        self.assertEqual(d["left_shoulder"]["y"], 0.31)
        self.assertEqual(d["left_shoulder"]["visibility"], 0.97)

        # Roundtrip from_dict
        restored = PoseFrameLandmarks.from_dict(d)
        self.assertEqual(restored.count, 1)
        restored_lm = restored.get_reliable("left_shoulder")
        self.assertIsNotNone(restored_lm)
        self.assertEqual(restored_lm.x, 0.42)


if __name__ == "__main__":
    unittest.main()
