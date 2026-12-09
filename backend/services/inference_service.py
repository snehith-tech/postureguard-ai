"""PostureGuard - Backend Inference & RSI Analytics Service
Coordinates FeatureExtractor, MLPostureInference, PostureRuleEngine, per-session
TemporalSmoother, RSIRiskAssessment, and SQLite persistence.
"""

import os
import sys
import time
from typing import Any, Dict, Optional

# Ensure computer_vision, ml, and backend paths are accessible
_services_dir = os.path.abspath(os.path.dirname(__file__))
_backend_dir = os.path.abspath(os.path.join(_services_dir, ".."))
_root_dir = os.path.abspath(os.path.join(_backend_dir, ".."))
_cv_dir = os.path.join(_root_dir, "computer_vision")

for p in [_root_dir, _cv_dir, _backend_dir]:
    if p not in sys.path:
        sys.path.insert(0, p)

from database.db import PostureDatabase
from features import FeatureExtractor, PostureFeatures
from landmarks import PoseFrameLandmarks
from models.posture_models import compute_rsi_risk
from posture_monitor import MLPostureInference, TemporalSmoother
from posture_rules import PostureRuleEngine, RuleEvaluationResult


class BackendInferenceService:
    """Stateful & stateless posture inference, temporal smoothing, and RSI risk service."""

    def __init__(self, db_path: Optional[str] = None, window_size: int = 10):
        model_path = os.path.join(_root_dir, "ml/models/posture_model.joblib")
        preprocessor_path = os.path.join(_root_dir, "ml/models/preprocessor.joblib")

        self.feature_extractor = FeatureExtractor(min_visibility=0.5)
        self.ml_inference = MLPostureInference(model_path=model_path, preprocessor_path=preprocessor_path)
        self.rule_engine = PostureRuleEngine()
        self.database = PostureDatabase(db_path=db_path)
        self.window_size = window_size

        # Per-session temporal smoothers and sustained poor-posture counters
        self._smoothers: Dict[str, TemporalSmoother] = {}
        self._poor_streaks: Dict[str, int] = {}
        self._latest_result: Optional[Dict[str, Any]] = None

    def _get_smoother(self, session_id: str) -> TemporalSmoother:
        if session_id not in self._smoothers:
            self._smoothers[session_id] = TemporalSmoother(window_size=self.window_size)
        return self._smoothers[session_id]

    def analyze_features(self, feature_dict: Dict[str, Any], persist: bool = True) -> Dict[str, Any]:
        """Analyzes biometric posture features (legacy 9 or extended 18), applies smoothing, computes RSI risk, and logs to DB."""
        session_id = str(feature_dict.get("session_id", "default_session"))
        features = PostureFeatures(
            neck_inclination_deg=float(feature_dict.get("neck_inclination_deg", 0.0)),
            shoulder_tilt_deg=float(feature_dict.get("shoulder_tilt_deg", 0.0)),
            torso_inclination_deg=float(feature_dict.get("torso_inclination_deg", 0.0)),
            torso_lateral_lean=float(feature_dict.get("torso_lateral_lean", 0.0)),
            left_elbow_angle_deg=float(feature_dict.get("left_elbow_angle_deg", 90.0)),
            right_elbow_angle_deg=float(feature_dict.get("right_elbow_angle_deg", 90.0)),
            shoulder_width_norm=float(feature_dict.get("shoulder_width_norm", 0.30)),
            head_shoulder_ratio=float(feature_dict.get("head_shoulder_ratio", 0.55)),
            body_asymmetry_score=float(feature_dict.get("body_asymmetry_score", 0.0)),
            is_valid=bool(feature_dict.get("is_valid", True)),
            missing_landmarks=list(feature_dict.get("missing_landmarks", [])),
            neck_forward_pitch_deg=float(feature_dict.get("neck_forward_pitch_deg", 0.0)),
            head_depth_ratio=float(feature_dict.get("head_depth_ratio", 0.0)),
            head_scale_ratio=float(feature_dict.get("head_scale_ratio", 0.25)),
            nose_shoulder_vertical_ratio=float(feature_dict.get("nose_shoulder_vertical_ratio", 0.50)),
            hips_visible=float(feature_dict.get("hips_visible", 1.0)),
            arms_visible=float(feature_dict.get("arms_visible", 1.0)),
            delta_neck_pitch_deg=float(feature_dict.get("delta_neck_pitch_deg", 0.0)),
            delta_head_shoulder_ratio=float(feature_dict.get("delta_head_shoulder_ratio", 0.0)),
            delta_shoulder_tilt_deg=float(feature_dict.get("delta_shoulder_tilt_deg", 0.0)),
        )
        return self._evaluate_posture_features(features, session_id=session_id, persist=persist)

    def analyze_landmarks(
        self,
        landmarks_dict: Dict[str, Dict[str, float]],
        frame_width: int = 640,
        frame_height: int = 480,
        session_id: str = "default_session",
        persist: bool = True,
    ) -> Dict[str, Any]:
        """Extracts 9 geometric features from raw landmarks and executes full posture + RSI analysis."""
        frame_lms = PoseFrameLandmarks.from_dict(
            landmarks_dict,
            frame_width=frame_width,
            frame_height=frame_height,
        )
        features = self.feature_extractor.extract(frame_lms)
        return self._evaluate_posture_features(features, session_id=session_id, persist=persist)

    def _evaluate_posture_features(
        self,
        features: PostureFeatures,
        session_id: str = "default_session",
        persist: bool = True,
    ) -> Dict[str, Any]:
        now = time.time()

        # 1. ML Prediction
        raw_class, prob_dict, raw_conf = self.ml_inference.predict(features)

        # 2. Per-Session Temporal Smoothing
        smoother = self._get_smoother(session_id)
        if features.is_valid:
            smoother.add_prediction(raw_class, prob_dict)
            smoothed_class, confidence, avg_probs, is_uncertain = smoother.get_smoothed_result()
        else:
            smoothed_class = "UNKNOWN"
            confidence = 0.0
            avg_probs = {"GOOD": 0.0, "WARNING": 0.0, "POOR": 0.0}
            is_uncertain = True

        # Track sustained poor posture frames for cumulative RSI risk
        if smoothed_class == "POOR":
            self._poor_streaks[session_id] = self._poor_streaks.get(session_id, 0) + 1
        elif smoothed_class == "GOOD":
            self._poor_streaks[session_id] = 0

        # 3. Explainable Biomechanical Rule Engine
        rule_res: RuleEvaluationResult = self.rule_engine.evaluate(features)
        joint_statuses = {
            "neck": rule_res.neck_status.value,
            "shoulder": rule_res.shoulder_status.value,
            "torso": rule_res.torso_status.value,
            "arm": rule_res.arm_status.value,
        }

        # 4. Cumulative RSI Risk Assessment (incorporate 3D forward neck pitch for front-camera accuracy)
        effective_neck_deg = max(features.neck_inclination_deg, features.neck_forward_pitch_deg)
        rsi = compute_rsi_risk(
            neck_deg=effective_neck_deg,
            shoulder_tilt_deg=features.shoulder_tilt_deg,
            torso_deg=features.torso_inclination_deg,
            lateral_lean=features.torso_lateral_lean,
            left_elbow_deg=features.left_elbow_angle_deg,
            right_elbow_deg=features.right_elbow_angle_deg,
            asymmetry_score=features.body_asymmetry_score,
            sustained_poor_frames=self._poor_streaks.get(session_id, 0),
        )

        response = {
            "timestamp": now,
            "session_id": session_id,
            "raw_class": raw_class,
            "smoothed_class": smoothed_class,
            "confidence": round(confidence, 4),
            "probabilities": {k: round(v, 4) for k, v in avg_probs.items()},
            "is_uncertain": is_uncertain,
            "primary_category": rule_res.primary_category.value,
            "explanations": rule_res.explanations,
            "joint_statuses": joint_statuses,
            "features": features.to_dict(),
            "rsi_assessment": rsi.to_dict(),
        }

        self._latest_result = response
        if persist and features.is_valid:
            self.database.log_telemetry(session_id=session_id, analysis=response)

        return response

    def get_latest_analysis(self) -> Dict[str, Any]:
        """Returns the most recent posture analysis packet (e.g. streamed from PC webcam) for mobile polling."""
        if self._latest_result is not None:
            return self._latest_result
        return self.analyze_features(
            {
                "session_id": "default_session",
                "neck_inclination_deg": 7.5,
                "shoulder_tilt_deg": 1.2,
                "torso_inclination_deg": 3.8,
                "torso_lateral_lean": 0.01,
                "left_elbow_angle_deg": 93.0,
                "right_elbow_angle_deg": 92.0,
                "shoulder_width_norm": 0.29,
                "head_shoulder_ratio": 0.57,
                "body_asymmetry_score": 0.04,
            },
            persist=False,
        )

    def reset_session(self, session_id: str = "default_session") -> Dict[str, Any]:
        """Resets temporal smoothing buffer and poor-posture streak for a session."""
        if session_id in self._smoothers:
            self._smoothers[session_id].reset()
        self._poor_streaks[session_id] = 0
        return {"status": "reset", "session_id": session_id}

    def get_analytics(self, session_id: Optional[str] = None, limit: int = 50) -> Dict[str, Any]:
        """Returns aggregated compliance and RSI risk telemetry from SQLite."""
        return self.database.get_analytics_summary(session_id=session_id, limit=limit)

    def is_model_loaded(self) -> bool:
        return self.ml_inference.is_loaded
