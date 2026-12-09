"""PostureGuard - Backend SQLite Database Layer
Persists posture telemetry logs, session summaries, and RSI risk alerts using SQLite3.
"""

import json
import os
import sqlite3
import time
from typing import Any, Dict, List, Optional


class PostureDatabase:
    """Lightweight SQLite persistence engine for posture telemetry and session analytics."""

    def __init__(self, db_path: Optional[str] = None):
        if db_path is None:
            base_dir = os.path.abspath(os.path.dirname(__file__))
            db_path = os.path.join(base_dir, "postureguard.db")
        self.db_path = db_path
        self._init_schema()

    def _get_conn(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self.db_path)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_schema(self) -> None:
        parent = os.path.dirname(self.db_path)
        if parent:
            os.makedirs(parent, exist_ok=True)
        with self._get_conn() as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS telemetry_logs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id TEXT NOT NULL,
                    timestamp REAL NOT NULL,
                    raw_class TEXT NOT NULL,
                    smoothed_class TEXT NOT NULL,
                    confidence REAL NOT NULL,
                    primary_category TEXT NOT NULL,
                    rsi_score REAL NOT NULL,
                    risk_level TEXT NOT NULL,
                    neck_inclination_deg REAL NOT NULL,
                    shoulder_tilt_deg REAL NOT NULL,
                    torso_inclination_deg REAL NOT NULL,
                    explanations_json TEXT NOT NULL
                )
                """
            )
            conn.commit()

    def log_telemetry(self, session_id: str, analysis: Dict[str, Any]) -> int:
        """Persists a posture analysis record into SQLite."""
        features = analysis.get("features", {})
        rsi = analysis.get("rsi_assessment", {})
        with self._get_conn() as conn:
            cur = conn.execute(
                """
                INSERT INTO telemetry_logs (
                    session_id, timestamp, raw_class, smoothed_class, confidence,
                    primary_category, rsi_score, risk_level,
                    neck_inclination_deg, shoulder_tilt_deg, torso_inclination_deg,
                    explanations_json
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    session_id,
                    float(analysis.get("timestamp", time.time())),
                    str(analysis.get("raw_class", "UNKNOWN")),
                    str(analysis.get("smoothed_class", "UNKNOWN")),
                    float(analysis.get("confidence", 0.0)),
                    str(analysis.get("primary_category", "GOOD_POSTURE")),
                    float(rsi.get("rsi_score", 0.0)),
                    str(rsi.get("risk_level", "LOW")),
                    float(features.get("neck_inclination_deg", 0.0)),
                    float(features.get("shoulder_tilt_deg", 0.0)),
                    float(features.get("torso_inclination_deg", 0.0)),
                    json.dumps(analysis.get("explanations", [])),
                ),
            )
            conn.commit()
            return int(cur.lastrowid or 0)

    def get_analytics_summary(self, session_id: Optional[str] = None, limit: int = 50) -> Dict[str, Any]:
        """Aggregates compliance statistics and recent telemetry history."""
        with self._get_conn() as conn:
            if session_id:
                rows = conn.execute(
                    "SELECT * FROM telemetry_logs WHERE session_id = ? ORDER BY id DESC LIMIT ?",
                    (session_id, limit),
                ).fetchall()
            else:
                rows = conn.execute(
                    "SELECT * FROM telemetry_logs ORDER BY id DESC LIMIT ?",
                    (limit,),
                ).fetchall()

        total = len(rows)
        if total == 0:
            return {
                "total_frames_logged": 0,
                "compliance_score_pct": 100.0,
                "good_pct": 100.0,
                "warning_pct": 0.0,
                "poor_pct": 0.0,
                "avg_rsi_score": 0.0,
                "avg_neck_inclination_deg": 0.0,
                "recent_records": [],
            }

        counts = {"GOOD": 0, "WARNING": 0, "POOR": 0, "UNKNOWN": 0}
        sum_rsi = 0.0
        sum_neck = 0.0
        recent = []

        for r in rows:
            cls_name = r["smoothed_class"]
            counts[cls_name] = counts.get(cls_name, 0) + 1
            sum_rsi += float(r["rsi_score"])
            sum_neck += float(r["neck_inclination_deg"])
            if len(recent) < 15:
                recent.append(
                    {
                        "id": r["id"],
                        "session_id": r["session_id"],
                        "timestamp": r["timestamp"],
                        "smoothed_class": r["smoothed_class"],
                        "primary_category": r["primary_category"],
                        "rsi_score": round(float(r["rsi_score"]), 1),
                        "risk_level": r["risk_level"],
                        "neck_inclination_deg": round(float(r["neck_inclination_deg"]), 1),
                    }
                )

        good_pct = round((counts.get("GOOD", 0) / total) * 100.0, 1)
        warn_pct = round((counts.get("WARNING", 0) / total) * 100.0, 1)
        poor_pct = round((counts.get("POOR", 0) / total) * 100.0, 1)
        compliance = round(good_pct + (warn_pct * 0.4), 1)

        return {
            "total_frames_logged": total,
            "compliance_score_pct": min(100.0, compliance),
            "good_pct": good_pct,
            "warning_pct": warn_pct,
            "poor_pct": poor_pct,
            "avg_rsi_score": round(sum_rsi / total, 1),
            "avg_neck_inclination_deg": round(sum_neck / total, 1),
            "recent_records": recent,
        }
