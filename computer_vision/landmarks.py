"""PostureGuard - Landmark Data Model
Defines strongly-typed, validated structures for MediaPipe pose landmarks,
handling low-confidence filtering, coordinate conversions, and serialization.
"""

from dataclasses import asdict, dataclass, field
import json
import time
from typing import Any, Dict, List, Optional, Tuple


@dataclass
class Landmark:
    """Individual body landmark point with spatial coordinates and visibility confidence.

    Attributes:
        name: Anatomical landmark identifier (e.g., 'left_shoulder', 'nose').
        x: Normalized horizontal coordinate in [0.0, 1.0], left to right.
        y: Normalized vertical coordinate in [0.0, 1.0], top to bottom.
        visibility: Detection confidence score in [0.0, 1.0].
        z: Optional relative depth coordinate roughly at shoulder scale.
    """

    name: str
    x: float
    y: float
    visibility: float
    z: float = 0.0

    def is_reliable(self, min_visibility: float = 0.5) -> bool:
        """Determines if landmark confidence meets the reliability threshold.

        Rule: Never calculate angles or distances from low-confidence landmarks.
        """
        return self.visibility >= min_visibility and not (
            self.x != self.x or self.y != self.y  # NaN checks
        )

    def to_pixel(self, image_width: int, image_height: int) -> Tuple[int, int]:
        """Converts normalized [0, 1] coordinates to pixel coordinates."""
        px = int(round(self.x * image_width))
        py = int(round(self.y * image_height))
        # Clamp to image boundaries
        px = max(0, min(image_width - 1, px))
        py = max(0, min(image_height - 1, py))
        return px, py

    def to_dict(self) -> Dict[str, Any]:
        """Serializes landmark into JSON-compatible dictionary."""
        return {
            "x": round(float(self.x), 4),
            "y": round(float(self.y), 4),
            "z": round(float(self.z), 4),
            "visibility": round(float(self.visibility), 4),
        }


@dataclass
class PoseFrameLandmarks:
    """Structured container for all landmarks captured within a single video frame.

    Attributes:
        timestamp: Epoch timestamp when the frame was captured.
        landmarks: Dictionary mapping landmark name to Landmark object.
        frame_width: Optional source frame width in pixels.
        frame_height: Optional source frame height in pixels.
    """

    timestamp: float = field(default_factory=time.time)
    landmarks: Dict[str, Landmark] = field(default_factory=dict)
    frame_width: int = 640
    frame_height: int = 480
    world_landmarks: Dict[str, Landmark] = field(default_factory=dict)

    def add_landmark(self, landmark: Landmark) -> None:
        """Adds or updates a landmark in the collection."""
        self.landmarks[landmark.name] = landmark

    def add_world_landmark(self, landmark: Landmark) -> None:
        """Adds or updates a 3D metric world landmark (meters, pelvis-centered)."""
        self.world_landmarks[landmark.name] = landmark

    def get_reliable(
        self, name: str, min_visibility: float = 0.5
    ) -> Optional[Landmark]:
        """Retrieves a landmark ONLY if present and meeting the confidence threshold.

        Returns None if missing or unreliable.
        """
        lm = self.landmarks.get(name)
        if lm is not None and lm.is_reliable(min_visibility):
            return lm
        return None

    def get_reliable_world(
        self, name: str, min_visibility: float = 0.5
    ) -> Optional[Landmark]:
        """Retrieves a 3D world landmark if present and reliable."""
        lm = self.world_landmarks.get(name)
        if lm is not None and lm.is_reliable(min_visibility):
            return lm
        return None

    def are_reliable(self, *names: str, min_visibility: float = 0.5) -> bool:
        """Verifies that all specified landmarks exist and meet confidence thresholds.

        Crucial for geometry: avoids calculating angles with incomplete points.
        """
        return all(self.get_reliable(name, min_visibility) is not None for name in names)

    def get_midpoint(
        self, name_a: str, name_b: str, min_visibility: float = 0.5
    ) -> Optional[Tuple[float, float]]:
        """Calculates normalized midpoint between two landmarks (e.g. shoulder center).

        Returns:
            Tuple of (mid_x, mid_y) or None if either landmark is unreliable.
        """
        pt_a = self.get_reliable(name_a, min_visibility)
        pt_b = self.get_reliable(name_b, min_visibility)
        if pt_a is None or pt_b is None:
            return None

        return ((pt_a.x + pt_b.x) / 2.0, (pt_a.y + pt_b.y) / 2.0)

    def to_dict(self) -> Dict[str, Any]:
        """Serializes all landmarks matching the exact project schema."""
        return {
            name: lm.to_dict()
            for name, lm in self.landmarks.items()
        }

    def to_json(self, indent: Optional[int] = None) -> str:
        """Serializes the landmark dataset to a JSON string."""
        return json.dumps(self.to_dict(), indent=indent)

    @classmethod
    def from_dict(
        cls,
        data: Dict[str, Dict[str, Any]],
        timestamp: Optional[float] = None,
        frame_width: int = 640,
        frame_height: int = 480,
        world_landmarks: Optional[Dict[str, Dict[str, Any]]] = None,
    ) -> "PoseFrameLandmarks":
        """Constructs a PoseFrameLandmarks object from dictionary data."""
        instance = cls(
            timestamp=timestamp if timestamp is not None else time.time(),
            frame_width=frame_width,
            frame_height=frame_height,
        )
        for name, vals in data.items():
            instance.add_landmark(
                Landmark(
                    name=name,
                    x=float(vals.get("x", 0.0)),
                    y=float(vals.get("y", 0.0)),
                    z=float(vals.get("z", 0.0)),
                    visibility=float(vals.get("visibility", 1.0)),
                )
            )
        if world_landmarks:
            for name, vals in world_landmarks.items():
                instance.add_world_landmark(
                    Landmark(
                        name=name,
                        x=float(vals.get("x", 0.0)),
                        y=float(vals.get("y", 0.0)),
                        z=float(vals.get("z", 0.0)),
                        visibility=float(vals.get("visibility", 1.0)),
                    )
                )
        return instance

    @property
    def count(self) -> int:
        """Number of detected landmarks in this frame."""
        return len(self.landmarks)
