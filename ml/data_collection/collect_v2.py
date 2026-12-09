"""PostureGuard - Laptop Webcam Dataset Collector v2
Captures 3D MediaPipe landmarks, world coordinates, extended 18 ergonomic features,
and session baseline calibration into dataset/raw/posture_v2.csv.
"""

import argparse
import csv
from datetime import datetime, timezone
import json
import os
import sys
import time
from typing import Any, Dict, List, Optional
import uuid

_this_dir = os.path.abspath(os.path.dirname(__file__))
_root_dir = os.path.abspath(os.path.join(_this_dir, "../.."))
_cv_dir = os.path.join(_root_dir, "computer_vision")

for p in [_root_dir, _cv_dir, _this_dir]:
    if p not in sys.path:
        sys.path.insert(0, p)

from features import CalibrationBaseline, FeatureExtractor, PostureFeatures
from landmarks import PoseFrameLandmarks

CORE_EXPORT_LANDMARKS = [
    "nose",
    "left_eye",
    "right_eye",
    "left_ear",
    "right_ear",
    "left_shoulder",
    "right_shoulder",
    "left_elbow",
    "right_elbow",
    "left_wrist",
    "right_wrist",
    "left_hip",
    "right_hip",
]

V2_CSV_COLUMNS = (
    [
        "timestamp",
        "session_id",
        "participant_id",
        "device_type",
        "frame_width",
        "frame_height",
    ]
    + PostureFeatures.extended_feature_names()
    + [
        "mean_visibility",
        "duration_in_posture_sec",
        "is_calibrated",
        "sub_label",
        "label",
        "landmarks_json",
        "world_landmarks_json",
    ]
)


def serialize_subset_landmarks(landmarks: Dict[str, Any]) -> str:
    """Serializes core upper-body landmarks to compact JSON for train-time augmentation."""
    subset = {}
    for name in CORE_EXPORT_LANDMARKS:
        lm = landmarks.get(name)
        if lm is not None:
            subset[name] = lm.to_dict()
    return json.dumps(subset, separators=(",", ":"))


class DatasetCollectorV2:
    """Records extended 3D features and raw landmarks for laptop posture training."""

    def __init__(
        self,
        output_csv: str = "dataset/raw/posture_v2.csv",
        participant_id: str = "user_01",
        device_type: str = "laptop_webcam",
        min_interval_sec: float = 0.20,
    ):
        self.output_csv = output_csv
        self.participant_id = participant_id
        self.device_type = device_type
        self.min_interval_sec = min_interval_sec
        self.session_id = f"v2_{str(uuid.uuid4())[:8]}"

        self.class_counts = {"GOOD": 0, "WARNING": 0, "POOR": 0}
        self.active_label = "GOOD"
        self.active_sub_label = "GOOD_POSTURE"
        self.is_continuous_recording = False
        self.last_record_time = 0.0
        self.posture_start_time = time.time()
        self.is_calibrated = False
        self._initialize_csv()

    def _initialize_csv(self) -> None:
        parent = os.path.dirname(self.output_csv)
        if parent:
            os.makedirs(parent, exist_ok=True)
        needs_header = (not os.path.exists(self.output_csv)) or (os.path.getsize(self.output_csv) == 0)
        if needs_header:
            with open(self.output_csv, "w", newline="", encoding="utf-8") as f:
                csv.writer(f).writerow(V2_CSV_COLUMNS)
        else:
            try:
                with open(self.output_csv, "r", encoding="utf-8") as f:
                    for row in csv.DictReader(f):
                        lbl = row.get("label")
                        if lbl in self.class_counts:
                            self.class_counts[lbl] += 1
            except Exception:
                pass

    def set_label(self, label: str, sub_label: Optional[str] = None) -> None:
        if label != self.active_label:
            self.active_label = label
            self.posture_start_time = time.time()
        if sub_label:
            self.active_sub_label = sub_label
        elif label == "GOOD":
            self.active_sub_label = "GOOD_POSTURE"
        elif self.active_sub_label == "GOOD_POSTURE":
            self.active_sub_label = "FORWARD_HEAD"

    def record_sample(
        self,
        features: PostureFeatures,
        frame_lms: PoseFrameLandmarks,
        force_interval_bypass: bool = False,
    ) -> bool:
        if not features.is_valid:
            return False

        now = time.time()
        if not force_interval_bypass and (now - self.last_record_time) < self.min_interval_sec:
            return False

        core_vis = [
            frame_lms.landmarks[k].visibility
            for k in ("nose", "left_shoulder", "right_shoulder")
            if k in frame_lms.landmarks
        ]
        mean_vis = sum(core_vis) / max(1, len(core_vis))
        if mean_vis < 0.50:
            return False

        duration = now - self.posture_start_time
        ts_str = datetime.now(timezone.utc).isoformat()
        feat_map = features.to_dict()

        row = (
            [
                ts_str,
                self.session_id,
                self.participant_id,
                self.device_type,
                frame_lms.frame_width,
                frame_lms.frame_height,
            ]
            + [feat_map[name] for name in PostureFeatures.extended_feature_names()]
            + [
                round(mean_vis, 4),
                round(duration, 2),
                int(self.is_calibrated),
                self.active_sub_label,
                self.active_label,
                serialize_subset_landmarks(frame_lms.landmarks),
                serialize_subset_landmarks(frame_lms.world_landmarks),
            ]
        )

        with open(self.output_csv, "a", newline="", encoding="utf-8") as f:
            csv.writer(f).writerow(row)

        self.class_counts[self.active_label] += 1
        self.last_record_time = now
        return True


def _draw_hud(
    frame: Any,
    collector: DatasetCollectorV2,
    features: PostureFeatures,
    calibrating: bool,
) -> None:
    import cv2

    h, w = frame.shape[:2]
    overlay = frame.copy()
    cv2.rectangle(overlay, (0, 0), (w, 72), (15, 23, 42), -1)
    cv2.addWeighted(overlay, 0.88, frame, 0.12, 0, frame)

    label_colors = {
        "GOOD": (16, 185, 129),
        "WARNING": (251, 191, 36),
        "POOR": (239, 68, 68),
    }
    lbl_col = label_colors.get(collector.active_label, (255, 255, 255))
    cal_str = "CALIBRATING..." if calibrating else ("CAL:ON" if collector.is_calibrated else "CAL:OFF")

    cv2.putText(
        frame,
        f"Collector v2 [{collector.participant_id}] | {cal_str}",
        (12, 24),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.55,
        (255, 255, 255),
        2,
        cv2.LINE_AA,
    )
    cv2.putText(
        frame,
        f"Target: {collector.active_label} ({collector.active_sub_label})",
        (12, 46),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.50,
        lbl_col,
        2,
        cv2.LINE_AA,
    )

    counts = collector.class_counts
    rec_tag = "[REC ON]" if collector.is_continuous_recording else "[PAUSED]"
    cv2.putText(
        frame,
        f"{rec_tag}  G:{counts['GOOD']} W:{counts['WARNING']} P:{counts['POOR']}",
        (w - 300, 24),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.50,
        (239, 68, 68) if collector.is_continuous_recording else (148, 163, 184),
        2,
        cv2.LINE_AA,
    )

    if features.is_valid:
        diag = (
            f"Neck2D:{features.neck_inclination_deg:.1f} Pitch3D:{features.neck_forward_pitch_deg:.1f} "
            f"Ratio:{features.head_shoulder_ratio:.2f} Hips:{int(features.hips_visible)}"
        )
    else:
        diag = "Pose not detected - center head and shoulders"
    cv2.putText(
        frame,
        diag,
        (12, 65),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.42,
        (148, 163, 184),
        1,
        cv2.LINE_AA,
    )

    bottom = frame.copy()
    cv2.rectangle(bottom, (0, h - 42), (w, h), (15, 23, 42), -1)
    cv2.addWeighted(bottom, 0.80, frame, 0.20, 0, frame)
    cv2.putText(
        frame,
        "[G]=Good [W]=Warn [B]=Poor | [1]=FwdHead [2]=Slouch [3]=Tilt [4]=Lean",
        (12, h - 24),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.40,
        (226, 232, 240),
        1,
        cv2.LINE_AA,
    )
    cv2.putText(
        frame,
        "[N]=Calibrate 2s Upright | [SPACE]=Snap | [C]=Record Loop | [Q]=Quit",
        (12, h - 7),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.40,
        (148, 163, 184),
        1,
        cv2.LINE_AA,
    )


def main() -> None:
    import cv2
    from camera import CameraManager, CameraNotFoundError
    from pose_detector import PoseDetector

    parser = argparse.ArgumentParser(description="PostureGuard Laptop Dataset Collector v2")
    parser.add_argument("--output", type=str, default="dataset/raw/posture_v2.csv")
    parser.add_argument("--participant", type=str, default="user_01")
    parser.add_argument("--camera-index", type=int, default=0)
    parser.add_argument("--width", type=int, default=1280)
    parser.add_argument("--height", type=int, default=720)
    parser.add_argument("--mock", action="store_true")
    parser.add_argument("--auto-record", type=int, default=0)
    args = parser.parse_args()

    camera = CameraManager(
        camera_index=args.camera_index,
        width=args.width,
        height=args.height,
        fps_limit=30,
        mock_mode=args.mock,
    )
    pose_detector = PoseDetector(mock_mode=args.mock)
    feature_extractor = FeatureExtractor(min_visibility=0.5)
    collector = DatasetCollectorV2(output_csv=args.output, participant_id=args.participant)

    try:
        camera.start()
    except CameraNotFoundError as e:
        print(f"[ERROR] {e}")
        sys.exit(1)

    has_display = (os.name == "nt") or (sys.platform == "darwin") or bool(os.environ.get("DISPLAY"))
    calibrating_until = 0.0
    cal_samples: List[PostureFeatures] = []
    frames = 0

    try:
        if args.auto_record > 0:
            for lbl in ("GOOD", "WARNING", "POOR"):
                collector.set_label(lbl)
                for _ in range(args.auto_record):
                    _, frame, _ = camera.read_frame()
                    _, _, lms = pose_detector.process_frame(frame, draw=False)
                    flms = PoseFrameLandmarks(
                        landmarks=lms,
                        frame_width=args.width,
                        frame_height=args.height,
                        world_landmarks=pose_detector.last_world_landmarks,
                    )
                    feats = feature_extractor.extract(flms)
                    collector.record_sample(feats, flms, force_interval_bypass=True)
            return

        while camera.is_running():
            ok, raw_frame, _ = camera.read_frame()
            if not ok or raw_frame is None:
                time.sleep(0.03)
                continue

            frames += 1
            annotated, has_pose, lms = pose_detector.process_frame(raw_frame, draw=True)
            h, w = raw_frame.shape[:2]
            flms = PoseFrameLandmarks(
                landmarks=lms,
                frame_width=w,
                frame_height=h,
                world_landmarks=pose_detector.last_world_landmarks,
            )
            feats = feature_extractor.extract(flms)

            now = time.time()
            is_calibrating = now < calibrating_until
            if is_calibrating and feats.is_valid:
                cal_samples.append(feats)
            elif cal_samples and not is_calibrating:
                n = float(len(cal_samples))
                baseline = CalibrationBaseline(
                    neck_inclination_deg=sum(s.neck_inclination_deg for s in cal_samples) / n,
                    neck_forward_pitch_deg=sum(s.neck_forward_pitch_deg for s in cal_samples) / n,
                    head_shoulder_ratio=sum(s.head_shoulder_ratio for s in cal_samples) / n,
                    shoulder_tilt_deg=sum(s.shoulder_tilt_deg for s in cal_samples) / n,
                    head_scale_ratio=sum(s.head_scale_ratio for s in cal_samples) / n,
                    nose_shoulder_vertical_ratio=sum(s.nose_shoulder_vertical_ratio for s in cal_samples) / n,
                )
                feature_extractor.set_baseline(baseline)
                collector.is_calibrated = True
                cal_samples.clear()
                print("[CALIBRATION] Neutral baseline captured for this recording session.")

            if collector.is_continuous_recording and has_pose and not is_calibrating:
                collector.record_sample(feats, flms)

            _draw_hud(annotated, collector, feats, is_calibrating)

            if has_display:
                cv2.imshow("PostureGuard - Dataset Collector v2", annotated)
                key = cv2.waitKey(1) & 0xFF
                if key in (ord("q"), 27):
                    break
                elif key == ord("g"):
                    collector.set_label("GOOD", "GOOD_POSTURE")
                elif key == ord("w"):
                    collector.set_label("WARNING")
                elif key in (ord("b"), ord("p")):
                    collector.set_label("POOR")
                elif key == ord("1"):
                    collector.set_label(collector.active_label, "FORWARD_HEAD")
                elif key == ord("2"):
                    collector.set_label(collector.active_label, "SLOUCHING")
                elif key == ord("3"):
                    collector.set_label(collector.active_label, "SHOULDER_TILT")
                elif key == ord("4"):
                    collector.set_label(collector.active_label, "LATERAL_LEAN")
                elif key == ord("n"):
                    cal_samples.clear()
                    calibrating_until = time.time() + 2.0
                    print("[CALIBRATION] Hold upright posture for 2 seconds...")
                elif key == 32:
                    collector.record_sample(feats, flms, force_interval_bypass=True)
                elif key == ord("c"):
                    collector.is_continuous_recording = not collector.is_continuous_recording
            else:
                if frames >= 20:
                    break
    finally:
        camera.release()
        pose_detector.close()
        if has_display:
            try:
                cv2.destroyAllWindows()
            except Exception:
                pass
        print(f"[DONE] Saved dataset to {collector.output_csv} | Counts: {collector.class_counts}")


if __name__ == "__main__":
    main()
