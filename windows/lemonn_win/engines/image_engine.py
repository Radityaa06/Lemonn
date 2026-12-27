# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Image conversion, resizing (incl. 1080 Sq crop), alpha flatten, watermark, and collage."""

from __future__ import annotations

import io
import math
from pathlib import Path

from lemonn_win.engines.external_tools import ConverterError
from lemonn_win.models import ConversionOptions


def _require_pil():
    try:
        from PIL import Image, ImageDraw, ImageOps, ImageFont  # type: ignore
        return Image, ImageDraw, ImageOps, ImageFont
    except ImportError as exc:
        raise ConverterError("Image operations require Pillow. Run: pip install -r requirements.txt") from exc


def _flatten_alpha_white(im, Image):
    if im.mode in ("RGBA", "LA") or (im.mode == "P" and "transparency" in im.info):
        rgba = im.convert("RGBA")
        bg = Image.new("RGB", rgba.size, (255, 255, 255))
        bg.paste(rgba, mask=rgba.split()[3])
        return bg
    return im.convert("RGB") if im.mode != "RGB" else im


def _apply_resize(im, mode: str, ImageOps):
    if mode == "max1920":
        im.thumbnail((1920, 1920))
        return im
    if mode == "max1280":
        im.thumbnail((1280, 1280))
        return im
    if mode == "square1080":
        return ImageOps.fit(im, (1080, 1080), method=3)  # Aspect-fill center crop
    return im


def convert_image(input_path: Path, output_path: Path, fmt: str, options: ConversionOptions) -> Path:
    Image, ImageDraw, ImageOps, ImageFont = _require_pil()
    target = fmt.lower().lstrip(".")
    with Image.open(input_path) as raw:
        im = ImageOps.exif_transpose(raw)
        if options.image_rotate_deg % 360 != 0:
            im = im.rotate(-options.image_rotate_deg, expand=True)
        im = _apply_resize(im, options.image_resize_mode, ImageOps)
        if options.image_grayscale:
            im = ImageOps.grayscale(im).convert("RGBA" if im.mode == "RGBA" else "RGB")
        if options.image_watermark.strip():
            draw_img = im.convert("RGBA")
            overlay = Image.new("RGBA", draw_img.size, (0, 0, 0, 0))
            draw = ImageDraw.Draw(overlay)
            font = ImageFont.load_default()
            text = options.image_watermark.strip()
            margin = max(12, min(draw_img.size) // 32)
            draw.text((margin, draw_img.size[1] - margin - 18), text, fill=(255, 255, 255, 190), font=font)
            im = Image.alpha_composite(draw_img, overlay)

        if target in ("jpg", "jpeg", "bmp", "pdf"):
            im = _flatten_alpha_white(im, Image)

        save_kwargs: dict = {}
        if target in ("jpg", "jpeg"):
            if options.target_size_kb > 0:
                max_bytes = options.target_size_kb * 1024
                working = im
                best: bytes | None = None
                for _ in range(8):
                    low, high = 15, 95
                    pass_best: bytes | None = None
                    for _ in range(6):
                        mid = (low + high) // 2
                        buf = io.BytesIO()
                        working.save(buf, format="JPEG", quality=mid, optimize=True)
                        data = buf.getvalue()
                        if len(data) <= max_bytes:
                            pass_best = data
                            low = mid + 1
                        else:
                            if pass_best is None or len(data) < len(pass_best):
                                pass_best = data
                            high = mid - 1
                    if pass_best is not None:
                        if len(pass_best) <= max_bytes:
                            output_path.write_bytes(pass_best)
                            return output_path
                        if best is None or len(pass_best) < len(best):
                            best = pass_best
                    w, h = working.size
                    if max(w, h) <= 320:
                        break
                    working = working.resize((max(1, int(w * 0.82)), max(1, int(h * 0.82))), resample=3)
                output_path.write_bytes(best or b"")
                return output_path
            save_kwargs = {"format": "JPEG", "quality": options.image_quality, "optimize": True}
        elif target == "png":
            save_kwargs = {"format": "PNG", "optimize": True}
        elif target == "webp":
            save_kwargs = {"format": "WEBP", "quality": options.image_quality}
        elif target == "avif":
            save_kwargs = {"format": "AVIF", "quality": options.image_quality}
        elif target == "bmp":
            save_kwargs = {"format": "BMP"}
        elif target in ("tif", "tiff"):
            save_kwargs = {"format": "TIFF"}
        elif target == "gif":
            save_kwargs = {"format": "GIF"}
        elif target == "ico":
            im = im.convert("RGBA")
            im.thumbnail((256, 256))
            save_kwargs = {"format": "ICO", "sizes": [(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)]}
        elif target == "pdf":
            save_kwargs = {"format": "PDF", "resolution": 150.0}
        else:
            raise ConverterError(f"Unsupported image format: {fmt}")

        if options.strip_metadata:
            clean = Image.new(im.mode, im.size)
            clean.putdata(list(im.getdata()))
            im = clean

        im.save(output_path, **save_kwargs)
    return output_path


def create_collage(image_paths: list[Path], output_path: Path) -> Path:
    if not image_paths:
        raise ConverterError("Select at least 1 image for collage.")
    Image, _, ImageOps, _ = _require_pil()
    n = len(image_paths)
    cols = int(math.ceil(math.sqrt(n)))
    rows = int(math.ceil(n / cols))
    cell = 600
    gap = 16
    canvas_w = cols * cell + (cols + 1) * gap
    canvas_h = rows * cell + (rows + 1) * gap
    canvas = Image.new("RGB", (canvas_w, canvas_h), (255, 255, 255))
    for i, path in enumerate(image_paths):
        with Image.open(path) as raw:
            tile = ImageOps.fit(_flatten_alpha_white(ImageOps.exif_transpose(raw), Image), (cell, cell), method=3)
            col = i % cols
            row = i // cols
            x = gap + col * (cell + gap)
            y = gap + row * (cell + gap)
            canvas.paste(tile, (x, y))
    canvas.save(output_path, format="PNG")
    return output_path
