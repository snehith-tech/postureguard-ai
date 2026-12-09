"""Unit tests for PostureGuard Dataset Collection Tool
Verifies sample recording, CSV structure, label switching, and duplicate suppression.
"""

import csv
import os
import sys
import tempfile
import time
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../computer_vision")))
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "../../ml/data_collection")))

from collect_data import CSV_COLUMNS, DatasetCollector
from features import PostureFeatures
from landmarks import Landmark, PoseFrameLandmarks


class TestDataCollector(unittest.TestCase):
    def setUp(self):
        self.temp_dir = tempfile.mkdtemp()
        self.csv_path = os.path.join(self.temp_dir, "test_dataset.csv")
        self.collector = DatasetCollector(
            output_csv=self.csv_path,
            participant_id="test_user",
            min_interval_sec=0.05,
        )

    def _make_dummy_features(self, is_valid: bool = True) -> PostureFeatures:
        return PostureFeatures(
            neck_inclination_deg=12.5,
            shoulder_tilt_deg=2.1,
            torso_inclination_deg=5.0,
            torso_lateral_lean=0.012,
            left_elbow_angle_deg=92.0,
            right_elbow_angle_deg=94.0,
            shoulder_width_norm=0.28,
            head_shoulder_ratio=0.55,
            body_asymmetry_score=0.08,
            is_valid=is_valid,
            missing_landmarks=[] if is_valid else ["nose"],
        )

    def _make_dummy_landmarks(self) -> PoseFrameLandmarks:
        lms = PoseFrameLandmarks()
        lms.add_landmark(Landmark("nose", 0.5, 0.2, 0.95))
        lms.add_landmark(Landmark("left_shoulder", 0.4, 0.35, 0.96))
        lms.add_landmark(Landmark("right_shoulder", 0.6, 0.35, 0.96))
        return lms

    def test_csv_header_initialization(self):
        """Test that CSV is created with exact column names."""
        self.assertTrue(os.path.exists(self.csv_path))
        with open(self.csv_path, "r", encoding="utf-8") as f:
            reader = csv.reader(f)
            header = next(reader)
            self.assertEqual(header, CSV_COLUMNS)

    def test_record_sample_success(self):
        """Test recording a valid sample."""
        features = self._make_dummy_features(is_valid=True)
        frame_lms = self._make_dummy_landmarks()

        success = self.collector.record_sample(features, frame_lms)
        self.assertTrue(success)
        self.assertEqual(self.collector.class_counts["GOOD"], 1)

        # Verify CSV row content
        with open(self.csv_path, "r", encoding="utf-8") as f:
            rows = list(csv.DictReader(f))
            self.assertEqual(len(rows), 1)
            row = rows[0]
            self.assertEqual(row["participant_id"], "test_user")
            self.assertEqual(float(row["neck_inclination_deg"]), 12.5)
            self.assertEqual(row["label"], "GOOD")

    def test_reject_invalid_features(self):
        """Test that invalid features are not written to CSV."""
        invalid_features = self._make_dummy_features(is_valid=False)
        frame_lms = self._make_dummy_landmarks()

        success = self.collector.record_sample(invalid_features, frame_lms)
        self.assertFalse(success)
        self.assertEqual(self.collector.class_counts["GOOD"], 0)

    def test_duplicate_throttle_prevention(self):
        """Test that rapid consecutive recordings within min_interval are throttled."""
        features = self._make_dummy_features()
        frame_lms = self._make_dummy_landmarks()

        # First record succeeds
        res1 = self.collector.record_sample(features, frame_lms)
        self.assertTrue(res1)

        # Immediate second record fails due to throttle
        res2 = self.collector.record_sample(features, frame_lms)
        self.assertFalse(res2)

        # After delay, recording succeeds again
        time.sleep(0.06)
        res3 = self.collector.record_sample(features, frame_lms)
        self.assertTrue(res3)
        self.assertEqual(self.collector.class_counts["GOOD"], 2)

    def test_label_switching(self):
        """Test transitioning between classes updates counters accurately."""
        features = self._make_dummy_features()
        frame_lms = self._make_dummy_landmarks()

        self.collector.set_label("WARNING")
        time.sleep(0.06)
        self.collector.record_sample(features, frame_lms)

        self.collector.set_label("POOR")
        time.sleep(0.06)
        self.collector.record_sample(features, frame_lms)

        self.assertEqual(self.collector.class_counts["WARNING"], 1)
        self.assertEqual(self.collector.class_counts["POOR"], 1)


if __name__ == "__main__":
    unittest.main()
