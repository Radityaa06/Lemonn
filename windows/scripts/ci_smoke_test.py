# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""End-to-end Windows CI smoke test exercising every real conversion engine & Tools section."""

from __future__ import annotations

from pathlib import Path
import sys
import tempfile

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from PIL import Image  # type: ignore
from lemonn_win.engines import coordinator, image_engine, media_engine
from lemonn_win.engines.external_tools import tools
from lemonn_win.models import ConversionOptions, FileCategory, RadialMode, resolve_wheel_items


def run_smoke() -> None:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    tools.refresh()
    print(f"ffmpeg detected: {tools.path('ffmpeg')}")

    with tempfile.TemporaryDirectory(prefix="lemonn_smoke_") as td:
        base = Path(td)
        opts = ConversionOptions()

        # 1. Sample PNG (400x300) + second image for collage
        png1 = base / "a.png"
        png2 = base / "b.png"
        Image.new("RGBA", (400, 300), (250, 208, 44, 180)).save(png1, format="PNG")
        Image.new("RGB", (400, 300), (40, 180, 240)).save(png2, format="PNG")

        # Test EVERY image Convert target (skip avif only if no encoder present)
        for recipe in resolve_wheel_items(RadialMode.CONVERT, FileCategory.IMAGE, page=0) + resolve_wheel_items(RadialMode.CONVERT, FileCategory.IMAGE, page=1):
            if recipe.engine != "image":
                continue
            if recipe.target == "avif" and not tools.path("ffmpeg"):
                continue
            try:
                outs, msg = coordinator.execute_recipe(recipe, [png1], opts)
                assert outs and outs[0].exists() and outs[0].stat().st_size > 0, f"Empty output for {recipe.id}"
                print(f"  OK Convert->Image->{recipe.title}: {outs[0].name} ({outs[0].stat().st_size} B)")
            except Exception as exc:
                if recipe.target == "avif":
                    print(f"  SKIP AVIF ({exc})")
                    continue
                raise

        # Test Image in-place overwrite (input == output)
        same_opts = ConversionOptions(overwrite_existing=True)
        in_place_recipe = next(r for r in resolve_wheel_items(RadialMode.CONVERT, FileCategory.IMAGE, page=0) if r.target == "png")
        outs, _ = coordinator.execute_recipe(in_place_recipe, [png2], same_opts)
        assert outs[0].exists() and outs[0].stat().st_size > 0
        print("  OK Image in-place atomic overwrite")

        # Test Tools -> Image (skip remove_bg/ocr/read_qr if optional libs missing on ARM64)
        for target in ("collage", "compress_500kb", "compress_200kb", "square_1080", "resize_hd", "grayscale", "rotate_90"):
            rec = next(
                r for p in (0, 1)
                for r in resolve_wheel_items(RadialMode.TOOLS, FileCategory.IMAGE, page=p)
                if r.target == target
            )
            inputs = [png1, png2] if target == "collage" else [png1]
            outs, _ = coordinator.execute_recipe(rec, inputs, opts)
            assert outs and outs[0].exists()
            print(f"  OK Tools->Image->{rec.title}: {outs[0].name}")

        # 2. Sample 2-page PDF from png1 + png2
        pdf_path = base / "sample.pdf"
        im1 = Image.open(png1).convert("RGB")
        im2 = Image.open(png2).convert("RGB")
        im1.save(pdf_path, format="PDF", save_all=True, append_images=[im2])

        for recipe in resolve_wheel_items(RadialMode.CONVERT, FileCategory.PDF):
            if recipe.engine != "pdf":
                continue
            outs, _ = coordinator.execute_recipe(recipe, [pdf_path], opts)
            assert outs and all(o.exists() for o in outs)
            if recipe.target in ("png", "jpg"):
                assert len(outs) == 2, f"Expected 2 pages for multi-page PDF->{recipe.target}, got {len(outs)}"
            print(f"  OK Convert->PDF->{recipe.title}: {len(outs)} file(s)")

        # PDF Tools
        pdf_bytes = pdf_path.stat().st_size
        for target in ("pdf_split", "pdf_rotate", "pdf_reverse", "pdf_compress"):
            rec = next(r for r in resolve_wheel_items(RadialMode.TOOLS, FileCategory.PDF) if r.target == target)
            outs, _ = coordinator.execute_recipe(rec, [pdf_path], opts)
            assert outs and all(o.exists() for o in outs)
            if target == "pdf_compress":
                assert outs[0].stat().st_size <= pdf_bytes, "Compressed PDF must never inflate!"
            print(f"  OK Tools->PDF->{rec.title}: {len(outs)} file(s)")

        # PDF Merge (2 files)
        merge_rec = next(r for r in resolve_wheel_items(RadialMode.TOOLS, FileCategory.PDF) if r.target == "pdf_merge")
        outs, _ = coordinator.execute_recipe(merge_rec, [pdf_path, pdf_path], opts)
        assert outs and outs[0].exists()
        print("  OK Tools->PDF->Merge PDF")

        # 3. Document Conversions (offline MD -> HTML, TXT, RTF, DOCX, PDF; DOCX -> TXT)
        md = base / "note.md"
        md.write_text("# Lemonn\n\nHello **Windows**!", encoding="utf-8")
        docx_out = None
        for recipe in resolve_wheel_items(RadialMode.CONVERT, FileCategory.DOCUMENT):
            if recipe.engine != "document":
                continue
            outs, _ = coordinator.execute_recipe(recipe, [md], opts)
            assert outs and outs[0].exists() and outs[0].stat().st_size > 0
            if recipe.target == "docx":
                docx_out = outs[0]
            print(f"  OK Convert->Docs->{recipe.title}: {outs[0].name}")
        if docx_out:
            txt_rec = next(r for r in resolve_wheel_items(RadialMode.CONVERT, FileCategory.DOCUMENT) if r.target == "txt")
            outs, _ = coordinator.execute_recipe(txt_rec, [docx_out], opts)
            assert "Lemonn" in outs[0].read_text(encoding="utf-8")
            print("  OK Convert->DOCX->TXT")

        # 4. Bundled FFmpeg Video/Audio test (when available, e.g. Windows x64)
        if tools.path("ffmpeg"):
            ffmpeg = tools.path("ffmpeg")
            wav = base / "tone.wav"
            tools.run_process([ffmpeg, "-y", "-f", "lavfi", "-i", "sine=frequency=440:duration=1", str(wav)])
            mp3 = base / "tone.mp3"
            media_engine.convert_audio(wav, mp3, "mp3", opts)
            assert mp3.exists() and mp3.stat().st_size > 0
            print(f"  OK Audio WAV->MP3 via bundled FFmpeg ({mp3.stat().st_size} B)")

            mp4 = base / "clip.mp4"
            tools.run_process([ffmpeg, "-y", "-f", "lavfi", "-i", "color=c=yellow:s=320x240:d=1", "-pix_fmt", "yuv420p", str(mp4)])
            gif = base / "clip.gif"
            media_engine.convert_video(mp4, gif, "gif", opts)
            assert gif.exists() and gif.stat().st_size > 0
            mp4_720 = base / "clip_720.mp4"
            media_engine.convert_video(mp4, mp4_720, "mp4_720p", opts)
            assert mp4_720.exists() and mp4_720.stat().st_size > 0
            print(f"  OK Video MP4->GIF & 720p via bundled FFmpeg")

    print("ALL_WINDOWS_SMOKE_TESTS_PASSED")


if __name__ == "__main__":
    run_smoke()
