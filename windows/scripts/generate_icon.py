# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Generates multi-size Windows AppIcon.ico (16..256px) using Pillow or pure-Python PNG-in-ICO fallback."""

from __future__ import annotations

import math
from pathlib import Path
import struct
import zlib


def _png_chunk(tag: bytes, data: bytes) -> bytes:
    return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)


def _render_png_pure(size: int) -> bytes:
    """Pure-stdlib RGBA PNG renderer matching Lemonn's yellow rounded badge + dark hub + green leaf."""
    raw = bytearray()
    c = size * 0.5
    pad = size * 0.08
    radius = size * 0.24
    hub_r = size * 0.14
    ring_in = size * 0.24
    ring_out = size * 0.32
    for y in range(size):
        raw.append(0)
        for x in range(size):
            px, py = x + 0.5, y + 0.5
            # Rounded rect SDF
            hx = (size - 2 * pad) * 0.5 - radius
            hy = (size - 2 * pad) * 0.5 - radius
            dx = max(abs(px - c) - hx, 0.0)
            dy = max(abs(py - c) - hy, 0.0)
            inside = math.hypot(dx, dy) <= radius
            if not inside:
                raw.extend((0, 0, 0, 0))
                continue
            t = y / max(1, size - 1)
            r = int(255 * (1 - t) + 242 * t)
            g = int(229 * (1 - t) + 184 * t)
            b = int(51 * (1 - t) + 5 * t)
            # Dark hub and segmented dial ring
            dist = math.hypot(px - c, py - c)
            ang = (math.degrees(math.atan2(py - c, px - c)) + 360.0) % 360.0
            in_arc = (ring_in <= dist <= ring_out) and (
                (20 <= ang <= 100) or (140 <= ang <= 220) or (260 <= ang <= 340)
            )
            if dist <= hub_r or in_arc:
                r, g, b = 30, 30, 35
            # Citrus leaf top-right
            lx = (px - size * 0.58) / (size * 0.09)
            ly = (py - size * 0.20) / (size * 0.05)
            if lx * lx + ly * ly <= 1.0:
                r, g, b = 46, 189, 92
            raw.extend((r, g, b, 255))

    ihdr = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    idat = zlib.compress(bytes(raw), level=6)
    return b"\x89PNG\r\n\x1a\n" + _png_chunk(b"IHDR", ihdr) + _png_chunk(b"IDAT", idat) + _png_chunk(b"IEND", b"")


def write_ico(output_path: Path, sizes: tuple[int, ...] = (16, 24, 32, 48, 64, 128, 256)) -> Path:
    images = [(s, _render_png_pure(s)) for s in sizes]
    header = struct.pack("<HHH", 0, 1, len(images))
    entries = bytearray()
    offset = 6 + 16 * len(images)
    payload = bytearray()
    for s, png in images:
        dim = 0 if s >= 256 else s
        entries.extend(struct.pack("<BBBBHHII", dim, dim, 0, 0, 1, 32, len(png), offset))
        payload.extend(png)
        offset += len(png)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_bytes(header + bytes(entries) + bytes(payload))
    return output_path


if __name__ == "__main__":
    out = Path(__file__).resolve().parent.parent / "assets" / "AppIcon.ico"
    write_ico(out)
    print(f"Generated {out} ({out.stat().st_size} bytes)")
