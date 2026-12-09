"""PostureGuard - Backend Domain & RSI Risk Models
Defines domain structures for session tracking, telemetry logs, and cumulative
Repetitive Strain Injury (RSI) risk calculation.
"""

from dataclasses import asdict, dataclass, field
import time
from typing import Any, Dict, List


@dataclass
class RSIRiskAssessment:
    """Biomechanical Repetitive Strain Injury (RSI) risk index and ergonomic prescription."""

    rsi_score: float  # 0.0 (minimal risk) to 100.0 (critical strain)
    risk_level: str   # LOW, MODERATE, HIGH, CRITICAL
    cervical_strain_pct: float
    shoulder_strain_pct: float
    thoracic_strain_pct: float
    wrist_elbow_strain_pct: float
    recommended_break_seconds: int
    corrective_actions: List[str] = field(default_factory=list)

    def to_dict(self) -> Dict[str, Any]:
        return {
            "rsi_score": round(self.rsi_score, 1),
            "risk_level": self.risk_level,
            "cervical_strain_pct": round(self.cervical_strain_pct, 1),
            "shoulder_strain_pct": round(self.shoulder_strain_pct, 1),
            "thoracic_strain_pct": round(self.thoracic_strain_pct, 1),
            "wrist_elbow_strain_pct": round(self.wrist_elbow_strain_pct, 1),
            "recommended_break_seconds": self.recommended_break_seconds,
            "corrective_actions": self.corrective_actions,
        }


def compute_rsi_risk(
    neck_deg: float,
    shoulder_tilt_deg: float,
    torso_deg: float,
    lateral_lean: float,
    left_elbow_deg: float,
    right_elbow_deg: float,
    asymmetry_score: float,
    sustained_poor_frames: int = 0,
) -> RSIRiskAssessment:
    """Computes an ergonomic RSI Risk Score [0..100] and targeted corrective exercises."""
    cervical_strain = min(100.0, max(0.0, (neck_deg / 35.0) * 100.0))
    shoulder_strain = min(100.0, max(0.0, (shoulder_tilt_deg / 14.0) * 70.0 + asymmetry_score * 50.0))
    thoracic_strain = min(100.0, max(0.0, (torso_deg / 28.0) * 75.0 + (lateral_lean / 0.08) * 35.0))

    left_dev = max(0.0, abs(left_elbow_deg - 95.0) - 10.0)
    right_dev = max(0.0, abs(right_elbow_deg - 95.0) - 10.0)
    wrist_elbow_strain = min(100.0, ((max(left_dev, right_dev)) / 45.0) * 100.0)

    duration_penalty = min(20.0, sustained_poor_frames * 1.5)

    composite = min(
        100.0,
        (cervical_strain * 0.35)
        + (thoracic_strain * 0.25)
        + (shoulder_strain * 0.20)
        + (wrist_elbow_strain * 0.20)
        + duration_penalty,
    )

    actions: List[str] = []
    if cervical_strain >= 45.0:
        actions.append("Perform 5 slow Chin Tucks and raise monitor top to eye level.")
    if shoulder_strain >= 40.0:
        actions.append("Perform 10 Scapular Retractions and relax elevated shoulders.")
    if thoracic_strain >= 45.0:
        actions.append("Sit back against lumbar support and perform Seated Thoracic Extension.")
    if wrist_elbow_strain >= 40.0:
        actions.append("Adjust keyboard/mouse height so elbows rest at 90°-100° neutral angle.")
    if not actions:
        actions.append("Maintain current neutral posture and take a 20-second eye break every 20 minutes.")

    if composite >= 75.0:
        risk_level = "CRITICAL"
        break_sec = 180
    elif composite >= 50.0:
        risk_level = "HIGH"
        break_sec = 120
    elif composite >= 28.0:
        risk_level = "MODERATE"
        break_sec = 60
    else:
        risk_level = "LOW"
        break_sec = 20

    return RSIRiskAssessment(
        rsi_score=composite,
        risk_level=risk_level,
        cervical_strain_pct=cervical_strain,
        shoulder_strain_pct=shoulder_strain,
        thoracic_strain_pct=thoracic_strain,
        wrist_elbow_strain_pct=wrist_elbow_strain,
        recommended_break_seconds=break_sec,
        corrective_actions=actions,
    )
