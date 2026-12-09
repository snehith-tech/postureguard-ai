"""PostureGuard - MediaPipe Pose Detector Module
Supports both MediaPipe Tasks API (modern 1.x) and MediaPipe Solutions API (classic 0.10.x),
with automatic model resolution, normalized coordinate extraction, skeleton rendering,
and confidence filtering.
"""

import math
import os
import sys
import time
from typing import Any, Dict, List, Optional, Tuple

sys.path.insert(0, os.path.abspath(os.path.dirname(__file__)))
from camera import cv2, np
from landmarks import Landmark, PoseFrameLandmarks

# Maintain backward compatibility alias
LandmarkPoint = Landmark


class _OneEuroChannel:
    """Single scalar One-Euro low-pass filter for adaptive jitter removal."""

    def __init__(self, min_cutoff: float = 1.2, beta: float = 0.04, d_cutoff: float = 1.0):
        self.min_cutoff = min_cutoff
        self.beta = beta
        self.d_cutoff = d_cutoff
        self._x_prev: Optional[float] = None
        self._dx_prev: float = 0.0
        self._t_prev: Optional[float] = None

    @staticmethod
    def _alpha(cutoff: float, dt: float) -> float:
        tau = 1.0 / (2.0 * math.pi * max(1e-4, cutoff))
        return 1.0 / (1.0 + tau / max(1e-4, dt))

    def filter(self, x: float, t: float) -> float:
        if self._t_prev is None or self._x_prev is None:
            self._x_prev = x
            self._dx_prev = 0.0
            self._t_prev = t
            return x
        dt = max(1e-3, t - self._t_prev)
        dx = (x - self._x_prev) / dt
        a_d = self._alpha(self.d_cutoff, dt)
        dx_hat = a_d * dx + (1.0 - a_d) * self._dx_prev
        cutoff = self.min_cutoff + self.beta * abs(dx_hat)
        a = self._alpha(cutoff, dt)
        x_hat = a * x + (1.0 - a) * self._x_prev
        self._x_prev = x_hat
        self._dx_prev = dx_hat
        self._t_prev = t
        return x_hat


class LandmarkFilterBank:
    """Applies independent One-Euro filters to each tracked landmark coordinate."""

    def __init__(self, min_cutoff: float = 1.2, beta: float = 0.04):
        self.min_cutoff = min_cutoff
        self.beta = beta
        self._channels: Dict[Tuple[str, str], _OneEuroChannel] = {}

    def smooth(
        self, landmarks: Dict[str, LandmarkPoint], t: float, min_visibility: float = 0.35
    ) -> Dict[str, LandmarkPoint]:
        smoothed: Dict[str, LandmarkPoint] = {}
        for name, lm in landmarks.items():
            if lm.visibility < min_visibility or math.isnan(lm.x) or math.isnan(lm.y):
                smoothed[name] = lm
                continue
            vals = []
            for axis, raw in (("x", lm.x), ("y", lm.y), ("z", lm.z)):
                key = (name, axis)
                ch = self._channels.get(key)
                if ch is None:
                    ch = _OneEuroChannel(min_cutoff=self.min_cutoff, beta=self.beta)
                    self._channels[key] = ch
                vals.append(ch.filter(raw, t))
            smoothed[name] = LandmarkPoint(
                name=lm.name,
                x=vals[0],
                y=vals[1],
                z=vals[2],
                visibility=lm.visibility,
            )
        return smoothed

    def reset(self) -> None:
        self._channels.clear()

# Landmark index constants from MediaPipe Pose (33 points)
LANDMARK_NAMES = {
    0: "nose",
    1: "left_eye_inner",
    2: "left_eye",
    3: "left_eye_outer",
    4: "right_eye_inner",
    5: "right_eye",
    6: "right_eye_outer",
    7: "left_ear",
    8: "right_ear",
    9: "mouth_left",
    10: "mouth_right",
    11: "left_shoulder",
    12: "right_shoulder",
    13: "left_elbow",
    14: "right_elbow",
    15: "left_wrist",
    16: "right_wrist",
    17: "left_pinky",
    18: "right_pinky",
    19: "left_index",
    20: "right_index",
    21: "left_thumb",
    22: "right_thumb",
    23: "left_hip",
    24: "right_hip",
    25: "left_knee",
    26: "right_knee",
    27: "left_ankle",
    28: "right_ankle",
    29: "left_heel",
    30: "right_heel",
    31: "left_foot_index",
    32: "right_foot_index",
}

# Ergonomic connections for sitting workstation posture analysis
KEY_SKELETON_CONNECTIONS = [
    # Head & Neck alignment
    ("left_ear", "left_eye"),
    ("right_ear", "right_eye"),
    ("left_eye", "nose"),
    ("right_eye", "nose"),
    # Shoulders
    ("left_shoulder", "right_shoulder"),
    # Torso (spine alignment approximation)
    ("left_shoulder", "left_hip"),
    ("right_shoulder", "right_hip"),
    ("left_hip", "right_hip"),
    # Left Arm
    ("left_shoulder", "left_elbow"),
    ("left_elbow", "left_wrist"),
    # Right Arm
    ("right_shoulder", "right_elbow"),
    ("right_elbow", "right_wrist"),
    # Lower Body (when visible)
    ("left_hip", "left_knee"),
    ("left_knee", "left_ankle"),
    ("right_hip", "right_knee"),
    ("right_knee", "right_ankle"),
]


class PoseDetector:
    """Detects human pose landmarks using Google MediaPipe Pose.

    Automatically detects and uses either the modern MediaPipe Tasks API or the
    classic MediaPipe Solutions API, falling back gracefully to mock mode when needed.
    """

    def __init__(
        self,
        static_image_mode: bool = False,
        model_complexity: int = 1,
        smooth_landmarks: bool = True,
        min_detection_confidence: float = 0.5,
        min_tracking_confidence: float = 0.5,
        mock_mode: bool = False,
        model_path: str = "models/pose_landmarker_lite.task",
    ):
        self.static_image_mode = static_image_mode
        self.model_complexity = model_complexity
        self.smooth_landmarks = smooth_landmarks
        self.min_detection_confidence = min_detection_confidence
        self.min_tracking_confidence = min_tracking_confidence
        self.mock_mode = mock_mode
        self.model_path = model_path

        self.backend = "mock" if mock_mode else "none"
        self.detector = None
        self.mp_image_module = None
        self.tasks_running_mode = "IMAGE"
        self._last_timestamp_ms = 0
        self.last_landmarks: Dict[str, LandmarkPoint] = {}
        self.last_world_landmarks: Dict[str, LandmarkPoint] = {}
        self._landmark_filter = LandmarkFilterBank() if smooth_landmarks and not static_image_mode else None
        self._world_filter = LandmarkFilterBank() if smooth_landmarks and not static_image_mode else None

        if not self.mock_mode:
            self._initialize_mediapipe()

    def _resolve_model_path(self) -> Optional[str]:
        candidates = [self.model_path]
        base_dir = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
        candidates.append(os.path.join(base_dir, self.model_path))
        # Prefer full model automatically if model_complexity >= 2 and full task file is installed
        if self.model_complexity >= 2:
            full_candidate = os.path.join(base_dir, "models/pose_landmarker_full.task")
            if os.path.exists(full_candidate):
                candidates.insert(0, full_candidate)
        candidates.append(os.path.join(base_dir, "models/pose_landmarker_lite.task"))
        for cand in candidates:
            if cand and os.path.exists(cand):
                return cand
        return None

    def _initialize_mediapipe(self) -> None:
        """Attempts to initialize MediaPipe using Tasks API (VIDEO mode) or Solutions API."""
        errors = []
        try:
            import mediapipe as mp
            if hasattr(mp, "solutions") and hasattr(mp.solutions, "pose"):
                self.mp_pose = mp.solutions.pose
                self.detector = self.mp_pose.Pose(
                    static_image_mode=self.static_image_mode,
                    model_complexity=self.model_complexity,
                    smooth_landmarks=self.smooth_landmarks,
                    min_detection_confidence=self.min_detection_confidence,
                    min_tracking_confidence=self.min_tracking_confidence,
                )
                self.backend = "solutions"
                print("[INFO] PoseDetector initialized with MediaPipe Solutions API (live body tracking).")
                return
        except Exception as e:
            errors.append(f"solutions: {e}")

        try:
            import mediapipe as mp
            from mediapipe.tasks import python
            from mediapipe.tasks.python import vision

            resolved_model = self._resolve_model_path()
            if resolved_model:
                base_options = python.BaseOptions(model_asset_path=resolved_model)
                running_mode = (
                    vision.RunningMode.IMAGE
                    if self.static_image_mode
                    else vision.RunningMode.VIDEO
                )
                options = vision.PoseLandmarkerOptions(
                    base_options=base_options,
                    running_mode=running_mode,
                    output_segmentation_masks=False,
                    min_pose_detection_confidence=self.min_detection_confidence,
                    min_pose_presence_confidence=self.min_detection_confidence,
                    min_tracking_confidence=self.min_tracking_confidence,
                )
                self.detector = vision.PoseLandmarker.create_from_options(options)
                self.mp_image_module = mp
                self.tasks_running_mode = "IMAGE" if self.static_image_mode else "VIDEO"
                self.backend = "tasks"
                print(
                    f"[INFO] PoseDetector initialized with MediaPipe Tasks API "
                    f"({os.path.basename(resolved_model)}, mode={self.tasks_running_mode})."
                )
                return
            else:
                errors.append(f"tasks model missing: {self.model_path}")
        except Exception as e:
            errors.append(f"tasks: {e}")

        self.backend = "mock"
        self.mock_mode = True
        reason = "; ".join(errors) if errors else "mediapipe not installed"
        print(f"[WARNING] MediaPipe Pose unavailable ({reason}). Falling back to synthetic mock landmarks.")

    def _extract_landmark_dict(self, raw_list: Any) -> Dict[str, LandmarkPoint]:
        landmarks: Dict[str, LandmarkPoint] = {}
        for idx, lm in enumerate(raw_list):
            name = LANDMARK_NAMES.get(idx, f"landmark_{idx}")
            vis = float(getattr(lm, "visibility", 1.0) or 1.0)
            landmarks[name] = LandmarkPoint(
                name=name,
                x=float(lm.x),
                y=float(lm.y),
                z=float(lm.z),
                visibility=vis,
            )
        return landmarks

    def process_frame(
        self, frame: Any, draw: bool = True
    ) -> Tuple[Any, bool, Dict[str, LandmarkPoint]]:
        """Processes an OpenCV BGR frame, extracts landmarks + world landmarks, and optionally draws skeleton."""
        output_frame = frame.copy() if hasattr(frame, "copy") else frame
        self.last_landmarks = {}
        self.last_world_landmarks = {}
        now_sec = time.monotonic()

        if self.mock_mode or self.backend == "mock":
            landmarks = self._generate_mock_pose()
            self.last_landmarks = landmarks
            self.last_world_landmarks = self._generate_mock_world_pose()
            if draw:
                self.draw_custom_skeleton(output_frame, landmarks)
            return output_frame, True, landmarks

        if self.backend == "solutions":
            rgb_frame = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
            rgb_frame.flags.writeable = False
            results = self.detector.process(rgb_frame)
            rgb_frame.flags.writeable = True

            if not results or not results.pose_landmarks:
                return output_frame, False, {}

            landmarks = self._extract_landmark_dict(results.pose_landmarks.landmark)
            world_lms = (
                self._extract_landmark_dict(results.pose_world_landmarks.landmark)
                if getattr(results, "pose_world_landmarks", None)
                else {}
            )
            if self._landmark_filter is not None:
                landmarks = self._landmark_filter.smooth(landmarks, now_sec)
            if self._world_filter is not None and world_lms:
                world_lms = self._world_filter.smooth(world_lms, now_sec)

            self.last_landmarks = landmarks
            self.last_world_landmarks = world_lms
            if draw:
                self.draw_custom_skeleton(output_frame, landmarks)
            return output_frame, True, landmarks

        elif self.backend == "tasks":
            rgb_frame = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
            mp_image = self.mp_image_module.Image(
                image_format=self.mp_image_module.ImageFormat.SRGB, data=rgb_frame
            )
            if self.tasks_running_mode == "VIDEO":
                ts_ms = max(self._last_timestamp_ms + 1, int(now_sec * 1000))
                self._last_timestamp_ms = ts_ms
                detection_result = self.detector.detect_for_video(mp_image, ts_ms)
            else:
                detection_result = self.detector.detect(mp_image)

            if not detection_result.pose_landmarks or len(detection_result.pose_landmarks) == 0:
                return output_frame, False, {}

            landmarks = self._extract_landmark_dict(detection_result.pose_landmarks[0])
            world_lms = (
                self._extract_landmark_dict(detection_result.pose_world_landmarks[0])
                if getattr(detection_result, "pose_world_landmarks", None)
                and len(detection_result.pose_world_landmarks) > 0
                else {}
            )
            if self._landmark_filter is not None:
                landmarks = self._landmark_filter.smooth(landmarks, now_sec)
            if self._world_filter is not None and world_lms:
                world_lms = self._world_filter.smooth(world_lms, now_sec)

            self.last_landmarks = landmarks
            self.last_world_landmarks = world_lms
            if draw:
                self.draw_custom_skeleton(output_frame, landmarks)
            return output_frame, True, landmarks

        return output_frame, False, {}

    def draw_custom_skeleton(
        self,
        frame: Any,
        landmarks: Dict[str, LandmarkPoint],
        min_visibility: float = 0.5,
        joint_statuses: Optional[Dict[str, str]] = None,
    ) -> None:
        """Renders ergonomic posture skeleton overlay with optional status-colored joints and links."""
        h, w = frame.shape[:2]
        status_colors = {
            "GOOD": (16, 185, 129),     # Emerald
            "WARNING": (251, 191, 36),  # Amber
            "POOR": (239, 68, 68),      # Red
        }

        for start_name, end_name in KEY_SKELETON_CONNECTIONS:
            p1 = landmarks.get(start_name)
            p2 = landmarks.get(end_name)
            if p1 and p2 and p1.visibility >= min_visibility and p2.visibility >= min_visibility:
                x1, y1 = int(p1.x * w), int(p1.y * h)
                x2, y2 = int(p2.x * w), int(p2.y * h)

                if "shoulder" in start_name and "shoulder" in end_name:
                    status = (joint_statuses or {}).get("shoulder")
                    color = status_colors.get(status, (56, 189, 248))
                    thickness = 3
                elif ("shoulder" in start_name and "hip" in end_name) or ("hip" in start_name and "hip" in end_name):
                    status = (joint_statuses or {}).get("torso")
                    color = status_colors.get(status, (16, 185, 129))
                    thickness = 3
                elif "wrist" in start_name or "wrist" in end_name or "elbow" in start_name:
                    status = (joint_statuses or {}).get("arm")
                    color = status_colors.get(status, (251, 191, 36))
                    thickness = 2
                else:
                    status = (joint_statuses or {}).get("neck")
                    color = status_colors.get(status, (226, 232, 240))
                    thickness = 2

                cv2.line(frame, (x1, y1), (x2, y2), color, thickness, cv2.LINE_AA)

        for name, p in landmarks.items():
            if p.visibility >= min_visibility:
                cx, cy = int(p.x * w), int(p.y * h)

                if name in ("left_shoulder", "right_shoulder", "nose", "left_ear", "right_ear"):
                    cv2.circle(frame, (cx, cy), 7, (15, 23, 42), -1, cv2.LINE_AA)
                    cv2.circle(frame, (cx, cy), 5, (56, 189, 248), -1, cv2.LINE_AA)
                elif name in ("left_elbow", "right_elbow", "left_wrist", "right_wrist", "left_hip", "right_hip"):
                    cv2.circle(frame, (cx, cy), 6, (15, 23, 42), -1, cv2.LINE_AA)
                    cv2.circle(frame, (cx, cy), 4, (16, 185, 129), -1, cv2.LINE_AA)
                elif name in ("left_knee", "right_knee", "left_ankle", "right_ankle"):
                    cv2.circle(frame, (cx, cy), 5, (148, 163, 184), -1, cv2.LINE_AA)

    def _generate_mock_world_pose(self) -> Dict[str, LandmarkPoint]:
        """Generates metric 3D world landmarks (meters) corresponding to upright mock pose."""
        world_coords = {
            "nose": (0.00, -0.58, -0.03, 0.98),
            "left_eye": (-0.03, -0.60, -0.02, 0.98),
            "right_eye": (0.03, -0.60, -0.02, 0.98),
            "left_ear": (-0.07, -0.58, 0.01, 0.95),
            "right_ear": (0.07, -0.58, 0.01, 0.95),
            "left_shoulder": (-0.19, -0.42, 0.02, 0.96),
            "right_shoulder": (0.19, -0.42, 0.02, 0.96),
            "left_elbow": (-0.23, -0.18, 0.01, 0.92),
            "right_elbow": (0.23, -0.18, 0.01, 0.92),
            "left_wrist": (-0.08, -0.16, -0.18, 0.90),
            "right_wrist": (0.08, -0.16, -0.18, 0.90),
            "left_hip": (-0.11, 0.00, 0.00, 0.94),
            "right_hip": (0.11, 0.00, 0.00, 0.94),
        }
        return {
            name: LandmarkPoint(name=name, x=x, y=y, z=z, visibility=vis)
            for name, (x, y, z, vis) in world_coords.items()
        }

    def _generate_mock_pose(self) -> Dict[str, LandmarkPoint]:
        """Generates realistic synthetic landmark coordinates for an upright sitting workstation pose."""
        mock_coords = {
            "nose": (0.50, 0.22, 0.0, 0.98),
            "left_eye": (0.48, 0.20, 0.0, 0.98),
            "right_eye": (0.52, 0.20, 0.0, 0.98),
            "left_ear": (0.44, 0.22, 0.0, 0.95),
            "right_ear": (0.56, 0.22, 0.0, 0.95),
            "left_shoulder": (0.38, 0.38, 0.0, 0.96),
            "right_shoulder": (0.62, 0.38, 0.0, 0.96),
            "left_elbow": (0.35, 0.58, 0.0, 0.92),
            "right_elbow": (0.65, 0.58, 0.0, 0.92),
            "left_wrist": (0.48, 0.60, 0.0, 0.90),
            "right_wrist": (0.52, 0.60, 0.0, 0.90),
            "left_hip": (0.42, 0.82, 0.0, 0.94),
            "right_hip": (0.58, 0.82, 0.0, 0.94),
            "left_knee": (0.40, 0.96, 0.0, 0.85),
            "right_knee": (0.60, 0.96, 0.0, 0.85),
            "left_ankle": (0.40, 0.99, 0.0, 0.70),
            "right_ankle": (0.60, 0.99, 0.0, 0.70),
        }
        res = {}
        for name, (x, y, z, vis) in mock_coords.items():
            res[name] = LandmarkPoint(name=name, x=x, y=y, z=z, visibility=vis)
        return res

    def close(self) -> None:
        """Releases underlying resources."""
        if self.detector is not None and hasattr(self.detector, "close"):
            try:
                self.detector.close()
            except Exception:
                pass
            self.detector = None

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc_val, exc_tb):
        self.close()
