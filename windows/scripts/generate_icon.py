"""Generates matching obsidian & lemon-gold radial Lemonn AppIcon.ico (16..256px) in pure stdlib."""

from __future__ import annotations

import math
from pathlib import Path
import struct
import zlib


def _png_chunk(tag: bytes, data: bytes) -> bytes:
    return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)


def _clamp01(v: float) -> float:
    return 0.0 if v < 0.0 else (1.0 if v > 1.0 else v)


def _render_png_pure(size: int) -> bytes:
    """Obsidian squircle + subtle lemon-gold dial ring + 4-circle cross mark (matches macOS icon)."""
    raw = bytearray()
    c = size * 0.5
    pad = size * 0.08
    radius = size * 0.22
    hx = (size - 2 * pad) * 0.5 - radius
    hy = (size - 2 * pad) * 0.5 - radius
    ring_r = size * 0.285
    ring_hw = max(0.8, size * 0.008)
    rim_w = max(0.9, size * 0.010)
    dot_off = size * 0.125
    dot_r = size * 0.078
    core_r = size * 0.032
    dots = (
        (c, c - dot_off),
        (c + dot_off, c),
        (c, c + dot_off),
        (c - dot_off, c),
    )

    for y in range(size):
        raw.append(0)
        for x in range(size):
            px, py = x + 0.5, y + 0.5
            dx = max(abs(px - c) - hx, 0.0)
            dy = max(abs(py - c) - hy, 0.0)
            sdf = math.hypot(dx, dy) - radius
            alpha = _clamp01(0.5 - sdf)
            if alpha <= 0.0:
                raw.extend((0, 0, 0, 0))
                continue

            # Vertical obsidian gradient
            t = y / max(1, size - 1)
            r = 37.0 * (1.0 - t) + 17.0 * t
            g = 37.0 * (1.0 - t) + 17.0 * t
            b = 42.0 * (1.0 - t) + 20.0 * t

            # Subtle warm radial glow behind center emblem
            dist = math.hypot(px - c, py - c)
            glow = max(0.0, 1.0 - dist / (size * 0.38)) * 0.20
            r = r * (1.0 - glow) + 250.0 * glow
            g = g * (1.0 - glow) + 208.0 * glow
            b = b * (1.0 - glow) + 44.0 * glow

            # Hairline glass rim highlight
            if -rim_w <= sdf <= 0.0:
                rim = 0.14
                r = r * (1.0 - rim) + 255.0 * rim
                g = g * (1.0 - rim) + 255.0 * rim
                b = b * (1.0 - rim) + 255.0 * rim

            # Subtle lemon-gold outer ring
            ring_cov = _clamp01(0.5 - (abs(dist - ring_r) - ring_hw)) * 0.30
            if ring_cov > 0.0:
                r = r * (1.0 - ring_cov) + 250.0 * ring_cov
                g = g * (1.0 - ring_cov) + 208.0 * ring_cov
                b = b * (1.0 - ring_cov) + 44.0 * ring_cov

            # 4-circle lemon-gold cross mark
            for cx_d, cy_d in dots:
                d_dot = math.hypot(px - cx_d, py - cy_d) - dot_r
                cov = _clamp01(0.5 - d_dot)
                if cov > 0.0:
                    dt = _clamp01((py - (cy_d - dot_r)) / max(1.0, dot_r * 2.0))
                    lr = 255.0 * (1.0 - dt) + 240.0 * dt
                    lg = 227.0 * (1.0 - dt) + 184.0 * dt
                    lb = 74.0 * (1.0 - dt) + 10.0 * dt
                    r = r * (1.0 - cov) + lr * cov
                    g = g * (1.0 - cov) + lg * cov
                    b = b * (1.0 - cov) + lb * cov

            # Subtle center dot accent
            core_cov = _clamp01(0.5 - (dist - core_r)) * 0.18
            if core_cov > 0.0:
                r = r * (1.0 - core_cov) + 255.0 * core_cov
                g = g * (1.0 - core_cov) + 255.0 * core_cov
                b = b * (1.0 - core_cov) + 255.0 * core_cov

            raw.extend((int(min(255, r)), int(min(255, g)), int(min(255, b)), int(alpha * 255)))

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
