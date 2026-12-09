"""PostureGuard - Explainable Posture Rule Engine
Implements transparent, configurable rule-based classification into GOOD, WARNING,
and POOR states with specific ergonomic anomaly categories and human-readable explanations.

Engineering Note: All rules and thresholds represent prototype engineering heuristics
designed for ergonomic awareness and are not medical diagnoses.
"""

from dataclasses import asdict, dataclass, field
from enum import Enum
import json
import os
from typing import Any, Dict, List, Optional, Tuple
from features import PostureFeatures


class PostureState(str, Enum):
    GOOD = "GOOD"
    WARNING = "WARNING"
    POOR = "POOR"
    UNKNOWN = "UNKNOWN"


class PostureCategory(str, Enum):
    GOOD_POSTURE = "GOOD_POSTURE"
    FORWARD_HEAD = "FORWARD_HEAD"
    ROUNDED_SHOULDERS = "ROUNDED_SHOULDERS"
    SLOUCHING = "SLOUCHING"
    LEANING_LEFT = "LEANING_LEFT"
    LEANING_RIGHT = "LEANING_RIGHT"
    ARM_POSITION_RISK = "ARM_POSITION_RISK"
    UNKNOWN = "UNKNOWN"


@dataclass
class RuleConfig:
    """Configurable prototype thresholds for the rule engine."""

    neck_warning_deg: float = 15.0
    neck_poor_deg: float = 25.0
    neck_forward_pitch_warning_deg: float = 15.0
    neck_forward_pitch_poor_deg: float = 25.0
    shoulder_tilt_warning_deg: float = 5.0
    shoulder_tilt_poor_deg: float = 10.0
    torso_inclination_warning_deg: float = 12.0
    torso_inclination_poor_deg: float = 22.0
    torso_lateral_lean_threshold: float = 0.045
    head_shoulder_ratio_warning: float = 0.36
    head_shoulder_ratio_poor: float = 0.28
    head_drop_delta_warning: float = -0.07
    head_drop_delta_poor: float = -0.13
    elbow_min_angle_deg: float = 70.0
    elbow_max_angle_deg: float = 135.0
    asymmetry_warning_score: float = 0.25
    asymmetry_poor_score: float = 0.45

    @classmethod
    def from_json(cls, json_path: str) -> "RuleConfig":
        """Loads configuration from a JSON file, falling back to defaults if file missing."""
        if not os.path.exists(json_path):
            return cls()

        try:
            with open(json_path, "r", encoding="utf-8") as f:
                data = json.load(f)
            # Filter out non-attribute keys like 'description'
            valid_keys = cls.__dataclass_fields__.keys()
            filtered = {k: float(v) for k, v in data.items() if k in valid_keys}
            return cls(**filtered)
        except Exception as e:
            print(f"[WARNING] Failed to load {json_path}: {e}. Using default thresholds.")
            return cls()

    def to_dict(self) -> Dict[str, Any]:
        return asdict(self)


@dataclass
class RuleEvaluationResult:
    """Comprehensive, explainable output from the posture rule engine."""

    overall_state: PostureState
    primary_category: PostureCategory
    neck_status: PostureState
    shoulder_status: PostureState
    torso_status: PostureState
    arm_status: PostureState
    explanations: List[str]
    features: Optional[PostureFeatures] = None

    def to_dict(self) -> Dict[str, Any]:
        return {
            "overall_state": self.overall_state.value,
            "primary_category": self.primary_category.value,
            "neck_status": self.neck_status.value,
            "shoulder_status": self.shoulder_status.value,
            "torso_status": self.torso_status.value,
            "arm_status": self.arm_status.value,
            "explanations": self.explanations,
            "features": self.features.to_dict() if self.features else None,
        }


class PostureRuleEngine:
    """Rule-based posture classifier providing transparent reasoning."""

    def __init__(self, config: Optional[RuleConfig] = None):
        if config is None:
            # Check for standard config file in module directory
            default_cfg_path = os.path.join(os.path.dirname(__file__), "posture_config.json")
            self.config = RuleConfig.from_json(default_cfg_path)
        else:
            self.config = config

    def evaluate(self, features: PostureFeatures) -> RuleEvaluationResult:
        """Evaluates biometric features against configurable ergonomic rules."""
        if not features.is_valid:
            missing_str = ", ".join(features.missing_landmarks)
            return RuleEvaluationResult(
                overall_state=PostureState.UNKNOWN,
                primary_category=PostureCategory.UNKNOWN,
                neck_status=PostureState.UNKNOWN,
                shoulder_status=PostureState.UNKNOWN,
                torso_status=PostureState.UNKNOWN,
                arm_status=PostureState.UNKNOWN,
                explanations=[f"Posture cannot be assessed: missing key landmark(s): {missing_str}"],
                features=features,
            )

        explanations: List[str] = []
        identified_issues: List[Tuple[PostureState, PostureCategory, str]] = []

        # 1. Neck Rule Evaluation (2D Lateral Tilt + 3D Forward Head Pitch / Calibrated Delta)
        neck_status = PostureState.GOOD
        if features.has_calibration:
            # When calibrated to user's laptop angle, use 2D tilt + calibrated 3D pitch delta
            if features.neck_inclination_deg >= self.config.neck_poor_deg or features.delta_neck_pitch_deg >= 18.0:
                neck_status = PostureState.POOR
                val = max(features.neck_inclination_deg, features.neck_forward_pitch_deg)
                msg = f"Severe forward/tilted head posture ({val:.1f}°, +{features.delta_neck_pitch_deg:.1f}° from baseline)"
                explanations.append(msg)
                identified_issues.append((PostureState.POOR, PostureCategory.FORWARD_HEAD, msg))
            elif features.neck_inclination_deg >= self.config.neck_warning_deg or features.delta_neck_pitch_deg >= 8.0:
                neck_status = PostureState.WARNING
                val = max(features.neck_inclination_deg, features.neck_forward_pitch_deg)
                msg = f"Moderate forward/tilted head posture ({val:.1f}°, +{features.delta_neck_pitch_deg:.1f}° from baseline)"
                explanations.append(msg)
                identified_issues.append((PostureState.WARNING, PostureCategory.FORWARD_HEAD, msg))
        else:
            effective_neck = max(features.neck_inclination_deg, features.neck_forward_pitch_deg)
            is_3d_driven = features.neck_forward_pitch_deg > features.neck_inclination_deg
            neck_label = "forward neck pitch" if is_3d_driven else "neck inclination"
            warn_thr = self.config.neck_forward_pitch_warning_deg if is_3d_driven else self.config.neck_warning_deg
            poor_thr = self.config.neck_forward_pitch_poor_deg if is_3d_driven else self.config.neck_poor_deg

            if effective_neck >= poor_thr or features.delta_neck_pitch_deg >= 18.0:
                neck_status = PostureState.POOR
                msg = (
                    f"Severe {neck_label} ({effective_neck:.1f}°) "
                    f"exceeds poor threshold ({poor_thr:.1f}°)"
                )
                explanations.append(msg)
                identified_issues.append((PostureState.POOR, PostureCategory.FORWARD_HEAD, msg))
            elif effective_neck >= warn_thr or features.delta_neck_pitch_deg >= 8.0:
                neck_status = PostureState.WARNING
                msg = (
                    f"Moderate {neck_label} ({effective_neck:.1f}°) "
                    f"exceeds warning threshold ({warn_thr:.1f}°)"
                )
                explanations.append(msg)
                identified_issues.append((PostureState.WARNING, PostureCategory.FORWARD_HEAD, msg))

        # 2. Shoulder Rule Evaluation (Tilt & Asymmetry)
        shoulder_status = PostureState.GOOD
        if features.shoulder_tilt_deg >= self.config.shoulder_tilt_poor_deg:
            shoulder_status = PostureState.POOR
            msg = (
                f"Significant shoulder tilt ({features.shoulder_tilt_deg:.1f}°) "
                f"exceeds poor threshold ({self.config.shoulder_tilt_poor_deg:.1f}°)"
            )
            explanations.append(msg)
            identified_issues.append((PostureState.POOR, PostureCategory.ROUNDED_SHOULDERS, msg))
        elif features.shoulder_tilt_deg >= self.config.shoulder_tilt_warning_deg:
            shoulder_status = PostureState.WARNING
            msg = (
                f"Mild shoulder tilt ({features.shoulder_tilt_deg:.1f}°) "
                f"exceeds warning threshold ({self.config.shoulder_tilt_warning_deg:.1f}°)"
            )
            explanations.append(msg)
            identified_issues.append((PostureState.WARNING, PostureCategory.ROUNDED_SHOULDERS, msg))

        # 3. Torso Rule Evaluation (Slouching, Head Drop & Lateral Lean)
        torso_status = PostureState.GOOD
        if (
            features.torso_inclination_deg >= self.config.torso_inclination_poor_deg
            or features.head_shoulder_ratio <= self.config.head_shoulder_ratio_poor
            or features.delta_head_shoulder_ratio <= self.config.head_drop_delta_poor
        ):
            torso_status = PostureState.POOR
            msg = (
                f"Upper body slouching detected (torso: {features.torso_inclination_deg:.1f}°, "
                f"compression ratio: {features.head_shoulder_ratio:.2f})"
            )
            explanations.append(msg)
            identified_issues.append((PostureState.POOR, PostureCategory.SLOUCHING, msg))
        elif (
            features.torso_inclination_deg >= self.config.torso_inclination_warning_deg
            or features.head_shoulder_ratio <= self.config.head_shoulder_ratio_warning
            or features.delta_head_shoulder_ratio <= self.config.head_drop_delta_warning
        ):
            torso_status = PostureState.WARNING
            msg = (
                f"Mild upper body slouch detected (torso: {features.torso_inclination_deg:.1f}°, "
                f"compression ratio: {features.head_shoulder_ratio:.2f})"
            )
            explanations.append(msg)
            identified_issues.append((PostureState.WARNING, PostureCategory.SLOUCHING, msg))

        # Lateral leaning check
        if features.torso_lateral_lean >= self.config.torso_lateral_lean_threshold:
            lean_cat = PostureCategory.LEANING_LEFT if features.shoulder_tilt_deg > 0 else PostureCategory.LEANING_RIGHT
            msg = f"Lateral torso lean detected (offset: {features.torso_lateral_lean:.3f})"
            explanations.append(msg)
            if torso_status == PostureState.GOOD:
                torso_status = PostureState.WARNING
            identified_issues.append((PostureState.WARNING, lean_cat, msg))

        # 4. Arm & Elbow Rule Evaluation
        arm_status = PostureState.GOOD
        left_arm_awkward = (
            features.left_elbow_angle_deg < self.config.elbow_min_angle_deg
            or features.left_elbow_angle_deg > self.config.elbow_max_angle_deg
        )
        right_arm_awkward = (
            features.right_elbow_angle_deg < self.config.elbow_min_angle_deg
            or features.right_elbow_angle_deg > self.config.elbow_max_angle_deg
        )

        if left_arm_awkward and right_arm_awkward:
            arm_status = PostureState.WARNING
            msg = (
                f"Both elbow angles ({features.left_elbow_angle_deg:.1f}°, {features.right_elbow_angle_deg:.1f}°) "
                f"deviate from neutral ergonomic span ({self.config.elbow_min_angle_deg:.0f}°–{self.config.elbow_max_angle_deg:.0f}°)"
            )
            explanations.append(msg)
            identified_issues.append((PostureState.WARNING, PostureCategory.ARM_POSITION_RISK, msg))
        elif left_arm_awkward or right_arm_awkward:
            angle = features.left_elbow_angle_deg if left_arm_awkward else features.right_elbow_angle_deg
            side = "Left" if left_arm_awkward else "Right"
            arm_status = PostureState.WARNING
            msg = f"{side} arm angle ({angle:.1f}°) is outside neutral span ({self.config.elbow_min_angle_deg:.0f}°–{self.config.elbow_max_angle_deg:.0f}°)"
            explanations.append(msg)
            identified_issues.append((PostureState.WARNING, PostureCategory.ARM_POSITION_RISK, msg))

        # 5. Composite Overall State Determination
        statuses = [neck_status, shoulder_status, torso_status, arm_status]
        if any(s == PostureState.POOR for s in statuses):
            overall_state = PostureState.POOR
        elif any(s == PostureState.WARNING for s in statuses):
            overall_state = PostureState.WARNING
        else:
            overall_state = PostureState.GOOD
            explanations.append("All posture indicators within neutral ergonomic thresholds.")

        # Determine primary category
        if overall_state == PostureState.GOOD:
            primary_category = PostureCategory.GOOD_POSTURE
        else:
            # Sort by severity (POOR before WARNING)
            poor_issues = [issue for issue in identified_issues if issue[0] == PostureState.POOR]
            if poor_issues:
                primary_category = poor_issues[0][1]
            elif identified_issues:
                primary_category = identified_issues[0][1]
            else:
                primary_category = PostureCategory.GOOD_POSTURE

        return RuleEvaluationResult(
            overall_state=overall_state,
            primary_category=primary_category,
            neck_status=neck_status,
            shoulder_status=shoulder_status,
            torso_status=torso_status,
            arm_status=arm_status,
            explanations=explanations,
            features=features,
        )
