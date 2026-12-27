# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Pure-stdlib test suite verifying LemonnWindows logic, geometry, safety guards, and packaging."""

from __future__ import annotations

from pathlib import Path
import py_compile
import struct
import sys
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from lemonn_win.engines import actions_engine, archive_engine, document_engine, output_verifier
from lemonn_win.engines.external_tools import ConverterError, make_unique_output_path
from lemonn_win.infrastructure.history_store import HistoryStore
from lemonn_win.infrastructure.settings_store import SettingsStore
from lemonn_win.models import (
    AppSettings,
    FileCategory,
    GlobalHotkeyPreset,
    JobHistoryEntry,
    RadialMode,
    resolve_wheel_items,
)
from lemonn_win.ui import radial_geometry as rg
from scripts.generate_icon import write_ico


class LemonnWindowsTests(unittest.TestCase):
    def test_file_category_detection(self) -> None:
        cases = {
            "photo.heic": FileCategory.IMAGE,
            "pic.webp": FileCategory.IMAGE,
            "pic.avif": FileCategory.IMAGE,
            "doc.pdf": FileCategory.PDF,
            "notes.md": FileCategory.DOCUMENT,
            "clip.mp4": FileCategory.VIDEO,
            "clip.mkv": FileCategory.VIDEO,
            "track.opus": FileCategory.AUDIO,
            "bundle.tar.gz": FileCategory.ARCHIVE,
            "bundle.zip": FileCategory.ARCHIVE,
            "blob.unknownext": FileCategory.OTHER,
        }
        for filename, expected in cases.items():
            self.assertEqual(FileCategory.detect(filename), expected, filename)

    def test_radial_geometry_hit_testing(self) -> None:
        cx, cy = 170.0, 170.0
        # Inside dead zone -> None
        self.assertIsNone(rg.segment_index(cx, cy, cx, cy, 6))
        # Way outside -> None
        self.assertIsNone(rg.segment_index(cx + 250, cy, cx, cy, 6))
        # 12 o'clock -> index 0
        self.assertEqual(rg.segment_index(cx, cy - 100, cx, cy, 6), 0)
        # 6 o'clock -> index 3
        self.assertEqual(rg.segment_index(cx, cy + 100, cx, cy, 6), 3)
        # Angle ranges cover 6 slices centered properly
        s0, e0 = rg.angle_range(0, 6)
        self.assertAlmostEqual((s0 + e0) / 2.0, -90.0, places=3)

    def test_windows_hotkeys_and_wheel_folders(self) -> None:
        s = AppSettings()
        self.assertEqual(s.global_hotkey, GlobalHotkeyPreset.CTRL_SPACE.value)
        self.assertEqual(s.convert_modifier, "ctrl")
        self.assertEqual(s.tools_modifier, "alt")
        self.assertEqual(s.actions_modifier, "win")

        mods, vk = GlobalHotkeyPreset.CTRL_SPACE.win32_spec
        self.assertEqual(mods & 0x0002, 0x0002)  # MOD_CONTROL
        self.assertEqual(vk, 0x20)  # VK_SPACE

        # Convert -> Images has 9 items -> paginated with back + More/Page 1
        p0 = resolve_wheel_items(RadialMode.CONVERT, FileCategory.IMAGE, page=0)
        p1 = resolve_wheel_items(RadialMode.CONVERT, FileCategory.IMAGE, page=1)
        self.assertEqual(p0[0].engine, "folder_back")
        self.assertEqual(p0[-1].engine, "page_nav")
        self.assertEqual(p0[-1].title, "More")
        self.assertEqual(p1[-1].title, "Page 1")

        # All root modes return <= 8 slices
        for mode in RadialMode:
            self.assertLessEqual(len(resolve_wheel_items(mode)), 8)

    def test_archive_formats_and_zip_slip_guard(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            base = Path(td)
            sample = base / "hello.txt"
            sample.write_text("hello windows", encoding="utf-8")

            for ext in ("zip", "tar", "tar.gz", "tar.bz2", "tar.xz"):
                arc = base / f"out.{ext}"
                archive_engine.compress([sample], arc, ext)
                output_verifier.verify_output(arc)
                dest = base / f"ext_{ext.replace('.', '_')}"
                archive_engine.extract(arc, dest)
                self.assertEqual((dest / "hello.txt").read_text(encoding="utf-8"), "hello windows")

            # Block Unix traversal and Windows drive-letter paths
            for bad_name in ("../evil.txt", "/etc/passwd", "C:/Windows/evil.dll", "dir/..\\evil.txt"):
                bad_zip = base / "bad.zip"
                with zipfile.ZipFile(bad_zip, "w") as zf:
                    zf.writestr(bad_name, "nope")
                with self.assertRaises(ConverterError):
                    archive_engine.extract(bad_zip, base / "bad_out")

    def test_document_fallbacks(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            base = Path(td)
            md = base / "note.md"
            md.write_text("# Lemonn\n\nHello **world**!", encoding="utf-8")

            html_out = base / "note.html"
            document_engine.convert_document(md, html_out, "html")
            html_content = html_out.read_text(encoding="utf-8")
            self.assertIn(">Lemonn</h1>", html_content)
            self.assertIn("<strong>world</strong>", html_content)

            txt_out = base / "note.txt"
            document_engine.convert_document(html_out, txt_out, "txt")
            self.assertIn("Lemonn", txt_out.read_text(encoding="utf-8"))

            rtf_out = base / "note.rtf"
            document_engine.convert_document(txt_out, rtf_out, "rtf")
            self.assertTrue(rtf_out.read_text(encoding="utf-8").startswith("{\\rtf1"))

    def test_sha256_base64_duplicate_and_safe_move(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            base = Path(td)
            hello = base / "hello.txt"
            hello.write_bytes(b"hello")
            self.assertEqual(
                actions_engine.compute_sha256_hex(hello),
                "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            )
            self.assertEqual(actions_engine.encode_base64(hello), "aGVsbG8=")

            dups = actions_engine.duplicate_files([hello])
            self.assertEqual(len(dups), 1)
            self.assertTrue(dups[0].exists())

            # Self-descendant guard
            folder = base / "folder"
            nested = folder / "nested"
            nested.mkdir(parents=True)
            moved, failures = actions_engine.move_files_safe([folder], nested)
            self.assertEqual(moved, [])
            self.assertTrue(any("itself" in f for f in failures))

            # Collision-safe move
            dst = base / "dest"
            dst.mkdir()
            (dst / "hello.txt").write_text("existing", encoding="utf-8")
            moved2, failures2 = actions_engine.move_files_safe([hello], dst)
            self.assertEqual(failures2, [])
            self.assertEqual(moved2[0].name, "hello (1).txt")

    def test_settings_and_history_persistence(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            base = Path(td)
            s_store = SettingsStore(base / "settings.json")
            s = s_store.load()
            self.assertFalse(s.has_completed_onboarding)
            s.has_completed_onboarding = True
            s.options.replace_original_recycle_bin = True
            s.global_hotkey = GlobalHotkeyPreset.CTRL_SHIFT_L.value
            s_store.save(s)

            loaded = s_store.load()
            self.assertTrue(loaded.has_completed_onboarding)
            self.assertTrue(loaded.options.replace_original_recycle_bin)
            self.assertEqual(loaded.global_hotkey, GlobalHotkeyPreset.CTRL_SHIFT_L.value)

            h_store = HistoryStore(base / "history.json")
            h_store.append(JobHistoryEntry("PNG", "heic", 1, True, "16:20"))
            self.assertEqual(len(h_store.load()), 1)
            self.assertEqual(h_store.load()[0].operation, "PNG")

    def test_make_unique_output_path(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            base = Path(td)
            (base / "a.png").write_bytes(b"1")
            nxt = make_unique_output_path("a", "", "png", base, overwrite=False)
            self.assertEqual(nxt.name, "a_2.png")
            same = make_unique_output_path("a", "", "png", base, overwrite=True)
            self.assertEqual(same.name, "a.png")

    def test_generate_ico_valid_header(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            ico = Path(td) / "AppIcon.ico"
            write_ico(ico)
            data = ico.read_bytes()
            reserved, ico_type, count = struct.unpack("<HHH", data[:6])
            self.assertEqual((reserved, ico_type, count), (0, 1, 7))
            self.assertGreater(len(data), 1000)

    def test_all_python_modules_compile(self) -> None:
        py_files = sorted(ROOT.rglob("*.py"))
        self.assertGreaterEqual(len(py_files), 15)
        for py_file in py_files:
            py_compile.compile(str(py_file), doraise=True)

    def test_updater_version_comparison(self) -> None:
        from lemonn_win.infrastructure.security_guard import is_trusted_update_url, verify_file_sha256
        from lemonn_win.infrastructure.updater import is_version_newer

        self.assertTrue(is_version_newer("v2.1.0", "2.0.0"))
        self.assertTrue(is_version_newer("2.0.1", "2.0.0"))
        self.assertFalse(is_version_newer("2.0.0", "2.0.0"))
        self.assertFalse(is_version_newer("v1.9.9", "2.0.0"))
        self.assertTrue(is_trusted_update_url("https://github.com/Radityaa06/Lemonn/releases/download/v2.2.0/LemonnSetup-x64.exe"))
        self.assertFalse(is_trusted_update_url("http://github.com/Radityaa06/Lemonn/releases/latest"))
        self.assertFalse(is_trusted_update_url("https://evil.example.com/LemonnSetup-x64.exe"))
        with tempfile.TemporaryDirectory() as td:
            p = Path(td) / "hello.txt"
            p.write_bytes(b"hello")
            self.assertTrue(verify_file_sha256(p, "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"))
            self.assertFalse(verify_file_sha256(p, "0" * 64))

    def test_full_sections_and_folder_drop_audit(self) -> None:
        from lemonn_win import __version__
        from lemonn_win.engines import coordinator
        from lemonn_win.models import ConversionOptions

        self.assertEqual(__version__, "1.0.2")
        valid_engines = {"folder_enter", "folder_back", "page_nav", "image", "pdf", "document", "video", "audio", "archive", "tool", "action"}

        # Audit every single section, folder, page, and recipe ID
        for mode in RadialMode:
            root_items = resolve_wheel_items(mode)
            self.assertLessEqual(len(root_items), 8)
            self.assertEqual(len({r.id for r in root_items}), len(root_items))
            for r in root_items:
                self.assertIn(r.engine, valid_engines)
                if r.engine == "folder_enter":
                    self.assertIsNotNone(r.folder)
                    for page in (0, 1):
                        sub = resolve_wheel_items(mode, r.folder, page=page)
                        self.assertLessEqual(len(sub), 8)
                        self.assertEqual(sub[0].engine, "folder_back")
                        for s in sub:
                            self.assertIn(s.engine, valid_engines)

        # Dropping a file onto root Convert -> Archives folder slice must work cleanly (regression test)
        with tempfile.TemporaryDirectory() as td:
            base = Path(td)
            sample = base / "doc.txt"
            sample.write_text("audit test", encoding="utf-8")
            arc_folder = next(r for r in resolve_wheel_items(RadialMode.CONVERT) if r.folder == FileCategory.ARCHIVE)
            outs, _ = coordinator.execute_recipe(arc_folder, [sample], ConversionOptions())
            self.assertEqual(len(outs), 1)
            self.assertTrue(outs[0].exists())
            self.assertEqual(outs[0].suffix.lower(), ".zip")

            # pdf_merge with 1 file must give clear error
            merge_recipe = next(r for r in resolve_wheel_items(RadialMode.TOOLS, FileCategory.PDF) if r.target == "pdf_merge")
            with self.assertRaises(ConverterError):
                coordinator.execute_recipe(merge_recipe, [sample], ConversionOptions())


if __name__ == "__main__":
    unittest.main()
