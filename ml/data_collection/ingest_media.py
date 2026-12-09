"""PostureGuard - Video & Image Folder Media Ingestor
Converts labeled image folders (GOOD/, WARNING/, POOR/) or video clips into
the posture_v2.csv schema using MediaPipe Pose Landmarker.
"""

import argparse
import os
import sys
from typing import List

_this_dir = os.path.abspath(os.path.dirname(__file__))
_root_dir = os.path.abspath(os.path.join(_this_dir, "../.."))
_cv_dir = os.path.join(_root_dir, "computer_vision")

for p in [_root_dir, _cv_dir, _this_dir]:
    if p not in sys.path:
        sys.path.insert(0, p)

from collect_v2 import DatasetCollectorV2
from features import FeatureExtractor
from landmarks import PoseFrameLandmarks
from pose_detector import PoseDetector

IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}
VIDEO_EXTS = {".mp4", ".avi", ".mov", ".mkv"}


def ingest_image_folder(
    input_dir: str,
    output_csv: str,
    participant_id: str = "external_img",
    min_visibility: float = 0.5,
) -> int:
    """Processes subdirectories GOOD/, WARNING/, POOR/ inside input_dir."""
    import cv2

    detector = PoseDetector(static_image_mode=True, smooth_landmarks=False)
    extractor = FeatureExtractor(min_visibility=min_visibility)
    collector = DatasetCollectorV2(
        output_csv=output_csv,
        participant_id=participant_id,
        device_type="external_image",
        min_interval_sec=0.0,
    )
    imported = 0

    try:
        for label in ("GOOD", "WARNING", "POOR"):
            class_dir = os.path.join(input_dir, label)
            if not os.path.isdir(class_dir):
                continue
            collector.set_label(label)
            for fname in sorted(os.listdir(class_dir)):
                ext = os.path.splitext(fname)[1].lower()
                if ext not in IMAGE_EXTS:
                    continue
                img = cv2.imread(os.path.join(class_dir, fname))
                if img is None:
                    continue
                _, has_pose, lms = detector.process_frame(img, draw=False)
                if not has_pose:
                    continue
                h, w = img.shape[:2]
                flms = PoseFrameLandmarks(
                    landmarks=lms,
                    frame_width=w,
                    frame_height=h,
                    world_landmarks=detector.last_world_landmarks,
                )
                feats = extractor.extract(flms)
                if collector.record_sample(feats, flms, force_interval_bypass=True):
                    imported += 1
    finally:
        detector.close()
    return imported


def ingest_video_file(
    video_path: str,
    label: str,
    output_csv: str,
    participant_id: str = "video_clip",
    stride_frames: int = 5,
    sub_label: str = "GOOD_POSTURE",
) -> int:
    """Extracts posture samples from a labeled video clip every `stride_frames` frames."""
    import cv2

    cap = cv2.VideoCapture(video_path)
    if not cap.isOpened():
        raise FileNotFoundError(f"Could not open video: {video_path}")

    detector = PoseDetector(static_image_mode=False, smooth_landmarks=True)
    extractor = FeatureExtractor(min_visibility=0.5)
    collector = DatasetCollectorV2(
        output_csv=output_csv,
        participant_id=participant_id,
        device_type="laptop_video",
        min_interval_sec=0.0,
    )
    collector.set_label(label, sub_label=sub_label)
    imported = 0
    idx = 0

    try:
        while True:
            ok, frame = cap.read()
            if not ok or frame is None:
                break
            idx += 1
            _, has_pose, lms = detector.process_frame(frame, draw=False)
            if idx % max(1, stride_frames) != 0 or not has_pose:
                continue
            h, w = frame.shape[:2]
            flms = PoseFrameLandmarks(
                landmarks=lms,
                frame_width=w,
                frame_height=h,
                world_landmarks=detector.last_world_landmarks,
            )
            feats = extractor.extract(flms)
            if collector.record_sample(feats, flms, force_interval_bypass=True):
                imported += 1
    finally:
        cap.release()
        detector.close()
    return imported


def main() -> None:
    parser = argparse.ArgumentParser(description="PostureGuard Media Dataset Ingestor")
    parser.add_argument("--mode", choices=["images", "video"], required=True)
    parser.add_argument("--input", required=True, help="Folder with GOOD/WARNING/POOR subdirs or video file path")
    parser.add_argument("--label", default="GOOD", choices=["GOOD", "WARNING", "POOR"], help="Label for video mode")
    parser.add_argument("--sub-label", default="GOOD_POSTURE")
    parser.add_argument("--participant", default="user_01")
    parser.add_argument("--stride", type=int, default=5, help="Sample every N frames in video mode")
    parser.add_argument("--output", default="dataset/raw/posture_v2.csv")
    args = parser.parse_args()

    if args.mode == "images":
        count = ingest_image_folder(args.input, args.output, participant_id=args.participant)
    else:
        count = ingest_video_file(
            args.input,
            label=args.label,
            output_csv=args.output,
            participant_id=args.participant,
            stride_frames=args.stride,
            sub_label=args.sub_label,
        )
    print(f"[INGEST COMPLETE] Imported {count} validated samples into {args.output}")


if __name__ == "__main__":
    main()
