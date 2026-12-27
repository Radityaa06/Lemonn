# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Exact radial wheel geometry port of macOS RadialGeometry.swift."""

from __future__ import annotations

import math
from typing import Optional


OUTER_RADIUS = 148.0
INNER_RADIUS = 54.0
GAP_DEGREES = 4.0
HIT_MARGIN_OUTER = 28.0


def segment_index(x: float, y: float, cx: float, cy: float, count: int,
                  inner_r: float = INNER_RADIUS, outer_r: float = OUTER_RADIUS,
                  hit_margin: float = HIT_MARGIN_OUTER) -> Optional[int]:
    """Maps a cursor point (top-left screen coords) to wedge index [0, count-1]."""
    if count <= 0:
        return None
    dx = x - cx
    dy = y - cy
    dist = math.hypot(dx, dy)
    if dist < inner_r or dist > outer_r + hit_margin:
        return None
    angle = math.atan2(dy, dx) + math.pi / 2.0
    if angle < 0:
        angle += 2.0 * math.pi
    sector = (2.0 * math.pi) / count
    adjusted = angle + sector / 2.0
    if adjusted >= 2.0 * math.pi:
        adjusted -= 2.0 * math.pi
    idx = int(math.floor(adjusted / sector))
    return max(0, min(count - 1, idx))


def angle_range(index: int, count: int, gap_deg: float = GAP_DEGREES) -> tuple[float, float]:
    """Returns (start_deg, end_deg) with index 0 centered at 12 o'clock (-90°)."""
    if count <= 0:
        return (0.0, 360.0)
    sector = 360.0 / count
    half_gap = (gap_deg / 2.0) if count > 1 else 0.0
    center = -90.0 + index * sector
    return (center - sector / 2.0 + half_gap, center + sector / 2.0 - half_gap)


def midpoint(index: int, count: int, radius: float, cx: float, cy: float) -> tuple[float, float]:
    sector = 360.0 / max(1, count)
    mid_rad = math.radians(-90.0 + index * sector)
    return (cx + math.cos(mid_rad) * radius, cy + math.sin(mid_rad) * radius)
