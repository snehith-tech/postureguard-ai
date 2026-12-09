"""PostureGuard - Backend Validation Schemas
Defines request and response models for posture feature analysis, landmark analysis,
RSI risk scoring, and session analytics. Compatible with both Pydantic and stdlib environments.
"""

from dataclasses import asdict, dataclass, field
from typing import Any, Dict, List, Optional

try:
    from pydantic import BaseModel, Field
    HAS_PYDANTIC = True
except ImportError:
    HAS_PYDANTIC = False

    class BaseModel:  # type: ignore
        def __init__(self, **kwargs: Any):
            for k, v in kwargs.items():
                setattr(self, k, v)

        def model_dump(self) -> Dict[str, Any]:
            return dict(self.__dict__)

        def dict(self) -> Dict[str, Any]:
            return dict(self.__dict__)

    def Field(default: Any = None, **kwargs: Any) -> Any:  # type: ignore
        return default


class PostureFeatureInput(BaseModel):
    """Input payload representing biometric features extracted from camera/client (9 legacy + 9 optional 3D/laptop fields)."""

    neck_inclination_deg: float = Field(0.0, description="Neck forward/lateral angle in degrees")
    shoulder_tilt_deg: float = Field(0.0, description="Shoulder horizontal tilt angle in degrees")
    torso_inclination_deg: float = Field(0.0, description="Torso spine inclination angle in degrees")
    torso_lateral_lean: float = Field(0.0, description="Lateral offset of upper body vs pelvis")
    left_elbow_angle_deg: float = Field(90.0, description="Left elbow angle in degrees")
    right_elbow_angle_deg: float = Field(90.0, description="Right elbow angle in degrees")
    shoulder_width_norm: float = Field(0.30, description="Normalized shoulder distance")
    head_shoulder_ratio: float = Field(0.55, description="Head-shoulder vertical compression ratio")
    body_asymmetry_score: float = Field(0.05, description="Asymmetry score [0.0, 1.0]")
    neck_forward_pitch_deg: float = Field(0.0, description="3D forward sagittal neck pitch in degrees")
    head_depth_ratio: float = Field(0.0, description="Normalized 3D depth protrusion toward camera")
    head_scale_ratio: float = Field(0.25, description="Head scale to shoulder width ratio")
    nose_shoulder_vertical_ratio: float = Field(0.50, description="Nose-to-shoulder vertical clearance ratio")
    hips_visible: float = Field(1.0, description="1.0 if hips visible, 0.0 if cropped below desk")
    arms_visible: float = Field(1.0, description="1.0 if arms visible, 0.0 if cropped below desk")
    delta_neck_pitch_deg: float = Field(0.0, description="Forward neck pitch delta from calibrated upright")
    delta_head_shoulder_ratio: float = Field(0.0, description="Head-shoulder ratio delta from calibrated upright")
    delta_shoulder_tilt_deg: float = Field(0.0, description="Shoulder tilt delta from calibrated upright")
    session_id: str = Field("default_session", description="Active monitoring session ID")


class LandmarkFrameInput(BaseModel):
    """Input payload containing raw 33-point normalized landmark coordinates from mobile/webcam."""

    landmarks: Dict[str, Dict[str, float]] = Field(..., description="Map of landmark name to {x, y, z, visibility}")
    frame_width: int = Field(640, description="Source frame width")
    frame_height: int = Field(480, description="Source frame height")
    session_id: str = Field("default_session", description="Active monitoring session ID")


class PostureAnalysisResponse(BaseModel):
    """Complete analysis response from the backend AI, Rule, and RSI Risk engine."""

    timestamp: float
    session_id: str
    raw_class: str
    smoothed_class: str
    confidence: float
    probabilities: Dict[str, float]
    is_uncertain: bool
    primary_category: str
    explanations: List[str]
    joint_statuses: Dict[str, str]
    features: Dict[str, Any]
    rsi_assessment: Dict[str, Any]


class SessionResetInput(BaseModel):
    """Input payload for resetting a monitoring session's smoothing state."""

    session_id: str = Field("default_session", description="Session ID to reset")


class HealthCheckResponse(BaseModel):
    status: str
    model_loaded: bool
    database_ready: bool = True
    version: str = "1.2.0"
