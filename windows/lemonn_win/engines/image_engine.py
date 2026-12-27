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
        try:
            import pillow_heif  # type: ignore
            pillow_heif.register_heif_opener()
        except Exception:
            pass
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


def _apply_resize(im, mode: str, Image, ImageOps):
    lanczos = getattr(Image, "Resampling", Image).LANCZOS
    if mode == "max1920":
        im.thumbnail((1920, 1920), resample=lanczos)
        return im
    if mode == "max1280":
        im.thumbnail((1280, 1280), resample=lanczos)
        return im
    if mode == "square1080":
        return ImageOps.fit(im, (1080, 1080), method=lanczos)
    return im


def convert_image(input_path: Path, output_path: Path, fmt: str, options: ConversionOptions) -> Path:
    Image, ImageDraw, ImageOps, ImageFont = _require_pil()
    target = fmt.lower().lstrip(".")
    with Image.open(input_path) as raw:
        im = ImageOps.exif_transpose(raw)
        if options.image_rotate_deg % 360 != 0:
            im = im.rotate(-options.image_rotate_deg, expand=True)
        im = _apply_resize(im, options.image_resize_mode, Image, ImageOps)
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
                    lanczos = getattr(Image, "Resampling", Image).LANCZOS
                    working = working.resize((max(1, int(w * 0.82)), max(1, int(h * 0.82))), resample=lanczos)
                output_path.write_bytes(best or b"")
                return output_path
            save_kwargs = {"format": "JPEG", "quality": options.image_quality, "optimize": True}
        elif target == "png":
            save_kwargs = {"format": "PNG", "optimize": True}
        elif target == "webp":
            save_kwargs = {"format": "WEBP", "quality": options.image_quality}
        elif target == "avif":
            try:
                im.save(output_path, format="AVIF", quality=options.image_quality)
                return output_path
            except (KeyError, ValueError, OSError):
                from lemonn_win.engines.external_tools import tools
                ffmpeg = tools.path("ffmpeg")
                if not ffmpeg:
                    raise ConverterError("AVIF encoding requires FFmpeg (winget install Gyan.FFmpeg) or newer Pillow AVIF support.")
                import tempfile
                with tempfile.NamedTemporaryFile(suffix=".png", delete=False) as tmp:
                    tmp_path = Path(tmp.name)
                try:
                    im.save(tmp_path, format="PNG")
                    crf = max(18, min(50, int((100 - options.image_quality) * 0.5 + 18)))
                    tools.run_process([ffmpeg, "-y", "-i", str(tmp_path), "-c:v", "libaom-av1", "-still-picture", "1", "-crf", str(crf), str(output_path)])
                finally:
                    tmp_path.unlink(missing_ok=True)
                return output_path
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
            im = Image.frombytes(im.mode, im.size, im.tobytes())

        # Safe atomic write so in-place overwrite (input == output) never truncates the source before save finishes
        if input_path.resolve() == output_path.resolve():
            import tempfile
            with tempfile.NamedTemporaryFile(suffix=output_path.suffix, dir=str(output_path.parent), delete=False) as tf:
                tmp_out = Path(tf.name)
            try:
                im.save(tmp_out, **save_kwargs)
                tmp_out.replace(output_path)
            except Exception:
                tmp_out.unlink(missing_ok=True)
                raise
        else:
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
    lanczos = getattr(Image, "Resampling", Image).LANCZOS
    for i, path in enumerate(image_paths):
        with Image.open(path) as raw:
            tile = ImageOps.fit(_flatten_alpha_white(ImageOps.exif_transpose(raw), Image), (cell, cell), method=lanczos)
            col = i % cols
            row = i // cols
            x = gap + col * (cell + gap)
            y = gap + row * (cell + gap)
            canvas.paste(tile, (x, y))
    canvas.save(output_path, format="PNG")
    return output_path
