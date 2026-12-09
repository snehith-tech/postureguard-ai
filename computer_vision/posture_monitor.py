"""PostureGuard - Real-Time Machine Learning Posture Monitor
Orchestrates the complete live inference pipeline:
Camera Frame -> MediaPipe Pose -> Landmarks -> Geometric Features ->
Feature Preprocessing -> Machine Learning Model -> Temporal Smoothing ->
Ergonomic Explanations -> Annotated Visual Output.

Key design feature: Temporal Smoothing over a sliding window prevents single-frame
jitter or momentary movement (e.g., reaching for a cup) from triggering false alerts.
"""

from collections import deque
from dataclasses import dataclass, field
import math
import os
import sys
import time
from typing import Any, Deque, Dict, List, Optional, Tuple

# Ensure proper paths for local imports
_cv_dir = os.path.abspath(os.path.dirname(__file__))
_root_dir = os.path.abspath(os.path.join(_cv_dir, ".."))
_ml_prep_dir = os.path.abspath(os.path.join(_root_dir, "ml/preprocessing"))

for p in [_cv_dir, _root_dir, _ml_prep_dir]:
    if p not in sys.path:
        sys.path.insert(0, p)

from camera import np
from features import CalibrationBaseline, FeatureExtractor, PostureFeatures
from landmarks import PoseFrameLandmarks
from pose_detector import PoseDetector
from posture_rules import (
    PostureCategory,
    PostureRuleEngine,
    PostureState,
    RuleEvaluationResult,
)

DEFAULT_CALIBRATION_PATH = os.path.join(_cv_dir, "user_calibration.json")


@dataclass
class TemporalSmoother:
    """Applies probability smoothing (uniform or EMA + hysteresis) over a sliding window."""

    window_size: int = 10
    uncertainty_threshold: float = 0.50
    use_hysteresis: bool = False
    _prob_buffer: Deque[Dict[str, float]] = field(default_factory=deque)
    _class_buffer: Deque[str] = field(default_factory=deque)
    _last_smoothed_class: Optional[str] = None

    def __post_init__(self):
        self._prob_buffer = deque(maxlen=self.window_size)
        self._class_buffer = deque(maxlen=self.window_size)

    def add_prediction(self, predicted_class: str, probabilities: Dict[str, float]) -> None:
        """Appends a new instantaneous prediction to the rolling window."""
        self._prob_buffer.append(probabilities)
        self._class_buffer.append(predicted_class)

    def get_smoothed_result(self) -> Tuple[str, float, Dict[str, float], bool]:
        """Calculates smoothed class, confidence, averaged probabilities, and uncertainty."""
        if not self._class_buffer:
            return "UNKNOWN", 0.0, {}, True

        all_classes = list(self._prob_buffer[0].keys()) if self._prob_buffer else ["GOOD", "WARNING", "POOR"]
        avg_probs = {cls_name: 0.0 for cls_name in all_classes}

        if self.use_hysteresis and len(self._prob_buffer) > 1:
            # Exponential weights emphasize recent posture changes while damping single-frame spikes
            weights = [1.0 + 0.25 * idx for idx in range(len(self._prob_buffer))]
            total_w = sum(weights)
            for w, p_dict in zip(weights, self._prob_buffer):
                for cls_name, val in p_dict.items():
                    avg_probs[cls_name] += (val * w) / total_w
        else:
            for p_dict in self._prob_buffer:
                for cls_name, val in p_dict.items():
                    avg_probs[cls_name] += val / len(self._prob_buffer)

        smoothed_class = max(avg_probs.items(), key=lambda item: item[1])[0]

        if self.use_hysteresis and self._last_smoothed_class in avg_probs:
            prev_cls = self._last_smoothed_class
            if smoothed_class != prev_cls:
                # Require a clear margin (> 0.08) over previous stable state to prevent border flicker
                if (avg_probs[smoothed_class] - avg_probs[prev_cls]) < 0.08:
                    smoothed_class = prev_cls

        self._last_smoothed_class = smoothed_class
        confidence = avg_probs[smoothed_class]
        is_uncertain = confidence < self.uncertainty_threshold

        return smoothed_class, round(confidence, 4), avg_probs, is_uncertain

    def reset(self) -> None:
        """Clears the temporal history buffer."""
        self._prob_buffer.clear()
        self._class_buffer.clear()
        self._last_smoothed_class = None


@dataclass
class PostureMonitorResult:
    """Structured result packet from real-time monitoring of a single frame."""

    timestamp: float
    raw_class: str
    smoothed_class: str
    confidence: float
    probabilities: Dict[str, float]
    is_uncertain: bool
    primary_category: str
    explanations: List[str]
    joint_statuses: Dict[str, str]
    features: PostureFeatures
    annotated_frame: Optional[Any] = None

    def to_dict(self) -> Dict[str, Any]:
        """Serializes result into dictionary suitable for FastAPI and mobile clients."""
        return {
            "timestamp": self.timestamp,
            "raw_class": self.raw_class,
            "smoothed_class": self.smoothed_class,
            "confidence": round(self.confidence, 4),
            "probabilities": {k: round(v, 4) for k, v in self.probabilities.items()},
            "is_uncertain": self.is_uncertain,
            "primary_category": self.primary_category,
            "explanations": self.explanations,
            "joint_statuses": self.joint_statuses,
            "features": self.features.to_dict(),
        }


class MLPostureInference:
    """Loads trained model & preprocessor and executes inference on PostureFeatures."""

    def __init__(
        self,
        model_path: str = "ml/models/posture_model.joblib",
        preprocessor_path: str = "ml/models/preprocessor.joblib",
    ):
        self.model_path = model_path
        self.preprocessor_path = preprocessor_path
        self.model = None
        self.preprocessor = None
        self.is_loaded = False
        self.load_error: Optional[str] = None
        self._load_artifacts()

    def _load_artifacts(self) -> None:
        """Loads serialized scikit-learn model and preprocessor."""
        model_file = self.model_path
        if not os.path.isabs(model_file) and not os.path.exists(model_file):
            alt = os.path.join(_root_dir, model_file)
            if os.path.exists(alt):
                model_file = alt

        prep_file = self.preprocessor_path
        if not os.path.isabs(prep_file) and not os.path.exists(prep_file):
            alt = os.path.join(_root_dir, prep_file)
            if os.path.exists(alt):
                prep_file = alt

        if not (os.path.exists(model_file) and os.path.exists(prep_file)):
            self.is_loaded = False
            self.load_error = f"Artifact not found ({model_file} / {prep_file})"
            return

        try:
            import joblib
            from preprocess import PosturePreprocessor  # noqa: F401
            self.model = joblib.load(model_file)
            self.preprocessor = joblib.load(prep_file)
            self.is_loaded = True
            self.load_error = None
        except Exception as err:
            self.model = None
            self.preprocessor = None
            self.is_loaded = False
            self.load_error = str(err)
            print(f"[WARNING] Failed to load ML artifacts ({err}); using rule-based fallback.")

    def predict(self, features: PostureFeatures) -> Tuple[str, Dict[str, float], float]:
        """Performs ML inference on a single PostureFeatures object."""
        if not features.is_valid:
            return "UNKNOWN", {"GOOD": 0.0, "WARNING": 0.0, "POOR": 0.0}, 0.0

        if self.model is not None and self.preprocessor is not None:
            cols = getattr(self.preprocessor, "feature_columns", None)
            vector = features.to_vector(cols)
            X_scaled = self.preprocessor.transform_single(vector)

            if hasattr(self.model, "predict_proba"):
                probs = self.model.predict_proba(X_scaled)[0]
                prob_dict = self.preprocessor.decode_probabilities(probs)
                pred_class = max(prob_dict.items(), key=lambda item: item[1])[0]
                confidence = prob_dict[pred_class]
            else:
                pred_int = self.model.predict(X_scaled)[0]
                pred_class = self.preprocessor.decode_label(pred_int)
                confidence = 1.0
                prob_dict = {c: (1.0 if c == pred_class else 0.0) for c in ["GOOD", "WARNING", "POOR"]}

            return pred_class, prob_dict, confidence

        # Rule-consistent fallback when sklearn/joblib is unavailable
        effective_neck = max(features.neck_inclination_deg, features.neck_forward_pitch_deg)
        if (
            effective_neck >= 25.0
            or features.delta_neck_pitch_deg >= 14.0
            or features.torso_inclination_deg >= 22.0
            or features.shoulder_tilt_deg >= 10.0
            or features.head_shoulder_ratio <= 0.28
            or features.delta_head_shoulder_ratio <= -0.13
            or features.body_asymmetry_score >= 0.45
        ):
            return "POOR", {"GOOD": 0.04, "WARNING": 0.14, "POOR": 0.82}, 0.82
        elif (
            effective_neck >= 15.0
            or features.delta_neck_pitch_deg >= 7.5
            or features.torso_inclination_deg >= 12.0
            or features.shoulder_tilt_deg >= 5.0
            or features.head_shoulder_ratio <= 0.36
            or features.delta_head_shoulder_ratio <= -0.07
            or features.torso_lateral_lean >= 0.045
            or features.left_elbow_angle_deg < 70.0
            or features.left_elbow_angle_deg > 135.0
            or features.right_elbow_angle_deg < 70.0
            or features.right_elbow_angle_deg > 135.0
        ):
            return "WARNING", {"GOOD": 0.12, "WARNING": 0.76, "POOR": 0.12}, 0.76
        else:
            return "GOOD", {"GOOD": 0.90, "WARNING": 0.07, "POOR": 0.03}, 0.90


class RealtimePostureMonitor:
    """Full-stack real-time posture monitor coordinating detection, ML inference, and smoothing."""

    def __init__(
        self,
        model_path: str = "ml/models/posture_model.joblib",
        preprocessor_path: str = "ml/models/preprocessor.joblib",
        window_size: int = 10,
        mock_mode: bool = False,
        model_complexity: int = 1,
        pose_model_path: str = "models/pose_landmarker_lite.task",
        calibration_path: Optional[str] = DEFAULT_CALIBRATION_PATH,
    ):
        self.pose_detector = PoseDetector(
            mock_mode=mock_mode,
            model_complexity=model_complexity,
            model_path=pose_model_path,
        )
        self.calibration_path = calibration_path
        baseline = CalibrationBaseline.load(calibration_path) if calibration_path else None
        self.feature_extractor = FeatureExtractor(min_visibility=0.5, baseline=baseline)
        self.ml_inference = MLPostureInference(model_path=model_path, preprocessor_path=preprocessor_path)
        self.rule_engine = PostureRuleEngine()
        self.smoother = TemporalSmoother(window_size=window_size, use_hysteresis=True)
        self.mock_mode = mock_mode

        # Calibration & motion-gating state
        self._calibrating_until: float = 0.0
        self._calibration_samples: List[PostureFeatures] = []
        self._prev_anchor_xy: Optional[Tuple[float, float]] = None

    @property
    def is_calibrated(self) -> bool:
        return self.feature_extractor.baseline is not None

    @property
    def is_calibrating(self) -> bool:
        return time.time() < self._calibrating_until

    def start_calibration(self, duration_sec: float = 2.0) -> None:
        """Starts capturing upright neutral posture samples for personal laptop calibration."""
        self._calibration_samples = []
        self._calibrating_until = time.time() + max(0.5, duration_sec)

    def clear_calibration(self) -> None:
        """Clears saved neutral calibration baseline."""
        self.feature_extractor.set_baseline(None)
        self._calibrating_until = 0.0
        self._calibration_samples = []
        if self.calibration_path and os.path.exists(self.calibration_path):
            try:
                os.remove(self.calibration_path)
            except Exception:
                pass
        self.reset_smoothing()

    def _update_calibration(self, features: PostureFeatures) -> None:
        if not self.is_calibrating:
            if self._calibration_samples:
                self._finalize_calibration()
            return
        if features.is_valid:
            self._calibration_samples.append(features)
        if time.time() >= self._calibrating_until and self._calibration_samples:
            self._finalize_calibration()

    def _finalize_calibration(self) -> None:
        samples = self._calibration_samples
        self._calibration_samples = []
        self._calibrating_until = 0.0
        if not samples:
            return
        n = float(len(samples))
        baseline = CalibrationBaseline(
            neck_inclination_deg=sum(s.neck_inclination_deg for s in samples) / n,
            neck_forward_pitch_deg=sum(s.neck_forward_pitch_deg for s in samples) / n,
            head_shoulder_ratio=sum(s.head_shoulder_ratio for s in samples) / n,
            shoulder_tilt_deg=sum(s.shoulder_tilt_deg for s in samples) / n,
            head_scale_ratio=sum(s.head_scale_ratio for s in samples) / n,
            nose_shoulder_vertical_ratio=sum(s.nose_shoulder_vertical_ratio for s in samples) / n,
        )
        self.feature_extractor.set_baseline(baseline)
        if self.calibration_path:
            try:
                baseline.save(self.calibration_path)
            except Exception:
                pass
        self.reset_smoothing()
        print(
            f"[CALIBRATION] Neutral baseline saved from {len(samples)} frames "
            f"(3D pitch={baseline.neck_forward_pitch_deg:.1f}°, ratio={baseline.head_shoulder_ratio:.3f})."
        )

    def _is_rapid_motion(self, landmarks: Dict[str, Any]) -> bool:
        nose = landmarks.get("nose")
        l_sh = landmarks.get("left_shoulder")
        r_sh = landmarks.get("right_shoulder")
        if not (nose and l_sh and r_sh):
            self._prev_anchor_xy = None
            return False
        anchor = ((l_sh.x + r_sh.x) * 0.5, (l_sh.y + r_sh.y) * 0.5)
        if self._prev_anchor_xy is None:
            self._prev_anchor_xy = anchor
            return False
        disp = math.hypot(anchor[0] - self._prev_anchor_xy[0], anchor[1] - self._prev_anchor_xy[1])
        self._prev_anchor_xy = anchor
        return disp > 0.06

    def process_frame(self, frame: Any, draw: bool = True) -> PostureMonitorResult:
        """Processes an incoming BGR video frame through the complete pipeline."""
        now = time.time()

        # 1. Pose Landmark Extraction (without drawing yet so we can color-code by joint status)
        annotated_frame, has_pose, landmarks = self.pose_detector.process_frame(frame, draw=False)
        world_lms = getattr(self.pose_detector, "last_world_landmarks", {}) or {}

        # 2. Package into PoseFrameLandmarks
        h, w = frame.shape[:2]
        frame_lms = PoseFrameLandmarks(
            landmarks=landmarks,
            frame_width=w,
            frame_height=h,
            world_landmarks=world_lms,
        )

        # 3. Geometric & 3D Feature Extraction
        features = self.feature_extractor.extract(frame_lms)

        if not has_pose or not features.is_valid:
            return PostureMonitorResult(
                timestamp=now,
                raw_class="UNKNOWN",
                smoothed_class="UNKNOWN",
                confidence=0.0,
                probabilities={"GOOD": 0.0, "WARNING": 0.0, "POOR": 0.0},
                is_uncertain=True,
                primary_category="UNKNOWN",
                explanations=["Searching for user in camera frame..."],
                joint_statuses={"neck": "UNKNOWN", "shoulder": "UNKNOWN", "torso": "UNKNOWN", "arm": "UNKNOWN"},
                features=features,
                annotated_frame=annotated_frame if draw else frame,
            )

        # Handle active calibration capture if triggered
        if self.is_calibrating or self._calibration_samples:
            self._update_calibration(features)

        # 4. Machine Learning Inference
        raw_class, prob_dict, _ = self.ml_inference.predict(features)

        # 5. Motion gating + Temporal Smoothing
        if not self._is_rapid_motion(landmarks):
            self.smoother.add_prediction(raw_class, prob_dict)
        smoothed_class, confidence, avg_probs, is_uncertain = self.smoother.get_smoothed_result()
        if smoothed_class == "UNKNOWN":
            smoothed_class = raw_class
            avg_probs = prob_dict
            confidence = prob_dict.get(raw_class, 0.5)
            is_uncertain = True

        # 6. Biomechanical Rule Engine Evaluation for Explainability
        rule_res: RuleEvaluationResult = self.rule_engine.evaluate(features)

        joint_statuses = {
            "neck": rule_res.neck_status.value,
            "shoulder": rule_res.shoulder_status.value,
            "torso": rule_res.torso_status.value,
            "arm": rule_res.arm_status.value,
        }

        if draw:
            self.pose_detector.draw_custom_skeleton(
                annotated_frame, landmarks, joint_statuses=joint_statuses
            )

        return PostureMonitorResult(
            timestamp=now,
            raw_class=raw_class,
            smoothed_class=smoothed_class,
            confidence=confidence,
            probabilities=avg_probs,
            is_uncertain=is_uncertain,
            primary_category=rule_res.primary_category.value,
            explanations=rule_res.explanations,
            joint_statuses=joint_statuses,
            features=features,
            annotated_frame=annotated_frame if draw else frame,
        )

    def reset_smoothing(self) -> None:
        """Resets temporal smoothing history."""
        self.smoother.reset()

    def close(self) -> None:
        """Releases underlying resources."""
        if hasattr(self.pose_detector, "close"):
            self.pose_detector.close()
