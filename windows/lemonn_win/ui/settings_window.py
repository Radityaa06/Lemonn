# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Compact tabbed Settings window designed to fit cleanly on all Windows 10/11 laptops & DPI scales."""

from __future__ import annotations

from PySide6.QtCore import Qt, Signal
from PySide6.QtGui import QGuiApplication
from PySide6.QtWidgets import (
    QApplication,
    QCheckBox,
    QComboBox,
    QFileDialog,
    QFormLayout,
    QHBoxLayout,
    QLabel,
    QLineEdit,
    QPushButton,
    QScrollArea,
    QTabWidget,
    QVBoxLayout,
    QWidget,
)

from lemonn_win import __version__
from lemonn_win.engines.external_tools import tools
from lemonn_win.models import (
    AppSettings,
    GlobalHotkeyPreset,
    OutputDestination,
    SectionModifierChoice,
)


class SettingsWindow(QWidget):
    settings_changed = Signal(object)  # AppSettings
    replay_guide = Signal()
    check_updates_requested = Signal()
    install_local_update_requested = Signal()

    def __init__(self, settings: AppSettings, parent: QWidget | None = None) -> None:
        super().__init__(parent)
        self._settings = settings
        self.setWindowTitle(f"Lemonn Settings (v{__version__})")
        self.setMinimumSize(460, 380)
        self.resize(520, 440)
        self.setStyleSheet("""
            QWidget { background: #18181B; color: #F5F5F7; font-family: 'Segoe UI', sans-serif; font-size: 12px; }
            QTabWidget::pane {
                border: 1px solid rgba(255,255,255,0.10); border-radius: 8px;
                background: #1C1C20; padding: 6px;
            }
            QTabBar::tab {
                background: transparent; color: #A1A1AA;
                padding: 7px 14px; border-bottom: 2px solid transparent; font-weight: 600;
            }
            QTabBar::tab:selected { color: #FAD02C; border-bottom: 2px solid #FAD02C; }
            QTabBar::tab:hover { color: #FFFFFF; }
            QComboBox, QLineEdit {
                background: #25252B; border: 1px solid rgba(255,255,255,0.14);
                border-radius: 5px; padding: 5px 8px; min-height: 20px;
            }
            QPushButton {
                background: #2A2A31; border: 1px solid rgba(255,255,255,0.14);
                border-radius: 6px; padding: 6px 12px; font-weight: 500;
            }
            QPushButton:hover { background: #34343D; }
            QPushButton#accent { background: #FAD02C; color: #111113; border: none; font-weight: 600; }
            QPushButton#accent:hover { background: #FFE055; }
            QScrollArea { border: none; background: transparent; }
            QLabel#muted { color: #9E9EA8; font-size: 11px; }
        """)

        root = QVBoxLayout(self)
        root.setContentsMargins(14, 12, 14, 12)
        root.setSpacing(10)

        self._tabs = QTabWidget()
        self._tabs.addTab(self._build_general_tab(settings), "General")
        self._tabs.addTab(self._build_controls_tab(settings), "Controls")
        self._tabs.addTab(self._build_output_tab(settings), "Output")
        self._tabs.addTab(self._build_tools_tab(), "Power-Ups")
        root.addWidget(self._tabs, 1)

        # Compact bottom footer
        footer = QHBoxLayout()
        footer.setSpacing(8)
        ver_lbl = QLabel(f"v{__version__} · © Jyothi Raditya C")
        ver_lbl.setObjectName("muted")
        footer.addWidget(ver_lbl)
        footer.addStretch(1)

        guide_btn = QPushButton("Welcome Guide")
        guide_btn.clicked.connect(self.replay_guide.emit)
        footer.addWidget(guide_btn)

        close_btn = QPushButton("Done")
        close_btn.setObjectName("accent")
        close_btn.clicked.connect(self.close)
        footer.addWidget(close_btn)
        root.addLayout(footer)

        self._center_and_clamp_to_screen()

    def _center_and_clamp_to_screen(self) -> None:
        screen = QApplication.primaryScreen()
        if not screen:
            return
        avail = screen.availableGeometry()
        w = min(self.width(), max(420, avail.width() - 40))
        h = min(self.height(), max(340, avail.height() - 60))
        self.resize(w, h)
        self.move(avail.center().x() - w // 2, avail.center().y() - h // 2)

    def _wrap_scroll(self, inner: QWidget) -> QScrollArea:
        scroll = QScrollArea()
        scroll.setWidgetResizable(True)
        scroll.setHorizontalScrollBarPolicy(Qt.ScrollBarPolicy.ScrollBarAlwaysOff)
        scroll.setWidget(inner)
        return scroll

    def _build_general_tab(self, settings: AppSettings) -> QWidget:
        page = QWidget()
        form = QFormLayout(page)
        form.setContentsMargins(14, 14, 14, 14)
        form.setSpacing(12)

        self._hotkey_combo = QComboBox()
        for preset in GlobalHotkeyPreset:
            self._hotkey_combo.addItem(preset.display_name, preset.value)
        self._hotkey_combo.setCurrentIndex(max(0, self._hotkey_combo.findData(settings.global_hotkey)))
        self._hotkey_combo.currentIndexChanged.connect(self._emit_update)
        form.addRow("Toggle Circle:", self._hotkey_combo)

        self._startup_cb = QCheckBox("Launch Lemonn at Windows login")
        self._startup_cb.setChecked(settings.launch_at_startup)
        self._startup_cb.toggled.connect(self._emit_update)
        form.addRow("", self._startup_cb)

        self._shift_drag_cb = QCheckBox("Open Circle on Shift + Drag in File Explorer")
        self._shift_drag_cb.setChecked(settings.enable_shift_drag_wheel)
        self._shift_drag_cb.toggled.connect(self._emit_update)
        form.addRow("", self._shift_drag_cb)

        self._auto_update_cb = QCheckBox("Automatically check for updates and notify")
        self._auto_update_cb.setChecked(settings.auto_check_updates)
        self._auto_update_cb.toggled.connect(self._emit_update)
        form.addRow("", self._auto_update_cb)

        self._silent_update_cb = QCheckBox("Install updates silently in background")
        self._silent_update_cb.setChecked(settings.silent_auto_update)
        self._silent_update_cb.toggled.connect(self._emit_update)
        form.addRow("", self._silent_update_cb)

        upd_row = QHBoxLayout()
        upd_btn = QPushButton("Check Now")
        upd_btn.clicked.connect(self.check_updates_requested.emit)
        local_btn = QPushButton("Install From File...")
        local_btn.clicked.connect(self.install_local_update_requested.emit)
        upd_row.addWidget(upd_btn)
        upd_row.addWidget(local_btn)
        upd_row.addStretch(1)
        upd_wrap = QWidget()
        upd_wrap.setLayout(upd_row)
        form.addRow("Updates:", upd_wrap)

        tip = QLabel("Tip: If Ctrl+Space is used by another app (like IME or PowerToys), choose Ctrl+Shift+L or Alt+Space above.")
        tip.setObjectName("muted")
        tip.setWordWrap(True)
        form.addRow("", tip)
        return self._wrap_scroll(page)

    def _build_controls_tab(self, settings: AppSettings) -> QWidget:
        page = QWidget()
        form = QFormLayout(page)
        form.setContentsMargins(14, 14, 14, 14)
        form.setSpacing(12)

        self._conv_mod = self._make_mod_combo(settings.convert_modifier)
        self._tools_mod = self._make_mod_combo(settings.tools_modifier)
        self._act_mod = self._make_mod_combo(settings.actions_modifier)
        form.addRow("Convert (Shift +):", self._conv_mod)
        form.addRow("Tools (Shift +):", self._tools_mod)
        form.addRow("Actions (Shift +):", self._act_mod)

        note = QLabel(
            "Inside the Circle:\n"
            "• 1 / 2 / 3 or Tab switches sections\n"
            "• M or Space flips pages when > 8 items\n"
            "• Arrow keys + Enter runs highlighted slice\n"
            "• Backspace or Esc goes back / closes"
        )
        note.setObjectName("muted")
        note.setWordWrap(True)
        form.addRow("", note)
        return self._wrap_scroll(page)

    def _build_output_tab(self, settings: AppSettings) -> QWidget:
        page = QWidget()
        form = QFormLayout(page)
        form.setContentsMargins(14, 14, 14, 14)
        form.setSpacing(11)

        self._dest_combo = QComboBox()
        for d in OutputDestination:
            self._dest_combo.addItem(d.label, d.value)
        self._dest_combo.setCurrentIndex(max(0, self._dest_combo.findData(settings.options.output_destination)))
        self._dest_combo.currentIndexChanged.connect(self._on_dest_changed)
        form.addRow("Destination:", self._dest_combo)

        folder_row = QHBoxLayout()
        self._custom_folder_edit = QLineEdit(settings.options.custom_output_folder)
        self._custom_folder_edit.setPlaceholderText("Choose custom folder...")
        self._custom_folder_edit.textChanged.connect(self._emit_update)
        browse_btn = QPushButton("Browse...")
        browse_btn.clicked.connect(self._browse_folder)
        folder_row.addWidget(self._custom_folder_edit, 1)
        folder_row.addWidget(browse_btn)
        self._folder_row_widget = QWidget()
        self._folder_row_widget.setLayout(folder_row)
        self._folder_row_widget.setVisible(settings.options.output_destination == OutputDestination.CUSTOM.value)
        form.addRow("Folder:", self._folder_row_widget)

        self._suffix_edit = QLineEdit(settings.options.filename_suffix)
        self._suffix_edit.setPlaceholderText("e.g. _converted (optional)")
        self._suffix_edit.textChanged.connect(self._emit_update)
        form.addRow("Suffix:", self._suffix_edit)

        self._overwrite_cb = QCheckBox("Overwrite existing files")
        self._overwrite_cb.setChecked(settings.options.overwrite_existing)
        self._overwrite_cb.toggled.connect(self._emit_update)
        form.addRow("", self._overwrite_cb)

        self._recycle_cb = QCheckBox("Move original to Recycle Bin after verified conversion")
        self._recycle_cb.setChecked(settings.options.replace_original_recycle_bin)
        self._recycle_cb.toggled.connect(self._emit_update)
        form.addRow("", self._recycle_cb)

        self._reveal_cb = QCheckBox("Reveal output files in File Explorer")
        self._reveal_cb.setChecked(settings.options.reveal_in_explorer_on_finish)
        self._reveal_cb.toggled.connect(self._emit_update)
        form.addRow("", self._reveal_cb)
        return self._wrap_scroll(page)

    def _build_tools_tab(self) -> QWidget:
        page = QWidget()
        self._tools_layout = QVBoxLayout(page)
        self._tools_layout.setContentsMargins(12, 12, 12, 12)
        self._tools_layout.setSpacing(8)
        self._populate_tools_list()
        return self._wrap_scroll(page)

    def _populate_tools_list(self) -> None:
        while self._tools_layout.count():
            item = self._tools_layout.takeAt(0)
            if item.widget():
                item.widget().deleteLater()

        intro = QLabel("Core image, PDF, archive, and OCR tools work offline. These free tools unlock extra formats:")
        intro.setObjectName("muted")
        intro.setWordWrap(True)
        self._tools_layout.addWidget(intro)

        missing_ids: list[str] = []
        for st in tools.statuses():
            row = QWidget()
            row.setStyleSheet("background: #232329; border-radius: 6px;")
            rl = QHBoxLayout(row)
            rl.setContentsMargins(10, 7, 10, 7)
            info = QVBoxLayout()
            info.setSpacing(1)
            title = QLabel(f"<b>{st.name}</b>")
            sub = QLabel(st.unlocks)
            sub.setObjectName("muted")
            sub.setWordWrap(True)
            info.addWidget(title)
            info.addWidget(sub)
            rl.addLayout(info, 1)

            badge = QLabel("Installed" if st.is_installed else "Missing")
            col = "#57E085" if st.is_installed else "#A1A1AA"
            badge.setStyleSheet(f"color: {col}; font-weight: 600; font-size: 11px;")
            rl.addWidget(badge)
            self._tools_layout.addWidget(row)
            if not st.is_installed:
                missing_ids.append(st.winget_id)

        actions = QHBoxLayout()
        refresh_btn = QPushButton("Refresh")
        refresh_btn.clicked.connect(self._refresh_tools)
        actions.addWidget(refresh_btn)
        actions.addStretch(1)
        if missing_ids:
            winget_cmd = " && ".join(f"winget install -e --id {wid}" for wid in missing_ids)
            copy_btn = QPushButton("Copy winget Command")
            copy_btn.setObjectName("accent")
            copy_btn.clicked.connect(lambda: QGuiApplication.clipboard().setText(winget_cmd))
            actions.addWidget(copy_btn)
        self._tools_layout.addLayout(actions)
        self._tools_layout.addStretch(1)

    def _refresh_tools(self) -> None:
        tools.refresh()
        self._populate_tools_list()

    def _on_dest_changed(self) -> None:
        is_custom = self._dest_combo.currentData() == OutputDestination.CUSTOM.value
        self._folder_row_widget.setVisible(is_custom)
        self._emit_update()

    def _browse_folder(self) -> None:
        chosen = QFileDialog.getExistingDirectory(self, "Choose Default Output Folder")
        if chosen:
            self._custom_folder_edit.setText(chosen)

    def _make_mod_combo(self, selected: str) -> QComboBox:
        combo = QComboBox()
        for choice in SectionModifierChoice:
            combo.addItem(choice.label, choice.value)
        combo.setCurrentIndex(max(0, combo.findData(selected)))
        combo.currentIndexChanged.connect(self._emit_update)
        return combo

    def _emit_update(self) -> None:
        self._settings.global_hotkey = self._hotkey_combo.currentData()
        self._settings.launch_at_startup = self._startup_cb.isChecked()
        self._settings.enable_shift_drag_wheel = self._shift_drag_cb.isChecked()
        self._settings.auto_check_updates = self._auto_update_cb.isChecked()
        self._settings.silent_auto_update = self._silent_update_cb.isChecked()
        self._settings.convert_modifier = self._conv_mod.currentData()
        self._settings.tools_modifier = self._tools_mod.currentData()
        self._settings.actions_modifier = self._act_mod.currentData()
        self._settings.options.output_destination = self._dest_combo.currentData()
        self._settings.options.custom_output_folder = self._custom_folder_edit.text().strip()
        self._settings.options.filename_suffix = self._suffix_edit.text()
        self._settings.options.overwrite_existing = self._overwrite_cb.isChecked()
        self._settings.options.replace_original_recycle_bin = self._recycle_cb.isChecked()
        self._settings.options.reveal_in_explorer_on_finish = self._reveal_cb.isChecked()
        self.settings_changed.emit(self._settings)
