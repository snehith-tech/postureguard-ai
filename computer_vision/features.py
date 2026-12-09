"""PostureGuard - Ergonomic Feature Extraction Module
Extracts mathematical biometric features from normalized and 3D world landmarks for
computer-vision based sitting posture and RSI risk monitoring.

Note: All thresholds in this prototype are engineering and experimental baselines,
not clinically certified medical diagnostic criteria.
"""

from dataclasses import asdict, dataclass
import json
import math
import os
from typing import Any, Dict, List, Optional, Tuple
from angles import (
    calculate_angle_2d,
    calculate_distance_2d,
    calculate_distance_3d,
    calculate_horizontal_angle,
    calculate_sagittal_pitch_deg,
    calculate_vertical_angle,
)
from landmarks import PoseFrameLandmarks


@dataclass
class CalibrationBaseline:
    """Personal upright baseline captured at the user's laptop desk."""

    neck_inclination_deg: float = 0.0
    neck_forward_pitch_deg: float = 0.0
    head_shoulder_ratio: float = 0.45
    shoulder_tilt_deg: float = 0.0
    head_scale_ratio: float = 0.28
    nose_shoulder_vertical_ratio: float = 0.50

    def save(self, path: str) -> None:
        parent = os.path.dirname(path)
        if parent:
            os.makedirs(parent, exist_ok=True)
        with open(path, "w", encoding="utf-8") as f:
            json.dump(asdict(self), f, indent=2)

    @classmethod
    def load(cls, path: str) -> Optional["CalibrationBaseline"]:
        if not os.path.exists(path):
            return None
        try:
            with open(path, "r", encoding="utf-8") as f:
                data = json.load(f)
            valid = cls.__dataclass_fields__.keys()
            filtered = {k: float(v) for k, v in data.items() if k in valid}
            return cls(**filtered)
        except Exception:
            return None


@dataclass
class PostureFeatures:
    """Extracted posture biometric features for a single frame.

    Includes the 9 legacy geometric features plus 9 laptop-focused 3D depth,
    head-scale, occlusion-visibility, and baseline-calibration features.
    """

    neck_inclination_deg: float
    shoulder_tilt_deg: float
    torso_inclination_deg: float
    torso_lateral_lean: float
    left_elbow_angle_deg: float
    right_elbow_angle_deg: float
    shoulder_width_norm: float
    head_shoulder_ratio: float
    body_asymmetry_score: float
    is_valid: bool
    missing_landmarks: List[str]
    neck_forward_pitch_deg: float = 0.0
    head_depth_ratio: float = 0.0
    head_scale_ratio: float = 0.25
    nose_shoulder_vertical_ratio: float = 0.50
    hips_visible: float = 1.0
    arms_visible: float = 1.0
    delta_neck_pitch_deg: float = 0.0
    delta_head_shoulder_ratio: float = 0.0
    delta_shoulder_tilt_deg: float = 0.0
    has_calibration: bool = False

    def to_dict(self) -> Dict[str, Any]:
        """Converts features to a dictionary suitable for JSON serialization and APIs."""
        return {
            "neck_inclination_deg": round(self.neck_inclination_deg, 2),
            "shoulder_tilt_deg": round(self.shoulder_tilt_deg, 2),
            "torso_inclination_deg": round(self.torso_inclination_deg, 2),
            "torso_lateral_lean": round(self.torso_lateral_lean, 4),
            "left_elbow_angle_deg": round(self.left_elbow_angle_deg, 2),
            "right_elbow_angle_deg": round(self.right_elbow_angle_deg, 2),
            "shoulder_width_norm": round(self.shoulder_width_norm, 4),
            "head_shoulder_ratio": round(self.head_shoulder_ratio, 4),
            "body_asymmetry_score": round(self.body_asymmetry_score, 4),
            "neck_forward_pitch_deg": round(self.neck_forward_pitch_deg, 2),
            "head_depth_ratio": round(self.head_depth_ratio, 4),
            "head_scale_ratio": round(self.head_scale_ratio, 4),
            "nose_shoulder_vertical_ratio": round(self.nose_shoulder_vertical_ratio, 4),
            "hips_visible": round(self.hips_visible, 1),
            "arms_visible": round(self.arms_visible, 1),
            "delta_neck_pitch_deg": round(self.delta_neck_pitch_deg, 2),
            "delta_head_shoulder_ratio": round(self.delta_head_shoulder_ratio, 4),
            "delta_shoulder_tilt_deg": round(self.delta_shoulder_tilt_deg, 2),
            "is_valid": self.is_valid,
            "missing_landmarks": self.missing_landmarks,
        }

    def to_ml_vector(self) -> List[float]:
        """Returns the core 9-feature numerical vector."""
        return [
            self.neck_inclination_deg,
            self.shoulder_tilt_deg,
            self.torso_inclination_deg,
            self.torso_lateral_lean,
            self.left_elbow_angle_deg,
            self.right_elbow_angle_deg,
            self.shoulder_width_norm,
            self.head_shoulder_ratio,
            self.body_asymmetry_score,
        ]

    def to_extended_ml_vector(self) -> List[float]:
        """Returns the full 18-feature laptop-optimized numerical vector."""
        return self.to_ml_vector() + [
            self.neck_forward_pitch_deg,
            self.head_depth_ratio,
            self.head_scale_ratio,
            self.nose_shoulder_vertical_ratio,
            self.hips_visible,
            self.arms_visible,
            self.delta_neck_pitch_deg,
            self.delta_head_shoulder_ratio,
            self.delta_shoulder_tilt_deg,
        ]

    def to_vector(self, feature_names: Optional[List[str]] = None) -> List[float]:
        """Returns feature vector matching an arbitrary ordered list of feature names."""
        if not feature_names or len(feature_names) == 9:
            return self.to_ml_vector()
        if feature_names == self.extended_feature_names():
            return self.to_extended_ml_vector()
        mapping = self.to_dict()
        return [float(mapping.get(name, 0.0)) for name in feature_names]

    @staticmethod
    def feature_names() -> List[str]:
        """Returns legacy 9 column header names."""
        return [
            "neck_inclination_deg",
            "shoulder_tilt_deg",
            "torso_inclination_deg",
            "torso_lateral_lean",
            "left_elbow_angle_deg",
            "right_elbow_angle_deg",
            "shoulder_width_norm",
            "head_shoulder_ratio",
            "body_asymmetry_score",
        ]

    @staticmethod
    def extended_feature_names() -> List[str]:
        """Returns full 18 column header names for the v2 laptop CV model."""
        return PostureFeatures.feature_names() + [
            "neck_forward_pitch_deg",
            "head_depth_ratio",
            "head_scale_ratio",
            "nose_shoulder_vertical_ratio",
            "hips_visible",
            "arms_visible",
            "delta_neck_pitch_deg",
            "delta_head_shoulder_ratio",
            "delta_shoulder_tilt_deg",
        ]


class FeatureExtractor:
    """Extracts ergonomic features from PoseFrameLandmarks.

    Attributes:
        min_visibility: Minimum confidence threshold required to trust a landmark point.
        baseline: Optional personal neutral CalibrationBaseline for delta features.
    """

    def __init__(
        self,
        min_visibility: float = 0.5,
        baseline: Optional[CalibrationBaseline] = None,
    ):
        self.min_visibility = min_visibility
        self.baseline = baseline

    def set_baseline(self, baseline: Optional[CalibrationBaseline]) -> None:
        self.baseline = baseline

    def extract(self, frame_lms: PoseFrameLandmarks) -> PostureFeatures:
        """Extracts all posture metrics from the provided frame landmarks.

        Enforces safety rule: never calculates angles from missing or low-confidence points.
        Applies aspect-ratio correction using frame_width / frame_height.
        """
        missing = []
        required_core = ["left_shoulder", "right_shoulder", "nose"]
        for req in required_core:
            if not frame_lms.get_reliable(req, self.min_visibility):
                missing.append(req)

        if missing:
            return PostureFeatures(
                neck_inclination_deg=0.0,
                shoulder_tilt_deg=0.0,
                torso_inclination_deg=0.0,
                torso_lateral_lean=0.0,
                left_elbow_angle_deg=0.0,
                right_elbow_angle_deg=0.0,
                shoulder_width_norm=0.0,
                head_shoulder_ratio=0.0,
                body_asymmetry_score=0.0,
                is_valid=False,
                missing_landmarks=missing,
            )

        aspect = float(frame_lms.frame_width) / max(1.0, float(frame_lms.frame_height))

        l_sh = frame_lms.get_reliable("left_shoulder", self.min_visibility)
        r_sh = frame_lms.get_reliable("right_shoulder", self.min_visibility)
        nose = frame_lms.get_reliable("nose", self.min_visibility)
        l_ear = frame_lms.get_reliable("left_ear", self.min_visibility)
        r_ear = frame_lms.get_reliable("right_ear", self.min_visibility)
        l_eye = frame_lms.get_reliable("left_eye", self.min_visibility)
        r_eye = frame_lms.get_reliable("right_eye", self.min_visibility)

        # 1. Aspect-corrected Shoulder geometry
        shoulder_center = ((l_sh.x + r_sh.x) / 2.0, (l_sh.y + r_sh.y) / 2.0)
        shoulder_width = calculate_distance_2d(
            (l_sh.x, l_sh.y), (r_sh.x, r_sh.y), aspect_ratio=aspect
        )
        shoulder_tilt = calculate_horizontal_angle(
            (l_sh.x, l_sh.y), (r_sh.x, r_sh.y), aspect_ratio=aspect
        )

        # 2. 2D Neck & Head inclination
        if l_ear and r_ear:
            head_point = ((l_ear.x + r_ear.x) / 2.0, (l_ear.y + r_ear.y) / 2.0)
        else:
            head_point = (nose.x, nose.y)

        neck_inclination = calculate_vertical_angle(
            head_point, shoulder_center, aspect_ratio=aspect
        )

        head_vertical_dist = max(0.001, shoulder_center[1] - head_point[1])
        head_shoulder_ratio = head_vertical_dist / max(0.01, shoulder_width)

        nose_vertical_dist = max(0.001, shoulder_center[1] - nose.y)
        nose_shoulder_vertical_ratio = nose_vertical_dist / max(0.01, shoulder_width)

        # Head scale ratio (eye-span or scaled ear-span vs shoulder width)
        if l_eye and r_eye:
            eye_span = calculate_distance_2d(
                (l_eye.x, l_eye.y), (r_eye.x, r_eye.y), aspect_ratio=aspect
            )
            head_scale_ratio = eye_span / max(0.01, shoulder_width)
        elif l_ear and r_ear:
            ear_span = calculate_distance_2d(
                (l_ear.x, l_ear.y), (r_ear.x, r_ear.y), aspect_ratio=aspect
            )
            head_scale_ratio = (ear_span * 0.45) / max(0.01, shoulder_width)
        else:
            head_scale_ratio = 0.25

        # 3. 3D Forward-Head Depth & Sagittal Pitch (essential for front-facing laptop webcams)
        neck_forward_pitch_deg, head_depth_ratio = self._compute_3d_neck_metrics(
            frame_lms=frame_lms,
            aspect=aspect,
            shoulder_width_2d=shoulder_width,
            shoulder_center_2d=shoulder_center,
            head_point_2d=head_point,
            l_sh=l_sh,
            r_sh=r_sh,
            l_ear=l_ear,
            r_ear=r_ear,
            nose=nose,
        )

        # 4. Torso & Spine inclination (with explicit hips_visible flag)
        l_hip = frame_lms.get_reliable("left_hip", self.min_visibility)
        r_hip = frame_lms.get_reliable("right_hip", self.min_visibility)

        if l_hip and r_hip:
            hips_visible = 1.0
            hip_center = ((l_hip.x + r_hip.x) / 2.0, (l_hip.y + r_hip.y) / 2.0)
            torso_inclination = calculate_vertical_angle(
                shoulder_center, hip_center, aspect_ratio=aspect
            )
            torso_lateral_lean = abs(shoulder_center[0] - hip_center[0]) * aspect
        else:
            hips_visible = 0.0
            torso_inclination = 0.0
            torso_lateral_lean = 0.0

        # 5. Elbow angles (with explicit arms_visible flag)
        l_el = frame_lms.get_reliable("left_elbow", self.min_visibility)
        l_wr = frame_lms.get_reliable("left_wrist", self.min_visibility)
        if l_el and l_wr:
            left_elbow_angle = calculate_angle_2d(
                (l_sh.x, l_sh.y), (l_el.x, l_el.y), (l_wr.x, l_wr.y), aspect_ratio=aspect
            )
            left_arm_ok = True
        else:
            left_elbow_angle = 90.0
            left_arm_ok = False

        r_el = frame_lms.get_reliable("right_elbow", self.min_visibility)
        r_wr = frame_lms.get_reliable("right_wrist", self.min_visibility)
        if r_el and r_wr:
            right_elbow_angle = calculate_angle_2d(
                (r_sh.x, r_sh.y), (r_el.x, r_el.y), (r_wr.x, r_wr.y), aspect_ratio=aspect
            )
            right_arm_ok = True
        else:
            right_elbow_angle = 90.0
            right_arm_ok = False

        arms_visible = 1.0 if (left_arm_ok or right_arm_ok) else 0.0

        # 6. Body Asymmetry Score
        shoulder_height_diff = abs(l_sh.y - r_sh.y) / max(0.01, shoulder_width)
        elbow_angle_diff = abs(left_elbow_angle - right_elbow_angle) / 180.0
        asymmetry_score = min(1.0, (shoulder_height_diff * 0.7) + (elbow_angle_diff * 0.3))

        # 7. Baseline Calibration Deltas
        if self.baseline is not None:
            delta_neck_pitch = neck_forward_pitch_deg - self.baseline.neck_forward_pitch_deg
            delta_head_ratio = head_shoulder_ratio - self.baseline.head_shoulder_ratio
            delta_shoulder_tilt = shoulder_tilt - self.baseline.shoulder_tilt_deg
        else:
            delta_neck_pitch = 0.0
            delta_head_ratio = 0.0
            delta_shoulder_tilt = 0.0

        return PostureFeatures(
            neck_inclination_deg=neck_inclination,
            shoulder_tilt_deg=shoulder_tilt,
            torso_inclination_deg=torso_inclination,
            torso_lateral_lean=torso_lateral_lean,
            left_elbow_angle_deg=left_elbow_angle,
            right_elbow_angle_deg=right_elbow_angle,
            shoulder_width_norm=shoulder_width,
            head_shoulder_ratio=head_shoulder_ratio,
            body_asymmetry_score=asymmetry_score,
            is_valid=True,
            missing_landmarks=[],
            neck_forward_pitch_deg=neck_forward_pitch_deg,
            head_depth_ratio=head_depth_ratio,
            head_scale_ratio=head_scale_ratio,
            nose_shoulder_vertical_ratio=nose_shoulder_vertical_ratio,
            hips_visible=hips_visible,
            arms_visible=arms_visible,
            delta_neck_pitch_deg=delta_neck_pitch,
            delta_head_shoulder_ratio=delta_head_ratio,
            delta_shoulder_tilt_deg=delta_shoulder_tilt,
            has_calibration=self.baseline is not None,
        )

    def _compute_3d_neck_metrics(
        self,
        frame_lms: PoseFrameLandmarks,
        aspect: float,
        shoulder_width_2d: float,
        shoulder_center_2d: Tuple[float, float],
        head_point_2d: Tuple[float, float],
        l_sh: Any,
        r_sh: Any,
        l_ear: Any,
        r_ear: Any,
        nose: Any,
    ) -> Tuple[float, float]:
        """Computes forward neck sagittal pitch (deg) and normalized depth protrusion ratio."""
        wl_sh = frame_lms.get_reliable_world("left_shoulder", self.min_visibility)
        wr_sh = frame_lms.get_reliable_world("right_shoulder", self.min_visibility)
        w_nose = frame_lms.get_reliable_world("nose", self.min_visibility)
        wl_ear = frame_lms.get_reliable_world("left_ear", self.min_visibility)
        wr_ear = frame_lms.get_reliable_world("right_ear", self.min_visibility)

        if wl_sh and wr_sh and (w_nose or (wl_ear and wr_ear)):
            w_sh_center = (
                (wl_sh.x + wr_sh.x) / 2.0,
                (wl_sh.y + wr_sh.y) / 2.0,
                (wl_sh.z + wr_sh.z) / 2.0,
            )
            if wl_ear and wr_ear:
                w_head = (
                    (wl_ear.x + wr_ear.x) / 2.0,
                    (wl_ear.y + wr_ear.y) / 2.0,
                    (wl_ear.z + wr_ear.z) / 2.0,
                )
            else:
                w_head = (w_nose.x, w_nose.y, w_nose.z)
            w_sh_width = max(
                0.05,
                calculate_distance_3d(
                    (wl_sh.x, wl_sh.y, wl_sh.z), (wr_sh.x, wr_sh.y, wr_sh.z)
                ),
            )
            pitch_deg = calculate_sagittal_pitch_deg(w_head, w_sh_center)
            depth_ratio = (w_sh_center[2] - w_head[2]) / w_sh_width
            return pitch_deg, depth_ratio

        # Fallback using image-space z (scaled by aspect to match isotropic vertical height)
        sh_z = (l_sh.z + r_sh.z) / 2.0
        if l_ear and r_ear:
            head_z = (l_ear.z + r_ear.z) / 2.0
        else:
            head_z = nose.z
        # Image-space MediaPipe z uses x-axis width scale; reduce weight slightly vs world metric z
        dz_forward = (sh_z - head_z) * aspect * 0.55
        dy_up = max(1e-4, shoulder_center_2d[1] - head_point_2d[1])
        pitch_deg = (
            min(90.0, max(0.0, math.degrees(math.atan2(dz_forward, dy_up))))
            if dz_forward > 0.0
            else 0.0
        )
        depth_ratio = dz_forward / max(0.01, shoulder_width_2d)
        return pitch_deg, depth_ratio
