"""PostureGuard - Geometric Angle & Distance Calculations
Provides reusable, mathematically verified geometric functions for ergonomic feature extraction.
"""

import math
from typing import Optional, Tuple


def calculate_angle_2d(
    a: Tuple[float, float],
    b: Tuple[float, float],
    c: Tuple[float, float],
    aspect_ratio: float = 1.0,
) -> float:
    """Calculates the 2D planar angle ABC in degrees at vertex B.

    Args:
        a: Coordinates of first point (x, y).
        b: Coordinates of vertex point (x, y).
        c: Coordinates of third point (x, y).
        aspect_ratio: Frame width / height multiplier applied to horizontal deltas.

    Returns:
        Angle ABC in degrees in range [0.0, 180.0]. Returns 0.0 if any vector has zero length.
    """
    v1_x = (a[0] - b[0]) * aspect_ratio
    v1_y = a[1] - b[1]
    v2_x = (c[0] - b[0]) * aspect_ratio
    v2_y = c[1] - b[1]

    mag1 = math.hypot(v1_x, v1_y)
    mag2 = math.hypot(v2_x, v2_y)

    if mag1 < 1e-6 or mag2 < 1e-6:
        return 0.0

    # Dot product
    dot_product = (v1_x * v2_x) + (v1_y * v2_y)
    cos_theta = dot_product / (mag1 * mag2)

    # Clamp numerical precision errors to [-1.0, 1.0]
    cos_theta = max(-1.0, min(1.0, cos_theta))

    angle_radians = math.acos(cos_theta)
    return math.degrees(angle_radians)


def calculate_vertical_angle(
    top_point: Tuple[float, float],
    bottom_point: Tuple[float, float],
    aspect_ratio: float = 1.0,
) -> float:
    """Calculates inclination angle in degrees relative to the vertical axis.

    A top_point directly above bottom_point yields 0.0 degrees (perfectly upright).
    A forward, backward, or lateral tilt yields an angle > 0.0 degrees.

    Args:
        top_point: (x, y) coordinates of the upper joint (e.g. ear or shoulder).
        bottom_point: (x, y) coordinates of the lower joint (e.g. shoulder or hip).
        aspect_ratio: Frame width / height multiplier applied to horizontal delta.

    Returns:
        Absolute angle in degrees relative to true vertical [0.0, 90.0].
    """
    dx = (top_point[0] - bottom_point[0]) * aspect_ratio
    dy = bottom_point[1] - top_point[1]  # Inverted Y in image coordinate systems (0 is top)

    if abs(dy) < 1e-6 and abs(dx) < 1e-6:
        return 0.0

    # Angle relative to vertical line (dx=0, dy>0)
    angle_rad = math.atan2(abs(dx), dy if dy > 0 else abs(dy) + 1e-6)
    return math.degrees(angle_rad)


def calculate_horizontal_angle(
    left_point: Tuple[float, float],
    right_point: Tuple[float, float],
    aspect_ratio: float = 1.0,
) -> float:
    """Calculates tilt angle in degrees relative to the horizontal line.

    A level pair of shoulders yields 0.0 degrees.
    An asymmetric tilt yields an angle > 0.0 degrees.

    Args:
        left_point: (x, y) of left body joint (e.g. left shoulder).
        right_point: (x, y) of right body joint (e.g. right shoulder).
        aspect_ratio: Frame width / height multiplier applied to horizontal delta.

    Returns:
        Absolute tilt angle in degrees [0.0, 90.0].
    """
    dx = (right_point[0] - left_point[0]) * aspect_ratio
    dy = right_point[1] - left_point[1]

    if abs(dx) < 1e-6:
        return 90.0 if abs(dy) > 1e-6 else 0.0

    angle_rad = math.atan2(abs(dy), abs(dx))
    return math.degrees(angle_rad)


def calculate_distance_2d(
    p1: Tuple[float, float],
    p2: Tuple[float, float],
    aspect_ratio: float = 1.0,
) -> float:
    """Euclidean distance between two 2D points in aspect-corrected normalized coordinates."""
    return math.hypot((p2[0] - p1[0]) * aspect_ratio, p2[1] - p1[1])


def calculate_distance_3d(
    p1: Tuple[float, float, float],
    p2: Tuple[float, float, float],
) -> float:
    """Euclidean distance between two 3D points."""
    return math.sqrt(
        (p2[0] - p1[0]) ** 2 + (p2[1] - p1[1]) ** 2 + (p2[2] - p1[2]) ** 2
    )


def calculate_sagittal_pitch_deg(
    top_3d: Tuple[float, float, float],
    bottom_3d: Tuple[float, float, float],
) -> float:
    """Calculates forward sagittal pitch angle in degrees (y-z plane).

    In MediaPipe coordinates (+y is downward, -z is closer to camera):
    forward head protrusion gives bottom_z - top_z > 0.
    Returns angle clamped to [0.0, 90.0] degrees.
    """
    dz_forward = bottom_3d[2] - top_3d[2]
    dy_up = bottom_3d[1] - top_3d[1]
    if dz_forward <= 0.0:
        return 0.0
    if abs(dy_up) < 1e-6 and abs(dz_forward) < 1e-6:
        return 0.0
    angle_rad = math.atan2(dz_forward, dy_up if dy_up > 1e-6 else 1e-6)
    return min(90.0, max(0.0, math.degrees(angle_rad)))
