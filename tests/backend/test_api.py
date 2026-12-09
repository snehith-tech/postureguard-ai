"""Unit & integration tests for PostureGuard Backend REST API
Verifies root, health check, 9-feature posture analysis, raw 33-landmark analysis,
RSI risk scoring, temporal session smoothing, and SQLite analytics persistence.
"""

import os
import sys
import unittest
from typing import Any, Dict, Optional

# Ensure backend directory is on path
_tests_dir = os.path.abspath(os.path.dirname(__file__))
_root_dir = os.path.abspath(os.path.join(_tests_dir, "../.."))
_backend_dir = os.path.join(_root_dir, "backend")

for p in [_root_dir, _backend_dir]:
    if p not in sys.path:
        sys.path.insert(0, p)

from backend.main import HAS_FASTAPI, app


class _ResponseAdapter:
    def __init__(self, status_code: int, payload: Dict[str, Any]):
        self.status_code = status_code
        self._payload = payload

    def json(self) -> Dict[str, Any]:
        return self._payload


class UnifiedTestClient:
    """Executes requests against FastAPI TestClient if available, or LightweightBackendApp dispatcher."""

    def __init__(self, backend_app: Any):
        self.backend_app = backend_app
        self._fastapi_client = None
        if HAS_FASTAPI:
            try:
                from fastapi.testclient import TestClient
                self._fastapi_client = TestClient(backend_app)
            except Exception:
                self._fastapi_client = None

    def get(self, url: str) -> Any:
        if self._fastapi_client is not None:
            return self._fastapi_client.get(url)
        code, body = self.backend_app.dispatch("GET", url)
        return _ResponseAdapter(code, body)

    def post(self, url: str, json: Optional[Dict[str, Any]] = None) -> Any:
        if self._fastapi_client is not None:
            return self._fastapi_client.post(url, json=json)
        code, body = self.backend_app.dispatch("POST", url, json_body=json)
        return _ResponseAdapter(code, body)


class TestBackendAPI(unittest.TestCase):
    def setUp(self):
        self.client = UnifiedTestClient(app)
        self.client.post("/api/v1/sessions/reset", json={"session_id": "test_session"})

    def test_root_endpoint(self):
        response = self.client.get("/")
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertEqual(data["app"], "PostureGuard API")
        self.assertEqual(data["status"], "online")

    def test_health_endpoint(self):
        response = self.client.get("/api/v1/health")
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertEqual(data["status"], "healthy")
        self.assertTrue(data["model_loaded"])
        self.assertTrue(data["database_ready"])

    def test_analyze_good_and_poor_posture_with_rsi_risk(self):
        # 1. Good posture payload
        good_payload = {
            "session_id": "test_session_good",
            "neck_inclination_deg": 7.5,
            "shoulder_tilt_deg": 1.2,
            "torso_inclination_deg": 4.0,
            "torso_lateral_lean": 0.01,
            "left_elbow_angle_deg": 94.0,
            "right_elbow_angle_deg": 92.0,
            "shoulder_width_norm": 0.30,
            "head_shoulder_ratio": 0.56,
            "body_asymmetry_score": 0.04,
        }
        res_good = self.client.post("/api/v1/analyze", json=good_payload)
        self.assertEqual(res_good.status_code, 200)
        data_good = res_good.json()
        self.assertEqual(data_good["smoothed_class"], "GOOD")
        self.assertEqual(data_good["rsi_assessment"]["risk_level"], "LOW")

        # 2. Poor posture payload (Forward head + slouch)
        poor_payload = {
            "session_id": "test_session_poor",
            "neck_inclination_deg": 31.0,
            "shoulder_tilt_deg": 11.5,
            "torso_inclination_deg": 25.0,
            "torso_lateral_lean": 0.06,
            "left_elbow_angle_deg": 55.0,
            "right_elbow_angle_deg": 60.0,
            "shoulder_width_norm": 0.28,
            "head_shoulder_ratio": 0.31,
            "body_asymmetry_score": 0.48,
        }
        res_poor = self.client.post("/api/v1/analyze", json=poor_payload)
        self.assertEqual(res_poor.status_code, 200)
        data_poor = res_poor.json()
        self.assertEqual(data_poor["smoothed_class"], "POOR")
        self.assertIn(data_poor["rsi_assessment"]["risk_level"], ["HIGH", "CRITICAL"])
        self.assertGreater(len(data_poor["rsi_assessment"]["corrective_actions"]), 0)

    def test_analyze_landmarks_endpoint(self):
        landmarks_payload = {
            "session_id": "test_landmarks_session",
            "frame_width": 640,
            "frame_height": 480,
            "landmarks": {
                "nose": {"x": 0.50, "y": 0.22, "z": 0.0, "visibility": 0.98},
                "left_ear": {"x": 0.44, "y": 0.22, "z": 0.0, "visibility": 0.95},
                "right_ear": {"x": 0.56, "y": 0.22, "z": 0.0, "visibility": 0.95},
                "left_shoulder": {"x": 0.38, "y": 0.38, "z": 0.0, "visibility": 0.96},
                "right_shoulder": {"x": 0.62, "y": 0.38, "z": 0.0, "visibility": 0.96},
                "left_elbow": {"x": 0.35, "y": 0.58, "z": 0.0, "visibility": 0.92},
                "right_elbow": {"x": 0.65, "y": 0.58, "z": 0.0, "visibility": 0.92},
                "left_wrist": {"x": 0.48, "y": 0.60, "z": 0.0, "visibility": 0.90},
                "right_wrist": {"x": 0.52, "y": 0.60, "z": 0.0, "visibility": 0.90},
                "left_hip": {"x": 0.42, "y": 0.82, "z": 0.0, "visibility": 0.94},
                "right_hip": {"x": 0.58, "y": 0.82, "z": 0.0, "visibility": 0.94},
            },
        }
        response = self.client.post("/api/v1/analyze-landmarks", json=landmarks_payload)
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertEqual(data["smoothed_class"], "GOOD")
        self.assertTrue(data["features"]["is_valid"])

    def test_analytics_summary_persistence(self):
        # Ensure at least one record is logged before querying summary
        self.client.post(
            "/api/v1/analyze",
            json={
                "session_id": "summary_test_session",
                "neck_inclination_deg": 8.0,
                "shoulder_tilt_deg": 1.5,
                "torso_inclination_deg": 4.0,
                "torso_lateral_lean": 0.01,
                "left_elbow_angle_deg": 92.0,
                "right_elbow_angle_deg": 91.0,
                "shoulder_width_norm": 0.30,
                "head_shoulder_ratio": 0.55,
                "body_asymmetry_score": 0.04,
            },
        )
        response = self.client.get("/api/v1/analytics/summary")
        self.assertEqual(response.status_code, 200)
        summary = response.json()
        self.assertIn("total_frames_logged", summary)
        self.assertIn("compliance_score_pct", summary)
        self.assertIn("avg_rsi_score", summary)
        self.assertGreaterEqual(summary["total_frames_logged"], 1)

    def test_analyze_landmarks_front_facing_text_neck(self):
        """Verify front-facing 3D forward head posture is flagged even when hips are hidden."""
        self.client.post("/api/v1/sessions/reset", json={"session_id": "test_3d_neck"})
        landmarks_payload = {
            "session_id": "test_3d_neck",
            "frame_width": 1280,
            "frame_height": 720,
            "landmarks": {
                "nose": {"x": 0.50, "y": 0.27, "z": -0.22, "visibility": 0.98},
                "left_ear": {"x": 0.46, "y": 0.26, "z": -0.18, "visibility": 0.95},
                "right_ear": {"x": 0.54, "y": 0.26, "z": -0.18, "visibility": 0.95},
                "left_shoulder": {"x": 0.40, "y": 0.40, "z": 0.02, "visibility": 0.96},
                "right_shoulder": {"x": 0.60, "y": 0.40, "z": 0.02, "visibility": 0.96},
            },
        }
        response = self.client.post("/api/v1/analyze-landmarks", json=landmarks_payload)
        self.assertEqual(response.status_code, 200)
        data = response.json()
        self.assertGreater(data["features"]["neck_forward_pitch_deg"], 20.0)
        self.assertEqual(data["features"]["hips_visible"], 0.0)
        self.assertIn(data["smoothed_class"], ["WARNING", "POOR"])
        self.assertGreater(data["rsi_assessment"]["cervical_strain_pct"], 50.0)


if __name__ == "__main__":
    unittest.main()
