"""PostureGuard - Dataset Collection Tool
Captures real-time camera frames, extracts biometric features via MediaPipe,
and allows interactive keyboard labeling (G=Good, W=Warning, B=Poor) into a structured CSV dataset.
"""

import argparse
import csv
from datetime import datetime, timezone
import os
import sys
import time
from typing import Optional
import uuid

_cv_dir = os.path.abspath(os.path.join(os.path.dirname(__file__), "../../computer_vision"))
if _cv_dir not in sys.path:
    sys.path.insert(0, _cv_dir)

from features import FeatureExtractor, PostureFeatures
from landmarks import PoseFrameLandmarks


CSV_COLUMNS = [
    "timestamp",
    "session_id",
    "participant_id",
    "neck_inclination_deg",
    "shoulder_tilt_deg",
    "torso_inclination_deg",
    "torso_lateral_lean",
    "left_elbow_angle_deg",
    "right_elbow_angle_deg",
    "shoulder_width_norm",
    "head_shoulder_ratio",
    "body_asymmetry_score",
    "mean_visibility",
    "duration_in_posture_sec",
    "label",
]


class DatasetCollector:
    """Manages real-time data collection, labeling, duplicate prevention, and CSV logging."""

    def __init__(
        self,
        output_csv: str = "dataset/raw/posture_data.csv",
        participant_id: str = "user_01",
        min_interval_sec: float = 0.15,
    ):
        self.output_csv = output_csv
        self.participant_id = participant_id
        self.min_interval_sec = min_interval_sec
        self.session_id = str(uuid.uuid4())[:8]

        self.class_counts = {"GOOD": 0, "WARNING": 0, "POOR": 0}
        self.active_label = "GOOD"
        self.is_continuous_recording = False
        self.last_record_time = 0.0
        self.posture_start_time = time.time()
        self.last_recorded_features: Optional[PostureFeatures] = None

        self._initialize_csv()

    def _initialize_csv(self) -> None:
        """Initializes destination directory and writes CSV header if file doesn't exist or is empty."""
        os.makedirs(os.path.dirname(self.output_csv), exist_ok=True)
        needs_header = (not os.path.exists(self.output_csv)) or (os.path.getsize(self.output_csv) == 0)
        if needs_header:
            with open(self.output_csv, "w", newline="", encoding="utf-8") as f:
                writer = csv.writer(f)
                writer.writerow(CSV_COLUMNS)
        else:
            # Count existing samples
            try:
                with open(self.output_csv, "r", encoding="utf-8") as f:
                    reader = csv.DictReader(f)
                    for row in reader:
                        lbl = row.get("label")
                        if lbl in self.class_counts:
                            self.class_counts[lbl] += 1
            except Exception:
                pass

    def record_sample(self, features: PostureFeatures, frame_lms: PoseFrameLandmarks) -> bool:
        """Validates and appends a labeled posture sample to the dataset."""
        if not features.is_valid:
            return False

        current_time = time.time()
        # Enforce temporal throttle to prevent duplicate near-identical frames
        if (current_time - self.last_record_time) < self.min_interval_sec:
            return False

        # Calculate mean landmark visibility
        vis_values = [lm.visibility for lm in frame_lms.landmarks.values()]
        mean_vis = sum(vis_values) / max(1, len(vis_values))

        duration = current_time - self.posture_start_time
        timestamp_str = datetime.now(timezone.utc).isoformat()

        row = [
            timestamp_str,
            self.session_id,
            self.participant_id,
            round(features.neck_inclination_deg, 2),
            round(features.shoulder_tilt_deg, 2),
            round(features.torso_inclination_deg, 2),
            round(features.torso_lateral_lean, 4),
            round(features.left_elbow_angle_deg, 2),
            round(features.right_elbow_angle_deg, 2),
            round(features.shoulder_width_norm, 4),
            round(features.head_shoulder_ratio, 4),
            round(features.body_asymmetry_score, 4),
            round(mean_vis, 4),
            round(duration, 2),
            self.active_label,
        ]

        with open(self.output_csv, "a", newline="", encoding="utf-8") as f:
            writer = csv.writer(f)
            writer.writerow(row)

        self.class_counts[self.active_label] += 1
        self.last_record_time = current_time
        self.last_recorded_features = features
        return True

    def set_label(self, label: str) -> None:
        """Updates current target label and resets posture duration timer."""
        if label != self.active_label:
            self.active_label = label
            self.posture_start_time = time.time()


def draw_collection_hud(
    frame,
    collector: DatasetCollector,
    fps: float,
    has_pose: bool,
) -> None:
    """Draws data collection HUD showing selected label, sample counts, and key controls."""
    import cv2
    h, w = frame.shape[:2]

    # Top overlay banner
    overlay = frame.copy()
    cv2.rectangle(overlay, (0, 0), (w, 64), (15, 23, 42), -1)
    cv2.addWeighted(overlay, 0.85, frame, 0.15, 0, frame)

    # Title & Participant ID
    cv2.putText(
        frame,
        f"Data Collector [{collector.participant_id}]",
        (15, 28),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.65,
        (255, 255, 255),
        2,
        cv2.LINE_AA,
    )

    # Active Label Badge with distinct color
    label_colors = {
        "GOOD": (16, 185, 129),     # Emerald
        "WARNING": (251, 191, 36),  # Amber
        "POOR": (239, 68, 68),      # Coral Red
    }
    lbl_color = label_colors.get(collector.active_label, (255, 255, 255))
    cv2.putText(
        frame,
        f"Target: {collector.active_label}",
        (330, 28),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.65,
        lbl_color,
        2,
        cv2.LINE_AA,
    )

    # Recording mode tag
    rec_mode_str = "[REC CONTINUOUS]" if collector.is_continuous_recording else "[MANUAL/PAUSED]"
    rec_color = (239, 68, 68) if collector.is_continuous_recording else (148, 163, 184)
    cv2.putText(
        frame,
        rec_mode_str,
        (w - 240, 28),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.55,
        rec_color,
        2,
        cv2.LINE_AA,
    )

    # Class Counter Bar
    counts = collector.class_counts
    total = sum(counts.values())
    counter_str = (
        f"GOOD: {counts['GOOD']}  |  WARNING: {counts['WARNING']}  |  "
        f"POOR: {counts['POOR']}  |  Total: {total}"
    )
    cv2.putText(
        frame,
        counter_str,
        (15, 52),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.5,
        (226, 232, 240),
        1,
        cv2.LINE_AA,
    )

    # Bottom Instructions Bar
    help_overlay = frame.copy()
    cv2.rectangle(help_overlay, (0, h - 35), (w, h), (15, 23, 42), -1)
    cv2.addWeighted(help_overlay, 0.75, frame, 0.25, 0, frame)

    instructions = "[G]=Good | [W]=Warning | [B]=Poor | [SPACE]=Capture | [C]=Toggle Stream | [Q]=Quit"
    cv2.putText(
        frame,
        instructions,
        (15, h - 12),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.45,
        (148, 163, 184),
        1,
        cv2.LINE_AA,
    )


def main():
    import cv2
    from camera import CameraManager, CameraNotFoundError, CameraPermissionError
    from pose_detector import PoseDetector
    parser = argparse.ArgumentParser(description="PostureGuard Phase 7 - Dataset Collection System")
    parser.add_argument("--output", type=str, default="dataset/raw/posture_data.csv", help="Path to output CSV")
    parser.add_argument("--participant", type=str, default="user_01", help="Participant identifier")
    parser.add_argument("--camera-index", type=int, default=0, help="Camera device index")
    parser.add_argument("--width", type=int, default=640, help="Frame width")
    parser.add_argument("--height", type=int, default=480, help="Frame height")
    parser.add_argument("--mock", action="store_true", help="Run with synthetic stream for headless testing")
    parser.add_argument("--auto-record", type=int, default=0, help="Automatically capture N samples per class for test verification")

    args = parser.parse_args()

    print("==================================================")
    print("  PostureGuard: Dataset Collection Initializing   ")
    print("==================================================")
    print(f"Output Dataset : {args.output}")
    print(f"Participant ID : {args.participant}")
    print(f"Camera Index   : {args.camera_index}")
    print(f"Mock Mode      : {args.mock}")
    print("--------------------------------------------------")

    camera = CameraManager(
        camera_index=args.camera_index,
        width=args.width,
        height=args.height,
        fps_limit=30,
        mock_mode=args.mock,
    )

    pose_detector = PoseDetector(mock_mode=args.mock)
    feature_extractor = FeatureExtractor(min_visibility=0.5)
    collector = DatasetCollector(output_csv=args.output, participant_id=args.participant)

    try:
        camera.start()
        print("[SUCCESS] Data collection session started.")
        print("[INFO] Controls:")
        print("  - Press 'g': Set label to GOOD")
        print("  - Press 'w': Set label to WARNING")
        print("  - Press 'b': Set label to POOR")
        print("  - Press SPACE: Capture single sample")
        print("  - Press 'c': Toggle continuous streaming recording")
        print("  - Press 'q' or ESC: Save and quit\n")
    except CameraNotFoundError as e:
        print(f"\n[ERROR] Camera Not Found: {e}")
        sys.exit(1)

    has_display = (os.name == "nt") or (sys.platform == "darwin") or bool(os.environ.get("DISPLAY"))
    if not has_display:
        os.environ["QT_QPA_PLATFORM"] = "offscreen"

    window_name = "PostureGuard - Dataset Collection"
    frames = 0

    try:
        # Automated test verification mode
        if args.auto_record > 0:
            print(f"[INFO] Auto-record active: Capturing {args.auto_record} samples per class...")
            for target_label in ["GOOD", "WARNING", "POOR"]:
                collector.set_label(target_label)
                for _ in range(args.auto_record):
                    _, raw_frame, _ = camera.read_frame()
                    _, _, lms = pose_detector.process_frame(raw_frame, draw=False)
                    frame_lms = PoseFrameLandmarks(landmarks=lms)
                    features = feature_extractor.extract(frame_lms)
                    collector.record_sample(features, frame_lms)
                    time.sleep(0.01)
            print("[INFO] Auto-recording complete.")
            return

        while camera.is_running():
            success, raw_frame, fps = camera.read_frame()
            if not success or raw_frame is None:
                time.sleep(0.05)
                continue

            frames += 1
            annotated_frame, has_pose, landmarks = pose_detector.process_frame(raw_frame, draw=True)
            frame_lms = PoseFrameLandmarks(landmarks=landmarks, frame_width=args.width, frame_height=args.height)
            features = feature_extractor.extract(frame_lms)

            # Continuous recording if toggled on
            if collector.is_continuous_recording and has_pose:
                collector.record_sample(features, frame_lms)

            draw_collection_hud(annotated_frame, collector, fps, has_pose)

            if has_display:
                try:
                    cv2.imshow(window_name, annotated_frame)
                    key = cv2.waitKey(1) & 0xFF

                    if key == ord("q") or key == 27:
                        print("\n[INFO] Exiting data collection...")
                        break
                    elif key == ord("g") or key == ord("1"):
                        collector.set_label("GOOD")
                        print("[LABEL CHANGED] Set active label to: GOOD")
                    elif key == ord("w") or key == ord("2"):
                        collector.set_label("WARNING")
                        print("[LABEL CHANGED] Set active label to: WARNING")
                    elif key == ord("b") or key == ord("p") or key == ord("3"):
                        collector.set_label("POOR")
                        print("[LABEL CHANGED] Set active label to: POOR")
                    elif key == 32:  # SPACE bar
                        if collector.record_sample(features, frame_lms):
                            print(f"[CAPTURED] Recorded 1 sample for: {collector.active_label}")
                    elif key == ord("c"):
                        collector.is_continuous_recording = not collector.is_continuous_recording
                        state = "ON" if collector.is_continuous_recording else "OFF"
                        print(f"[RECORDING] Continuous streaming recording: {state}")
                except Exception as cv_err:
                    has_display = False
                    print(f"[NOTE] Display error: {cv_err}")
            else:
                if frames % 10 == 0:
                    counts = collector.class_counts
                    print(
                        f"[STATUS] Frame {frames} | Label: {collector.active_label} | "
                        f"Samples - G:{counts['GOOD']} W:{counts['WARNING']} P:{counts['POOR']}"
                    )
                if frames >= 20:
                    break

    except KeyboardInterrupt:
        print("\n[INFO] Session interrupted by user.")
    finally:
        camera.release()
        pose_detector.close()
        if has_display:
            try:
                cv2.destroyAllWindows()
            except Exception:
                pass

        total_samples = sum(collector.class_counts.values())
        print("==================================================")
        print(f"  Collection Complete! Total Samples: {total_samples}")
        print(f"  GOOD: {collector.class_counts['GOOD']} | WARNING: {collector.class_counts['WARNING']} | POOR: {collector.class_counts['POOR']}")
        print(f"  Dataset saved to: {collector.output_csv}")
        print("==================================================")


if __name__ == "__main__":
    main()
