# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Lemonn for Windows 10 & 11 entry point: Tray icon, Win32 global hotkey, Shift+Drag, and Circle controller."""

from __future__ import annotations

import ctypes
from datetime import datetime
from pathlib import Path
import sys
import threading
from typing import Optional

from PySide6.QtCore import QAbstractNativeEventFilter, QMimeData, QTimer, QUrl, Signal, QObject
from PySide6.QtGui import QAction, QColor, QGuiApplication, QIcon, QPainter, QPixmap
from PySide6.QtWidgets import QApplication, QFileDialog, QMenu, QMessageBox, QSystemTrayIcon

from lemonn_win import __version__
from lemonn_win.engines import actions_engine, coordinator, metadata_engine
from lemonn_win.infrastructure import updater
from lemonn_win.infrastructure.history_store import HistoryStore
from lemonn_win.infrastructure.platform_win import (
    IS_WINDOWS,
    get_modifier_state,
    move_to_recycle_bin,
    open_default,
    open_terminal,
    register_global_hotkey_win32,
    reveal_in_explorer,
    set_launch_at_startup,
    unregister_global_hotkey_win32,
)
from lemonn_win.infrastructure.settings_store import SettingsStore, app_data_dir
from lemonn_win.models import (
    AppSettings,
    ConversionRecipe,
    GlobalHotkeyPreset,
    JobHistoryEntry,
    RadialMode,
)
from lemonn_win.ui.onboarding import OnboardingWindow
from lemonn_win.ui.radial_wheel import RadialWheelWidget
from lemonn_win.ui.settings_window import SettingsWindow


HOTKEY_ID = 0x4C4D


class WinHotkeyFilter(QAbstractNativeEventFilter):
    """Receives WM_HOTKEY (0x0312) from Win32 RegisterHotKey with zero admin rights."""

    WM_HOTKEY = 0x0312

    def __init__(self, on_trigger) -> None:
        super().__init__()
        self._on_trigger = on_trigger

    def nativeEventFilter(self, event_type, message):  # noqa: N802
        if IS_WINDOWS and event_type in (b"windows_generic_MSG", b"windows_dispatcher_MSG"):
            from ctypes import wintypes

            msg = wintypes.MSG.from_address(int(message))
            if msg.message == self.WM_HOTKEY and msg.wParam == HOTKEY_ID:
                self._on_trigger()
                return True, 0
        return False, 0


def make_lemonn_icon() -> QIcon:
    pm = QPixmap(64, 64)
    pm.fill(QColor(0, 0, 0, 0))
    p = QPainter(pm)
    p.setRenderHint(QPainter.RenderHint.Antialiasing, True)
    p.setBrush(QColor("#FAD02C"))
    p.setPen(QColor(0, 0, 0, 0))
    p.drawRoundedRect(4, 4, 56, 56, 15, 15)
    p.setBrush(QColor("#1F1F23"))
    p.drawEllipse(24, 24, 16, 16)
    p.setBrush(QColor("#2DBD5C"))
    p.drawEllipse(34, 8, 12, 6)
    p.end()
    return QIcon(pm)


class LemonnBridge(QObject):
    """Marshals background worker notifications safely back onto the Qt UI thread."""

    notify = Signal(str, str)  # (title, message)
    copy_text = Signal(str)
    reveal_paths = Signal(list)
    history_updated = Signal(object)  # JobHistoryEntry
    update_found = Signal(object, bool)  # (AvailableRelease, user_initiated)
    update_status = Signal(str)


class LemonnApp:
    def __init__(self, argv: list[str]) -> None:
        self.qt_app = QApplication(argv)
        self.qt_app.setApplicationName("Lemonn")
        self.qt_app.setOrganizationName("OpenSource")
        self.qt_app.setQuitOnLastWindowClosed(False)

        self.icon = make_lemonn_icon()
        self.qt_app.setWindowIcon(self.icon)

        self.settings_store = SettingsStore()
        self.history_store = HistoryStore()
        self.settings: AppSettings = self.settings_store.load()
        self.history = self.history_store.load()

        self.bridge = LemonnBridge()
        self.bridge.notify.connect(self._show_tray_toast)
        self.bridge.copy_text.connect(lambda txt: QGuiApplication.clipboard().setText(txt))
        self.bridge.reveal_paths.connect(reveal_in_explorer)
        self.bridge.history_updated.connect(self._append_history_on_ui_thread)
        self.bridge.update_found.connect(self._on_update_found)
        self.bridge.update_status.connect(lambda msg: self._show_tray_toast("Lemonn Updates", msg))
        self._available_release = None
        self._last_notified_tag: Optional[str] = None

        self.wheel = RadialWheelWidget(lambda: self.settings)
        self.wheel.recipe_triggered.connect(self._on_recipe_triggered)

        self.onboarding = OnboardingWindow(lambda: self.settings)
        self.onboarding.completed.connect(self._on_onboarding_completed)
        self.onboarding.startup_toggled.connect(self._set_startup)

        self.settings_window: Optional[SettingsWindow] = None

        self._log_path = app_data_dir() / "lemonn.log"
        self.tray = QSystemTrayIcon(self.icon, self.qt_app)
        self.tray.setToolTip("Lemonn — Local Radial File Converter")
        self.tray.activated.connect(self._on_tray_activated)
        self._rebuild_tray_menu()
        self.tray.show()

        # Global Win32 hotkey
        self._hk_filter = WinHotkeyFilter(self._toggle_wheel_hotkey)
        self.qt_app.installNativeEventFilter(self._hk_filter)
        self._register_hotkey()

        # Global Shift + Drag watcher (requires real >=18px drag motion so Shift+Click selection never pops Circle!)
        self._shift_drag_origin = None
        self._shift_drag_fired = False
        self._drag_timer = QTimer(self.qt_app)
        self._drag_timer.setInterval(55)
        self._drag_timer.timeout.connect(self._poll_shift_drag)
        self._drag_timer.start()

        # Periodic auto-update check (6s after launch + every 12h)
        if self.settings.auto_check_updates:
            QTimer.singleShot(6000, lambda: self._check_updates(user_initiated=False))
        self._update_timer = QTimer(self.qt_app)
        self._update_timer.setInterval(12 * 3600 * 1000)
        self._update_timer.timeout.connect(lambda: self.settings.auto_check_updates and self._check_updates(False))
        self._update_timer.start()

        # First-run check
        if not self.settings.has_completed_onboarding:
            self.onboarding.show()
            self.onboarding.raise_()
            self.onboarding.activateWindow()
        else:
            self.wheel.show_centered(RadialMode.CONVERT)

    def _register_hotkey(self) -> None:
        if not IS_WINDOWS:
            return
        hwnd = int(self.wheel.winId())
        unregister_global_hotkey_win32(hwnd, HOTKEY_ID)
        preset = GlobalHotkeyPreset(self.settings.global_hotkey)
        mods, vk = preset.win32_spec
        if preset != GlobalHotkeyPreset.DISABLED:
            ok = register_global_hotkey_win32(hwnd, HOTKEY_ID, mods, vk)
            if not ok:
                self._show_tray_toast(
                    "Lemonn Hotkey Conflict",
                    f"{preset.short_badge} is already used by another app. Pick another shortcut in Settings.",
                )

    def _toggle_wheel_hotkey(self) -> None:
        if self.wheel.isVisible():
            self.wheel.dismiss()
        else:
            self.wheel.show_at_cursor(self.wheel.mode)

    def _poll_shift_drag(self) -> None:
        if not self.settings.enable_shift_drag_wheel or self.wheel.isVisible():
            self._shift_drag_origin = None
            self._shift_drag_fired = False
            return
        from PySide6.QtGui import QCursor

        st = get_modifier_state()
        if st["shift"] and st["lbutton"]:
            pos = QCursor.pos()
            if self._shift_drag_origin is None:
                self._shift_drag_origin = pos
                self._shift_drag_fired = False
            elif not self._shift_drag_fired:
                dx = pos.x() - self._shift_drag_origin.x()
                dy = pos.y() - self._shift_drag_origin.y()
                if (dx * dx + dy * dy) >= (18 * 18):
                    self._shift_drag_fired = True
                    self.wheel.show_at_cursor(RadialMode.CONVERT)
        else:
            self._shift_drag_origin = None
            self._shift_drag_fired = False

    def _on_tray_activated(self, reason) -> None:
        if reason in (QSystemTrayIcon.ActivationReason.Trigger, QSystemTrayIcon.ActivationReason.DoubleClick):
            self._toggle_wheel_hotkey()

    def _rebuild_tray_menu(self) -> None:
        menu = QMenu()
        hk_badge = GlobalHotkeyPreset(self.settings.global_hotkey).short_badge
        open_act = QAction(f"Open Circle ({hk_badge})", menu)
        open_act.triggered.connect(lambda: self.wheel.show_centered(self.wheel.mode))
        menu.addAction(open_act)

        conv_act = QAction("Convert  (Shift + Ctrl)", menu)
        conv_act.triggered.connect(lambda: self.wheel.show_centered(RadialMode.CONVERT))
        tools_act = QAction("Tools  (Shift + Alt)", menu)
        tools_act.triggered.connect(lambda: self.wheel.show_centered(RadialMode.TOOLS))
        act_act = QAction("Actions  (Shift + Win)", menu)
        act_act.triggered.connect(lambda: self.wheel.show_centered(RadialMode.ACTIONS))
        menu.addAction(conv_act)
        menu.addAction(tools_act)
        menu.addAction(act_act)

        if self.history:
            menu.addSeparator()
            for entry in self.history[:4]:
                mark = "✓" if entry.succeeded else "✗"
                h_act = QAction(f"{mark} {entry.operation} ({entry.item_count} · .{entry.file_extension})", menu)
                h_act.setEnabled(False)
                menu.addAction(h_act)

        menu.addSeparator()
        if self._available_release is not None:
            upd_act = QAction(f"Update Available: {self._available_release.tag_name}", menu)
            upd_act.triggered.connect(lambda: self._prompt_install_update(self._available_release))
            menu.addAction(upd_act)
        check_act = QAction(f"Check for Updates (v{__version__})", menu)
        check_act.triggered.connect(lambda: self._check_updates(user_initiated=True))
        guide_act = QAction("Welcome Guide...", menu)
        guide_act.triggered.connect(self._open_guide)
        settings_act = QAction("Settings...", menu)
        settings_act.triggered.connect(self._open_settings)
        quit_act = QAction("Quit Lemonn", menu)
        quit_act.triggered.connect(self.qt_app.quit)
        menu.addAction(check_act)
        menu.addAction(guide_act)
        menu.addAction(settings_act)
        menu.addAction(quit_act)
        self.tray.setContextMenu(menu)

    def _open_guide(self) -> None:
        self.onboarding.show()
        self.onboarding.raise_()
        self.onboarding.activateWindow()

    def _open_settings(self) -> None:
        if self.settings_window is None:
            self.settings_window = SettingsWindow(self.settings)
            self.settings_window.settings_changed.connect(self._apply_settings)
            self.settings_window.replay_guide.connect(self._open_guide)
            self.settings_window.check_updates_requested.connect(lambda: self._check_updates(user_initiated=True))
            self.settings_window.install_local_update_requested.connect(self._install_local_update)
        self.settings_window.show()
        self.settings_window._center_and_clamp_to_screen()
        self.settings_window.raise_()
        self.settings_window.activateWindow()

    def _check_updates(self, user_initiated: bool) -> None:
        def _worker() -> None:
            try:
                rel = updater.check_for_updates(current_version=__version__)
                if rel is not None:
                    self.bridge.update_found.emit(rel, user_initiated)
                elif user_initiated:
                    self.bridge.update_status.emit(f"You're up to date (v{__version__}).")
            except Exception as exc:
                if user_initiated:
                    self.bridge.update_status.emit(f"Update check failed: {exc}")

        threading.Thread(target=_worker, daemon=True).start()

    def _install_local_update(self) -> None:
        picked, _ = QFileDialog.getOpenFileName(
            None,
            "Select Lemonn Installer",
            "",
            "Lemonn Installer (*.exe);;All Files (*.*)",
        )
        if not picked:
            return
        try:
            self._show_tray_toast("Lemonn Updates", "Installing update silently and restarting...")
            updater.install_local_package(Path(picked), silent=True)
        except Exception as exc:
            self._show_tray_toast("Lemonn — Error", str(exc))

    def _on_update_found(self, release, user_initiated: bool) -> None:
        self._available_release = release
        self._rebuild_tray_menu()
        if not user_initiated and self.settings.silent_auto_update and release.download_url:
            self._last_notified_tag = release.tag_name
            self._show_tray_toast(
                f"Updating Lemonn to {release.tag_name}",
                "Downloading and installing silently in the background...",
            )
            def _silent_dl() -> None:
                try:
                    updater.download_and_launch_update(release, silent=True)
                except Exception as exc:
                    self.bridge.update_status.emit(f"Auto-update failed: {exc}")
            threading.Thread(target=_silent_dl, daemon=True).start()
            return
        if user_initiated or self._last_notified_tag != release.tag_name:
            self._last_notified_tag = release.tag_name
            self._show_tray_toast(
                f"Lemonn {release.tag_name} Available",
                "Click 'Update Available' in the tray menu to download and install.",
            )
            if user_initiated:
                self._prompt_install_update(release)

    def _prompt_install_update(self, release) -> None:
        if release is None:
            return
        reply = QMessageBox.question(
            None,
            f"Lemonn {release.tag_name} Available",
            f"A new version ({release.tag_name}) is available. Current version: v{__version__}.\n\nDownload and install silently now?",
            QMessageBox.StandardButton.Yes | QMessageBox.StandardButton.No,
        )
        if reply == QMessageBox.StandardButton.Yes:
            self._show_tray_toast("Lemonn Updates", f"Downloading {release.tag_name}...")
            def _dl() -> None:
                try:
                    updater.download_and_launch_update(release, silent=True)
                except Exception as exc:
                    self.bridge.update_status.emit(f"Update download failed: {exc}")
            threading.Thread(target=_dl, daemon=True).start()

    def _apply_settings(self, updated: AppSettings) -> None:
        prev_startup = self.settings.launch_at_startup
        self.settings = updated
        self.settings_store.save(updated)
        self._register_hotkey()
        if updated.launch_at_startup != prev_startup:
            set_launch_at_startup(updated.launch_at_startup)
        self._rebuild_tray_menu()

    def _set_startup(self, enabled: bool) -> None:
        self.settings.launch_at_startup = enabled
        self.settings_store.save(self.settings)
        set_launch_at_startup(enabled)

    def _on_onboarding_completed(self, open_circle: bool) -> None:
        self.settings.has_completed_onboarding = True
        self.settings_store.save(self.settings)
        if open_circle:
            self.wheel.show_centered(RadialMode.CONVERT)

    def _on_recipe_triggered(self, recipe: ConversionRecipe, paths: list[Path]) -> None:
        if not paths:
            picked, _ = QFileDialog.getOpenFileNames(None, f"Select file(s) for {recipe.title}")
            paths = [Path(p) for p in picked]
            if not paths:
                return

        if recipe.engine == "action":
            self._run_action(recipe, paths)
            return

        def _worker() -> None:
            try:
                outputs, msg = coordinator.execute_recipe(
                    recipe,
                    paths,
                    self.settings.options,
                    on_copy_text=lambda txt: self.bridge.copy_text.emit(txt),
                )
                self._record_history(recipe.title, paths[0].suffix.lstrip(".") or "file", len(paths), True)
                self.bridge.notify.emit("Lemonn", msg)
                if outputs and self.settings.options.reveal_in_explorer_on_finish:
                    self.bridge.reveal_paths.emit(outputs)
            except Exception as exc:
                self._record_history(recipe.title, paths[0].suffix.lstrip(".") or "file", len(paths), False)
                self.bridge.notify.emit("Lemonn — Error", str(exc))

        threading.Thread(target=_worker, daemon=True).start()

    def _run_action(self, recipe: ConversionRecipe, paths: list[Path]) -> None:
        act = recipe.target
        cb = QGuiApplication.clipboard()
        try:
            if act == "copy_files":
                mime = QMimeData()
                mime.setUrls([QUrl.fromLocalFile(str(p)) for p in paths])
                cb.setMimeData(mime)
                msg = f"Copied {len(paths)} file reference(s)"
            elif act == "copy_path":
                cb.setText("\n".join(str(p) for p in paths))
                msg = f"Copied {len(paths)} path(s)"
            elif act == "copy_name":
                cb.setText("\n".join(p.name for p in paths))
                msg = f"Copied {len(paths)} filename(s)"
            elif act == "copy_folder":
                cb.setText("\n".join(sorted({str(p.parent) for p in paths})))
                msg = "Copied parent folder path"
            elif act == "copy_sha256":
                lines = [
                    f"{actions_engine.compute_sha256_hex(p)}  {p.name}" if len(paths) > 1 else actions_engine.compute_sha256_hex(p)
                    for p in paths
                ]
                cb.setText("\n".join(lines))
                msg = "Copied SHA-256 hash"
            elif act == "copy_base64":
                b64 = actions_engine.encode_base64(paths[0])
                cb.setText(b64)
                msg = f"Copied Base64 ({len(b64)} chars)"
            elif act == "duplicate":
                created = actions_engine.duplicate_files(paths)
                msg = f"Duplicated {len(created)} item(s)"
            elif act == "move":
                dest = QFileDialog.getExistingDirectory(None, "Move selected item(s) to...")
                if not dest:
                    return
                moved, failures = actions_engine.move_files_safe(paths, Path(dest))
                msg = f"Moved {len(moved)} item(s)" if not failures else f"Moved {len(moved)}, failed: {failures[0]}"
            elif act == "reveal":
                reveal_in_explorer(paths)
                msg = "Revealed in File Explorer"
            elif act == "trash":
                for p in paths:
                    move_to_recycle_bin(p)
                msg = f"Moved {len(paths)} item(s) to Recycle Bin"
            elif act == "open_default":
                open_default(paths[0])
                msg = f"Opened {paths[0].name}"
            elif act == "terminal":
                open_terminal(paths[0])
                msg = f"Opened terminal at {paths[0].parent.name}"
            elif act == "get_info":
                entries = metadata_engine.inspect_metadata(paths[0])
                detail = "\n".join(f"{k}: {v}" for k, v in entries[:30])
                QMessageBox.information(None, f"Properties — {paths[0].name}", detail or "No metadata found.")
                msg = f"Inspected {paths[0].name}"
            else:
                msg = f"Unknown action: {act}"
            self._record_history(recipe.title, paths[0].suffix.lstrip(".") or "item", len(paths), True)
            self._show_tray_toast("Lemonn", msg)
        except Exception as exc:
            self._record_history(recipe.title, paths[0].suffix.lstrip(".") or "item", len(paths), False)
            self._show_tray_toast("Lemonn — Error", str(exc))

    def _record_history(self, operation: str, ext: str, count: int, succeeded: bool) -> None:
        entry = JobHistoryEntry(
            operation=operation,
            file_extension=ext,
            item_count=count,
            succeeded=succeeded,
            timestamp=datetime.now().strftime("%H:%M"),
        )
        self.bridge.history_updated.emit(entry)

    def _append_history_on_ui_thread(self, entry: JobHistoryEntry) -> None:
        self.history = self.history_store.append(entry)
        self._rebuild_tray_menu()

    def _log_event(self, level: str, message: str) -> None:
        try:
            ts = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
            with self._log_path.open("a", encoding="utf-8") as fh:
                fh.write(f"[{ts}] {level}: {message}\n")
        except OSError:
            pass

    def _show_tray_toast(self, title: str, message: str) -> None:
        is_error = "error" in title.lower() or "conflict" in title.lower()
        self._log_event("ERROR" if is_error else "INFO", f"{title}: {message}")
        self.tray.showMessage(title, message, self.icon, 4000)
        # Windows Focus Assist silently swallows tray toasts — show a crisp dialog for real errors!
        if "error" in title.lower():
            QMessageBox.warning(None, title, message)

    def run(self) -> int:
        # Handle files passed via Explorer "Send To -> Lemonn"
        if len(sys.argv) > 1:
            cli_paths = [Path(arg) for arg in sys.argv[1:] if Path(arg).exists()]
            if cli_paths:
                self.wheel.show_at_cursor(RadialMode.CONVERT, cli_paths)
        return self.qt_app.exec()


def main() -> int:
    app = LemonnApp(sys.argv)
    return app.run()


if __name__ == "__main__":
    raise SystemExit(main())
