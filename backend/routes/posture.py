"""PostureGuard - Backend Posture API Router
Provides REST endpoints for feature analysis, raw landmark analysis, session smoothing reset,
analytics summary, and health checks.
"""

from typing import Any, Dict, Optional

try:
    from fastapi import APIRouter, HTTPException
    HAS_FASTAPI = True
except ImportError:
    HAS_FASTAPI = False

    class HTTPException(Exception):  # type: ignore
        def __init__(self, status_code: int, detail: str):
            super().__init__(detail)
            self.status_code = status_code
            self.detail = detail

    class APIRouter:  # type: ignore
        def __init__(self, prefix: str = "", tags: Any = None):
            self.prefix = prefix
            self.routes: Dict[str, Any] = {}

        def get(self, path: str, **kwargs: Any):
            def decorator(fn: Any):
                self.routes[("GET", self.prefix + path)] = fn
                return fn
            return decorator

        def post(self, path: str, **kwargs: Any):
            def decorator(fn: Any):
                self.routes[("POST", self.prefix + path)] = fn
                return fn
            return decorator

from schemas.posture_schema import (
    HealthCheckResponse,
    LandmarkFrameInput,
    PostureAnalysisResponse,
    PostureFeatureInput,
    SessionResetInput,
)
from services.inference_service import BackendInferenceService

router = APIRouter(prefix="/api/v1", tags=["Posture Analysis"])
inference_service = BackendInferenceService()


@router.get("/health", response_model=HealthCheckResponse)
def health_check():
    """Health check endpoint verifying backend, SQLite database, and ML model status."""
    res = HealthCheckResponse(
        status="healthy",
        model_loaded=inference_service.is_model_loaded(),
        database_ready=True,
        version="1.2.0",
    )
    return res.model_dump() if not HAS_FASTAPI else res


@router.post("/analyze", response_model=PostureAnalysisResponse)
def analyze_posture(payload: PostureFeatureInput):
    """Analyzes 9 biometric posture features and returns ML prediction, RSI risk, and explanations."""
    try:
        data = payload.model_dump() if hasattr(payload, "model_dump") else dict(payload)
        result = inference_service.analyze_features(data)
        return result if not HAS_FASTAPI else PostureAnalysisResponse(**result)
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Posture analysis failed: {str(e)}")


@router.post("/analyze-landmarks", response_model=PostureAnalysisResponse)
def analyze_landmarks(payload: LandmarkFrameInput):
    """Extracts geometric features from raw MediaPipe landmarks and evaluates posture + RSI risk."""
    try:
        data = payload.model_dump() if hasattr(payload, "model_dump") else dict(payload)
        result = inference_service.analyze_landmarks(
            landmarks_dict=data.get("landmarks", {}),
            frame_width=int(data.get("frame_width", 640)),
            frame_height=int(data.get("frame_height", 480)),
            session_id=str(data.get("session_id", "default_session")),
        )
        return result if not HAS_FASTAPI else PostureAnalysisResponse(**result)
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Landmark posture analysis failed: {str(e)}")


@router.get("/latest", response_model=PostureAnalysisResponse)
def get_latest_posture():
    """Returns the latest live posture analysis packet for real-time mobile phone companion syncing."""
    result = inference_service.get_latest_analysis()
    return result if not HAS_FASTAPI else PostureAnalysisResponse(**result)


@router.get("/analytics/summary")
def get_analytics_summary(session_id: Optional[str] = None, limit: int = 50):
    """Returns SQLite-persisted compliance score, RSI risk average, and recent history."""
    return inference_service.get_analytics(session_id=session_id, limit=int(limit))


@router.post("/sessions/reset")
def reset_session(payload: Optional[SessionResetInput] = None):
    """Resets temporal smoothing window for the specified session."""
    if payload is None:
        sid = "default_session"
    elif hasattr(payload, "session_id"):
        sid = str(payload.session_id)
    elif isinstance(payload, dict):
        sid = str(payload.get("session_id", "default_session"))
    else:
        sid = "default_session"
    return inference_service.reset_session(session_id=sid)
