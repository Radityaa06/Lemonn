# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Document conversions (MD/HTML/TXT/RTF/DOCX/PDF) with pure-Python fallbacks + Pandoc/LibreOffice."""

from __future__ import annotations

import html as html_lib
import re
from pathlib import Path

from lemonn_win.engines.external_tools import ConverterError, tools


def _markdown_to_html(md_text: str, title: str = "Document") -> str:
    lines = md_text.splitlines()
    out: list[str] = []
    for line in lines:
        s = line.rstrip()
        if s.startswith("### "):
            out.append(f"<h3>{html_lib.escape(s[4:])}</h3>")
        elif s.startswith("## "):
            out.append(f"<h2>{html_lib.escape(s[3:])}</h2>")
        elif s.startswith("# "):
            out.append(f"<h1>{html_lib.escape(s[2:])}</h1>")
        elif s.startswith(("- ", "* ")):
            out.append(f"<li>{html_lib.escape(s[2:])}</li>")
        elif not s.strip():
            out.append("")
        else:
            esc = html_lib.escape(s)
            esc = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", esc)
            esc = re.sub(r"\*(.+?)\*", r"<em>\1</em>", esc)
            esc = re.sub(r"`(.+?)`", r"<code>\1</code>", esc)
            out.append(f"<p>{esc}</p>")
    body = "\n".join(out)
    return f"<!DOCTYPE html><html><head><meta charset='utf-8'><title>{html_lib.escape(title)}</title></head><body>\n{body}\n</body></html>\n"


def _strip_html(raw: str) -> str:
    no_script = re.sub(r"<(script|style)[^>]*>.*?</\1>", "", raw, flags=re.I | re.S)
    no_tags = re.sub(r"<[^>]+>", " ", no_script)
    return html_lib.unescape(re.sub(r"\s+", " ", no_tags)).strip()


def convert_document(input_path: Path, output_path: Path, fmt: str) -> Path:
    target = fmt.lower().lstrip(".")
    src_ext = input_path.suffix.lower().lstrip(".")

    # Prefer Pandoc when available for rich conversions
    pandoc = tools.path("pandoc")
    if pandoc and target in ("html", "docx", "rtf", "md", "txt", "pdf"):
        if target != "pdf":
            tools.run_process([pandoc, "-s", str(input_path), "-o", str(output_path)])
            return output_path

    # Prefer LibreOffice for Office -> PDF
    soffice = tools.path("soffice")
    if soffice and target == "pdf" and src_ext in ("docx", "doc", "odt", "rtf", "pptx", "xlsx", "odp", "ods"):
        tools.run_process([soffice, "--headless", "--convert-to", "pdf", "--outdir", str(output_path.parent), str(input_path)])
        expected = output_path.parent / f"{input_path.stem}.pdf"
        if expected.exists() and expected != output_path:
            expected.replace(output_path)
        return output_path

    # Pure-Python / bundled-library offline fallbacks
    if src_ext == "docx":
        try:
            import docx  # type: ignore
            d = docx.Document(str(input_path))
            raw = "\n\n".join(p.text for p in d.paragraphs if p.text.strip())
        except Exception:
            raw = input_path.read_text(encoding="utf-8", errors="replace")
    else:
        raw = input_path.read_text(encoding="utf-8", errors="replace")

    if target == "docx":
        try:
            import docx  # type: ignore
            d = docx.Document()
            text_body = _strip_html(raw) if src_ext in ("html", "htm") else raw
            for line in text_body.splitlines():
                s = line.strip()
                if s.startswith("# "):
                    d.add_heading(s[2:], level=1)
                elif s.startswith("## "):
                    d.add_heading(s[3:], level=2)
                elif s.startswith("### "):
                    d.add_heading(s[4:], level=3)
                elif s:
                    d.add_paragraph(s)
            d.save(str(output_path))
            return output_path
        except ImportError:
            pass

    if target == "pdf":
        # Offline HTML/MD/TXT/DOCX -> PDF via PyMuPDF Story renderer (zero LibreOffice required!)
        try:
            try:
                import pymupdf as fitz  # type: ignore
            except ImportError:
                import fitz  # type: ignore

            html_src = raw if src_ext in ("html", "htm") else _markdown_to_html(raw, input_path.stem)
            story = fitz.Story(html=html_src)
            writer = fitz.DocumentWriter(str(output_path))
            mediabox = fitz.paper_rect("letter")
            where = mediabox + (48, 48, -48, -48)
            more = 1
            while more:
                device = writer.begin_page(mediabox)
                more, _ = story.place(where)
                story.draw(device)
                writer.end_page()
            writer.close()
            return output_path
        except ImportError:
            pass
    if src_ext in ("md", "markdown") and target == "html":
        output_path.write_text(_markdown_to_html(raw, input_path.stem), encoding="utf-8")
        return output_path
    if target == "txt":
        text = _strip_html(raw) if src_ext in ("html", "htm") else raw
        output_path.write_text(text, encoding="utf-8")
        return output_path
    if target == "md":
        text = _strip_html(raw) if src_ext in ("html", "htm") else raw
        output_path.write_text(text, encoding="utf-8")
        return output_path
    if target == "html":
        output_path.write_text(_markdown_to_html(raw, input_path.stem), encoding="utf-8")
        return output_path
    if target == "rtf":
        escaped = raw.replace("\\", "\\\\").replace("{", "\\{").replace("}", "\\}").replace("\n", "\\par\n")
        output_path.write_text(f"{{\\rtf1\\ansi\\deff0 {escaped}}}", encoding="utf-8")
        return output_path

    raise ConverterError(
        f"Converting .{src_ext} -> .{target} needs Pandoc or LibreOffice (install via winget in Settings)."
    )
