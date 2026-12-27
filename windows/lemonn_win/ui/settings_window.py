# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Settings, optional winget tools detection, and guide replay window."""

from __future__ import annotations

from typing import Callable

from PySide6.QtCore import Signal
from PySide6.QtGui import QGuiApplication
from PySide6.QtWidgets import (
    QCheckBox,
    QComboBox,
    QFormLayout,
    QGroupBox,
    QHBoxLayout,
    QLabel,
    QLineEdit,
    QPushButton,
    QVBoxLayout,
    QWidget,
)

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

    def __init__(self, settings: AppSettings, parent: QWidget | None = None) -> None:
        super().__init__(parent)
        self._settings = settings
        self.setWindowTitle("Lemonn Settings")
        self.setFixedWidth(560)
        self.setStyleSheet("""
            QWidget { background: #18181B; color: #F5F5F7; font-family: 'Segoe UI', sans-serif; font-size: 12.5px; }
            QGroupBox {
                border: 1px solid rgba(255,255,255,0.12); border-radius: 8px;
                margin-top: 12px; padding: 12px; font-weight: 600;
            }
            QGroupBox::title { subcontrol-origin: margin; left: 10px; padding: 0 4px; color: #FAD02C; }
            QComboBox, QLineEdit {
                background: #232328; border: 1px solid rgba(255,255,255,0.14);
                border-radius: 5px; padding: 5px 8px;
            }
            QPushButton {
                background: #2A2A30; border: 1px solid rgba(255,255,255,0.14);
                border-radius: 6px; padding: 6px 12px;
            }
            QPushButton#accent { background: #FAD02C; color: #111; border: none; font-weight: 600; }
        """)

        layout = QVBoxLayout(self)
        layout.setContentsMargins(18, 16, 18, 16)
        layout.setSpacing(12)

        # Hotkey group
        hk_box = QGroupBox("Instant Open & Startup")
        hk_form = QFormLayout(hk_box)
        self._hotkey_combo = QComboBox()
        for preset in GlobalHotkeyPreset:
            self._hotkey_combo.addItem(preset.display_name, preset.value)
        self._hotkey_combo.setCurrentIndex(max(0, self._hotkey_combo.findData(settings.global_hotkey)))
        self._hotkey_combo.currentIndexChanged.connect(self._emit_update)
        hk_form.addRow("Toggle Circle Anywhere:", self._hotkey_combo)

        self._startup_cb = QCheckBox("Launch Lemonn at Windows login")
        self._startup_cb.setChecked(settings.launch_at_startup)
        self._startup_cb.toggled.connect(self._emit_update)
        hk_form.addRow("", self._startup_cb)

        self._shift_drag_cb = QCheckBox("Open Circle when holding Shift + Drag in File Explorer")
        self._shift_drag_cb.setChecked(settings.enable_shift_drag_wheel)
        self._shift_drag_cb.toggled.connect(self._emit_update)
        hk_form.addRow("", self._shift_drag_cb)

        self._auto_update_cb = QCheckBox("Automatically check for updates and notify")
        self._auto_update_cb.setChecked(settings.auto_check_updates)
        self._auto_update_cb.toggled.connect(self._emit_update)
        hk_form.addRow("", self._auto_update_cb)
        layout.addWidget(hk_box)

        # Section switchers
        mod_box = QGroupBox("Shift-Guarded Section Switching")
        mod_form = QFormLayout(mod_box)
        self._conv_mod = self._make_mod_combo(settings.convert_modifier)
        self._tools_mod = self._make_mod_combo(settings.tools_modifier)
        self._act_mod = self._make_mod_combo(settings.actions_modifier)
        mod_form.addRow("Convert (Shift + ...):", self._conv_mod)
        mod_form.addRow("Tools (Shift + ...):", self._tools_mod)
        mod_form.addRow("Actions (Shift + ...):", self._act_mod)
        layout.addWidget(mod_box)

        # Output defaults
        out_box = QGroupBox("Output Defaults")
        out_form = QFormLayout(out_box)
        self._dest_combo = QComboBox()
        for d in OutputDestination:
            self._dest_combo.addItem(d.label, d.value)
        self._dest_combo.setCurrentIndex(max(0, self._dest_combo.findData(settings.options.output_destination)))
        self._dest_combo.currentIndexChanged.connect(self._emit_update)
        out_form.addRow("Destination:", self._dest_combo)

        self._suffix_edit = QLineEdit(settings.options.filename_suffix)
        self._suffix_edit.setPlaceholderText("e.g. _converted (optional)")
        self._suffix_edit.textChanged.connect(self._emit_update)
        out_form.addRow("Filename Suffix:", self._suffix_edit)

        self._overwrite_cb = QCheckBox("Overwrite existing files")
        self._overwrite_cb.setChecked(settings.options.overwrite_existing)
        self._overwrite_cb.toggled.connect(self._emit_update)
        out_form.addRow("", self._overwrite_cb)

        self._recycle_cb = QCheckBox("Move original to Recycle Bin after verified conversion")
        self._recycle_cb.setChecked(settings.options.replace_original_recycle_bin)
        self._recycle_cb.toggled.connect(self._emit_update)
        out_form.addRow("", self._recycle_cb)

        self._reveal_cb = QCheckBox("Reveal output files in File Explorer")
        self._reveal_cb.setChecked(settings.options.reveal_in_explorer_on_finish)
        self._reveal_cb.toggled.connect(self._emit_update)
        out_form.addRow("", self._reveal_cb)
        layout.addWidget(out_box)

        # Optional Windows winget tools
        tools_box = QGroupBox("Optional Free Power-Ups (winget)")
        tv = QVBoxLayout(tools_box)
        missing_ids: list[str] = []
        for st in tools.statuses():
            badge = "Installed" if st.is_installed else f"winget install {st.winget_id}"
            color = "#57E085" if st.is_installed else "#9E9EA8"
            lbl = QLabel(f"<b>{st.name}</b> — {st.unlocks} <span style='color:{color}; font-family:Consolas;'>[{badge}]</span>")
            lbl.setWordWrap(True)
            tv.addWidget(lbl)
            if not st.is_installed:
                missing_ids.append(st.winget_id)

        btn_row = QHBoxLayout()
        guide_btn = QPushButton("Show Welcome Guide...")
        guide_btn.clicked.connect(self.replay_guide.emit)
        btn_row.addWidget(guide_btn)
        upd_btn = QPushButton("Check for Updates")
        upd_btn.clicked.connect(self.check_updates_requested.emit)
        btn_row.addWidget(upd_btn)
        btn_row.addStretch(1)
        if missing_ids:
            winget_cmd = " && ".join(f"winget install -e --id {wid}" for wid in missing_ids)
            copy_btn = QPushButton("Copy winget Install Command")
            copy_btn.setObjectName("accent")
            copy_btn.clicked.connect(lambda: QGuiApplication.clipboard().setText(winget_cmd))
            btn_row.addWidget(copy_btn)
        tv.addLayout(btn_row)
        layout.addWidget(tools_box)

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
        self._settings.convert_modifier = self._conv_mod.currentData()
        self._settings.tools_modifier = self._tools_mod.currentData()
        self._settings.actions_modifier = self._act_mod.currentData()
        self._settings.options.output_destination = self._dest_combo.currentData()
        self._settings.options.filename_suffix = self._suffix_edit.text()
        self._settings.options.overwrite_existing = self._overwrite_cb.isChecked()
        self._settings.options.replace_original_recycle_bin = self._recycle_cb.isChecked()
        self._settings.options.reveal_in_explorer_on_finish = self._reveal_cb.isChecked()
        self.settings_changed.emit(self._settings)
