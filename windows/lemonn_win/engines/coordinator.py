# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Coordinates conversions, verification, and optional Recycle Bin replacement."""

from __future__ import annotations

from dataclasses import replace
from pathlib import Path
from typing import Callable, Optional

from lemonn_win.engines import (
    archive_engine,
    document_engine,
    image_engine,
    media_engine,
    metadata_engine,
    output_verifier,
    pdf_engine,
    vision_engine,
)
from lemonn_win.engines.external_tools import ConverterError, make_unique_output_path, resolve_output_dir
from lemonn_win.infrastructure.platform_win import move_to_recycle_bin
from lemonn_win.models import ConversionOptions, ConversionRecipe, FileCategory


def _trash_original_if_requested(src: Path, outputs: list[Path], options: ConversionOptions) -> None:
    if not options.replace_original_recycle_bin:
        return
    if not outputs:
        return
    if any(out.resolve() == src.resolve() for out in outputs if out.exists()):
        return
    move_to_recycle_bin(src)


def execute_recipe(
    recipe: ConversionRecipe,
    paths: list[Path],
    options: ConversionOptions,
    on_copy_text: Optional[Callable[[str], None]] = None,
) -> tuple[list[Path], str]:
    """Executes a conversion or tool recipe synchronously (run on worker thread from UI)."""
    if not paths:
        raise ConverterError("No files provided.")

    overwrite = options.overwrite_existing
    outputs: list[Path] = []
    engine = recipe.engine
    target = recipe.target

    # Map root folder drops cleanly to their underlying conversion engine
    if engine == "folder_enter" and target:
        folder_engine_map = {
            FileCategory.IMAGE: "image",
            FileCategory.PDF: "pdf",
            FileCategory.DOCUMENT: "document",
            FileCategory.VIDEO: "video",
            FileCategory.AUDIO: "audio",
            FileCategory.ARCHIVE: "archive",
        }
        mapped = folder_engine_map.get(recipe.folder) if recipe.folder else None
        if not mapped:
            raise ConverterError(f"Unsupported folder action: {recipe.title}")
        engine = mapped

    # Batch recipes that combine all inputs into one output
    if engine == "archive" and target != "extract":
        out_dir = resolve_output_dir(paths[0], options)
        base = paths[0].stem if len(paths) == 1 else "Archive"
        out_path = make_unique_output_path(base, options.filename_suffix, target, out_dir, overwrite)
        archive_engine.compress(paths, out_path, target)
        output_verifier.verify_output(out_path)
        return [out_path], f"Created {out_path.name}"

    if engine == "tool" and target == "collage":
        out_dir = resolve_output_dir(paths[0], options)
        out_path = make_unique_output_path(paths[0].stem, "_collage", "png", out_dir, overwrite)
        image_engine.create_collage(paths, out_path)
        output_verifier.verify_output(out_path)
        return [out_path], f"Created {out_path.name}"

    if engine == "tool" and target == "pdf_merge":
        if len(paths) < 2:
            raise ConverterError("Select 2 or more PDF files to merge.")
        out_dir = resolve_output_dir(paths[0], options)
        out_path = make_unique_output_path(paths[0].stem, "_merged", "pdf", out_dir, overwrite)
        pdf_engine.merge_pdfs(paths, out_path)
        output_verifier.verify_output(out_path)
        return [out_path], f"Merged {len(paths)} PDFs → {out_path.name}"

    # Per-file recipes
    for src in paths:
        out_dir = resolve_output_dir(src, options)
        produced: list[Path] = []

        if engine == "image":
            out = make_unique_output_path(src.stem, options.filename_suffix, target, out_dir, overwrite)
            image_engine.convert_image(src, out, target, options)
            produced = [out]

        elif engine == "pdf":
            out = make_unique_output_path(src.stem, options.filename_suffix, target, out_dir, overwrite)
            pdf_engine.convert_pdf(src, out, target)
            produced = [out]

        elif engine == "document":
            out = make_unique_output_path(src.stem, options.filename_suffix, target, out_dir, overwrite)
            document_engine.convert_document(src, out, target)
            produced = [out]

        elif engine == "video":
            ext = "mp4" if target in ("mp4_1080p", "mp4_720p") else target
            sfx = "_1080p" if target == "mp4_1080p" else ("_720p" if target == "mp4_720p" else options.filename_suffix)
            out = make_unique_output_path(src.stem, sfx, ext, out_dir, overwrite)
            media_engine.convert_video(src, out, target, options)
            produced = [out]

        elif engine == "audio":
            out = make_unique_output_path(src.stem, options.filename_suffix, target, out_dir, overwrite)
            media_engine.convert_audio(src, out, target, options)
            produced = [out]

        elif engine == "archive" and target == "extract":
            base_name = src.name
            for ext in (".tar.gz", ".tar.bz2", ".tar.xz", ".tgz", ".tbz2", ".txz", ".zip", ".tar"):
                if base_name.lower().endswith(ext):
                    base_name = base_name[: -len(ext)]
                    break
            dest = out_dir / base_name
            counter = 2
            while dest.exists() and not overwrite:
                dest = out_dir / f"{base_name}_{counter}"
                counter += 1
            archive_engine.extract(src, dest)
            produced = [dest]

        elif engine == "tool":
            if target == "remove_bg":
                out = make_unique_output_path(src.stem, "_nobg", "png", out_dir, overwrite)
                vision_engine.remove_background(src, out)
                produced = [out]
            elif target == "ocr":
                text = vision_engine.extract_text(src)
                if on_copy_text:
                    on_copy_text(text)
                out = make_unique_output_path(src.stem, "_ocr", "txt", out_dir, overwrite)
                out.write_text(text, encoding="utf-8")
                produced = [out]
            elif target == "read_qr":
                codes = vision_engine.decode_qr_codes(src)
                if not codes:
                    raise ConverterError(f"No QR code found in {src.name}")
                joined = "\n".join(codes)
                if on_copy_text:
                    on_copy_text(joined)
                return [], f"Copied QR: {joined[:48]}"
            elif target == "compress_500kb":
                opts = replace(options, target_size_kb=500)
                out = make_unique_output_path(src.stem, "_500kb", "jpg", out_dir, overwrite)
                image_engine.convert_image(src, out, "jpg", opts)
                produced = [out]
            elif target == "compress_200kb":
                opts = replace(options, target_size_kb=200)
                out = make_unique_output_path(src.stem, "_200kb", "jpg", out_dir, overwrite)
                image_engine.convert_image(src, out, "jpg", opts)
                produced = [out]
            elif target == "square_1080":
                out_ext = src.suffix.lstrip(".").lower()
                if out_ext not in ("png", "jpg", "jpeg", "webp", "bmp", "tif", "tiff"):
                    out_ext = "png"
                opts = replace(options, image_resize_mode="square1080")
                out = make_unique_output_path(src.stem, "_1080sq", out_ext, out_dir, overwrite)
                image_engine.convert_image(src, out, out_ext, opts)
                produced = [out]
            elif target == "resize_hd":
                out_ext = src.suffix.lstrip(".").lower()
                if out_ext not in ("png", "jpg", "jpeg", "webp", "bmp", "tif", "tiff"):
                    out_ext = "png"
                opts = replace(options, image_resize_mode="max1920")
                out = make_unique_output_path(src.stem, "_hd", out_ext, out_dir, overwrite)
                image_engine.convert_image(src, out, out_ext, opts)
                produced = [out]
            elif target == "grayscale":
                out_ext = src.suffix.lstrip(".").lower()
                if out_ext not in ("png", "jpg", "jpeg", "webp", "bmp", "tif", "tiff"):
                    out_ext = "png"
                opts = replace(options, image_grayscale=True)
                out = make_unique_output_path(src.stem, "_bw", out_ext, out_dir, overwrite)
                image_engine.convert_image(src, out, out_ext, opts)
                produced = [out]
            elif target == "rotate_90":
                out_ext = src.suffix.lstrip(".").lower()
                if out_ext not in ("png", "jpg", "jpeg", "webp", "bmp", "tif", "tiff"):
                    out_ext = "png"
                opts = replace(options, image_rotate_deg=90)
                out = make_unique_output_path(src.stem, "_rot90", out_ext, out_dir, overwrite)
                image_engine.convert_image(src, out, out_ext, opts)
                produced = [out]
            elif target == "pdf_split":
                split_dir = out_dir / f"{src.stem}_pages"
                produced = pdf_engine.split_pdf(src, split_dir)
            elif target == "pdf_rotate":
                out = make_unique_output_path(src.stem, "_rot90", "pdf", out_dir, overwrite)
                pdf_engine.rotate_pdf(src, out, 90)
                produced = [out]
            elif target == "pdf_reverse":
                out = make_unique_output_path(src.stem, "_reversed", "pdf", out_dir, overwrite)
                pdf_engine.reverse_pdf(src, out)
                produced = [out]
            elif target == "pdf_compress":
                out = make_unique_output_path(src.stem, "_compressed", "pdf", out_dir, overwrite)
                pdf_engine.compress_pdf(src, out)
                produced = [out]
            elif target == "video_mute":
                out = make_unique_output_path(src.stem, "_muted", src.suffix.lstrip(".") or "mp4", out_dir, overwrite)
                media_engine.mute_video(src, out)
                produced = [out]
            elif target == "video_extract_audio":
                out = make_unique_output_path(src.stem, "_audio", "mp3", out_dir, overwrite)
                media_engine.convert_audio(src, out, "mp3", options)
                produced = [out]
            elif target == "strip_meta":
                ext = src.suffix.lstrip(".") or "bin"
                out = make_unique_output_path(src.stem, "_clean", ext, out_dir, overwrite)
                metadata_engine.strip_metadata(src, out)
                produced = [out]
            else:
                raise ConverterError(f"Unknown tool: {target}")
        else:
            raise ConverterError(f"Unsupported operation: {recipe.title}")

        for p in produced:
            output_verifier.verify_output(p)
        _trash_original_if_requested(src, produced, options)
        outputs.extend(produced)

    return outputs, f"Ready: {outputs[0].name}" if outputs else "Done"
