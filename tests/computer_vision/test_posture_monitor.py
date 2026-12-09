"""Unit tests for PostureGuard Real-Time Posture Monitor
Verifies TemporalSmoother sliding window, MLPostureInference,
and end-to-end RealtimePostureMonitor execution.
"""

import os
import sys
import unittest
# Ensure computer_vision and ml/preprocessing are in sys.path
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../computer_vision")))
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../ml/preprocessing")))

from camera import np
from features import PostureFeatures
from posture_monitor import (
    MLPostureInference,
    PostureMonitorResult,
    RealtimePostureMonitor,
    TemporalSmoother,
)


class TestTemporalSmoother(unittest.TestCase):
    def setUp(self):
        self.smoother = TemporalSmoother(window_size=5, uncertainty_threshold=0.50)

    def test_window_averaging(self):
        """Test probability smoothing across multiple frames."""
        # 4 frames of GOOD, 1 outlier frame of POOR
        for _ in range(4):
            self.smoother.add_prediction("GOOD", {"GOOD": 0.90, "WARNING": 0.08, "POOR": 0.02})
        # Outlier noise frame
        self.smoother.add_prediction("POOR", {"GOOD": 0.10, "WARNING": 0.20, "POOR": 0.70})

        smoothed_class, conf, avg_probs, is_uncertain = self.smoother.get_smoothed_result()

        # Outlier should be smoothed out by moving average
        self.assertEqual(smoothed_class, "GOOD")
        self.assertGreater(conf, 0.70)
        self.assertFalse(is_uncertain)
        self.assertAlmostEqual(sum(avg_probs.values()), 1.0, places=3)

    def test_uncertainty_detection(self):
        """Test that low confidence triggers is_uncertain flag."""
        smoother = TemporalSmoother(window_size=3, uncertainty_threshold=0.60)
        # Evenly split predictions
        smoother.add_prediction("GOOD", {"GOOD": 0.35, "WARNING": 0.35, "POOR": 0.30})
        smoothed_class, conf, _, is_uncertain = smoother.get_smoothed_result()

        self.assertTrue(is_uncertain)
        self.assertLess(conf, 0.60)

    def test_reset(self):
        """Test clearing smoother buffers."""
        self.smoother.add_prediction("GOOD", {"GOOD": 0.9, "WARNING": 0.05, "POOR": 0.05})
        self.smoother.reset()
        cls, conf, _, is_uncertain = self.smoother.get_smoothed_result()
        self.assertEqual(cls, "UNKNOWN")
        self.assertTrue(is_uncertain)


class TestPostureMonitor(unittest.TestCase):
    def setUp(self):
        self.monitor = RealtimePostureMonitor(window_size=5, mock_mode=True)
        self.test_frame = np.zeros((480, 640, 3), dtype=np.uint8)

    def tearDown(self):
        self.monitor.close()

    def test_process_frame_output_structure(self):
        """Test that process_frame returns valid PostureMonitorResult with all fields."""
        res = self.monitor.process_frame(self.test_frame, draw=True)

        self.assertIsInstance(res, PostureMonitorResult)
        self.assertIn(res.raw_class, ["GOOD", "WARNING", "POOR", "UNKNOWN"])
        self.assertIn(res.smoothed_class, ["GOOD", "WARNING", "POOR", "UNKNOWN"])
        self.assertGreaterEqual(res.confidence, 0.0)
        self.assertLessEqual(res.confidence, 1.0)
        self.assertIsInstance(res.probabilities, dict)
        self.assertIsInstance(res.explanations, list)
        self.assertIsInstance(res.joint_statuses, dict)
        self.assertIn("neck", res.joint_statuses)
        self.assertIn("shoulder", res.joint_statuses)
        self.assertIn("torso", res.joint_statuses)
        self.assertIsNotNone(res.annotated_frame)

    def test_serialization(self):
        """Test to_dict produces valid dictionary matching API contract."""
        res = self.monitor.process_frame(self.test_frame, draw=False)
        d = res.to_dict()

        self.assertIn("smoothed_class", d)
        self.assertIn("confidence", d)
        self.assertIn("probabilities", d)
        self.assertIn("primary_category", d)
        self.assertIn("explanations", d)
        self.assertIn("joint_statuses", d)
        self.assertIn("features", d)


if __name__ == "__main__":
    unittest.main()
