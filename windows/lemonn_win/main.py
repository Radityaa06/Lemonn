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
from PySide6.QtWidgets import QApplication, QFileDialog, QMenu, QSystemTrayIcon

from lemonn_win.engines import actions_engine, coordinator, metadata_engine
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
from lemonn_win.infrastructure.settings_store import SettingsStore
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
    p.setBrush(QColor("#18181C"))
    p.setPen(QColor(255, 255, 255, 36))
    p.drawRoundedRect(4, 4, 56, 56, 14, 14)
    p.setBrush(QColor(0, 0, 0, 0))
    p.setPen(QColor(250, 208, 44, 80))
    p.drawEllipse(13, 13, 38, 38)
    p.setBrush(QColor("#FAD02C"))
    p.setPen(QColor(0, 0, 0, 0))
    for dx, dy in ((32, 22), (42, 32), (32, 42), (22, 32)):
        p.drawEllipse(dx - 5, dy - 5, 10, 10)
    p.end()
    return QIcon(pm)


class LemonnBridge(QObject):
    """Marshals background worker notifications safely back onto the Qt UI thread."""

    notify = Signal(str, str)  # (title, message)
    copy_text = Signal(str)
    reveal_paths = Signal(list)
    history_updated = Signal(object)  # JobHistoryEntry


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

        self.wheel = RadialWheelWidget(lambda: self.settings)
        self.wheel.recipe_triggered.connect(self._on_recipe_triggered)

        self.onboarding = OnboardingWindow(lambda: self.settings)
        self.onboarding.completed.connect(self._on_onboarding_completed)
        self.onboarding.startup_toggled.connect(self._set_startup)

        self.settings_window: Optional[SettingsWindow] = None

        self.tray = QSystemTrayIcon(self.icon, self.qt_app)
        self.tray.setToolTip("Lemonn — Local Radial File Converter")
        self.tray.activated.connect(self._on_tray_activated)
        self._rebuild_tray_menu()
        self.tray.show()

        # Global Win32 hotkey
        self._hk_filter = WinHotkeyFilter(self._toggle_wheel_hotkey)
        self.qt_app.installNativeEventFilter(self._hk_filter)
        self._register_hotkey()

        # Global Shift + Drag watcher (low-CPU poll, zero DLL injection hooks)
        self._was_shift_dragging = False
        self._drag_timer = QTimer(self.qt_app)
        self._drag_timer.setInterval(80)
        self._drag_timer.timeout.connect(self._poll_shift_drag)
        self._drag_timer.start()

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
            register_global_hotkey_win32(hwnd, HOTKEY_ID, mods, vk)

    def _toggle_wheel_hotkey(self) -> None:
        if self.wheel.isVisible():
            self.wheel.dismiss()
        else:
            self.wheel.show_at_cursor(self.wheel.mode)

    def _poll_shift_drag(self) -> None:
        if not self.settings.enable_shift_drag_wheel or self.wheel.isVisible():
            return
        st = get_modifier_state()
        is_shift_drag = st["shift"] and st["lbutton"]
        if is_shift_drag and not self._was_shift_dragging:
            self.wheel.show_at_cursor(RadialMode.CONVERT)
        self._was_shift_dragging = is_shift_drag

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
        guide_act = QAction("Welcome Guide...", menu)
        guide_act.triggered.connect(self._open_guide)
        settings_act = QAction("Settings...", menu)
        settings_act.triggered.connect(self._open_settings)
        quit_act = QAction("Quit Lemonn", menu)
        quit_act.triggered.connect(self.qt_app.quit)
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
        self.settings_window.show()
        self.settings_window.raise_()
        self.settings_window.activateWindow()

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
                msg = "\n".join(f"{k}: {v}" for k, v in entries[:6])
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

    def _show_tray_toast(self, title: str, message: str) -> None:
        self.tray.showMessage(title, message, self.icon, 3500)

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
