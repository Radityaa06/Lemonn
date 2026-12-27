# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Refined two-page first-run Introduction & Instructions window for Windows 10/11."""

from __future__ import annotations

import math
from typing import Callable, Optional

from PySide6.QtCore import QPointF, QRectF, Qt, QTimer, Signal
from PySide6.QtGui import QColor, QFont, QPainter, QPen
from PySide6.QtWidgets import (
    QCheckBox,
    QHBoxLayout,
    QLabel,
    QPushButton,
    QStackedWidget,
    QVBoxLayout,
    QWidget,
)

from lemonn_win.models import AppSettings, GlobalHotkeyPreset
from lemonn_win.ui import radial_geometry as rg
from lemonn_win.ui.radial_wheel import RadialWheelWidget


_SURFACE = QColor(21, 21, 23)
_LEMON = QColor("#FAD02C")
_TOOLS_BLUE = QColor(112, 184, 245)
_ACTIONS_GREEN = QColor(107, 209, 143)


class MiniCircleDemo(QWidget):
    """Live animated miniature Lemonn Circle used on Introduction page."""

    SLICES = ["PNG", "PDF", "MP4", "MP3", "ZIP", "GIF"]

    def __init__(self, parent: Optional[QWidget] = None) -> None:
        super().__init__(parent)
        self.setFixedSize(240, 224)
        self.setMouseTracking(True)
        self._hovered: Optional[int] = None
        self._tick = 0
        self._timer = QTimer(self)
        self._timer.setInterval(33)
        self._timer.timeout.connect(self._step)

    def start(self) -> None:
        self._timer.start()

    def stop(self) -> None:
        self._timer.stop()

    def _step(self) -> None:
        self._tick = (self._tick + 1) % 140
        self.update()

    def mouseMoveEvent(self, event) -> None:  # noqa: N802
        idx = rg.segment_index(
            event.position().x(), event.position().y(),
            120.0, 112.0, len(self.SLICES), inner_r=38.0, outer_r=96.0, hit_margin=6.0
        )
        if idx != self._hovered:
            self._hovered = idx
            self.update()

    def leaveEvent(self, event) -> None:  # noqa: N802
        self._hovered = None
        self.update()

    def paintEvent(self, event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing, True)
        cx, cy = 120.0, 112.0
        outer_r, inner_r = 94.0, 38.0

        # Auto demo phase: 0..30 idle, 30..60 gliding, 60..82 hovering, 82..120 converted
        phase = "idle"
        if 25 <= self._tick < 55:
            phase = "dragging"
        elif 55 <= self._tick < 82:
            phase = "hovering"
        elif 82 <= self._tick < 126:
            phase = "converted"

        active_idx = self._hovered if self._hovered is not None else (0 if phase in ("hovering", "converted") else None)

        p.setPen(QPen(QColor(255, 255, 255, 28), 1))
        p.setBrush(QColor(29, 29, 32))
        p.drawEllipse(QPointF(cx, cy), outer_r + 8, outer_r + 8)

        for idx, label in enumerate(self.SLICES):
            is_sel = active_idx == idx
            s_deg, e_deg = rg.angle_range(idx, len(self.SLICES))
            path = RadialWheelWidget.wedge_path(cx, cy, inner_r + 3, outer_r + (3 if is_sel else 0), s_deg, e_deg)
            p.setBrush(_LEMON if is_sel else QColor(255, 255, 255, 14))
            p.setPen(QPen(_LEMON if is_sel else QColor(255, 255, 255, 22), 0.7))
            p.drawPath(path)

            mx, my = rg.midpoint(idx, len(self.SLICES), (inner_r + outer_r) / 2.0 + 1, cx, cy)
            p.setPen(QColor(12, 12, 14) if is_sel else QColor(255, 255, 255, 185))
            p.setFont(QFont("Segoe UI", 8, QFont.Weight.DemiBold))
            p.drawText(QRectF(mx - 22, my - 9, 44, 18), Qt.AlignmentFlag.AlignCenter, label)

        # Center hub
        p.setBrush(QColor(22, 22, 25))
        p.setPen(QPen(_LEMON if phase == "converted" else QColor(255, 255, 255, 36), 1.2))
        p.drawEllipse(QPointF(cx, cy), inner_r, inner_r)

        if self._hovered is not None:
            p.setPen(_LEMON)
            p.setFont(QFont("Segoe UI", 9, QFont.Weight.DemiBold))
            p.drawText(QRectF(cx - 32, cy - 10, 64, 20), Qt.AlignmentFlag.AlignCenter, self.SLICES[self._hovered])
        elif phase == "converted":
            p.setPen(_LEMON)
            p.setFont(QFont("Segoe UI", 11, QFont.Weight.Bold))
            p.drawText(QRectF(cx - 32, cy - 16, 64, 18), Qt.AlignmentFlag.AlignCenter, "✓")
            p.setPen(QColor(255, 255, 255, 195))
            p.setFont(QFont("Segoe UI", 7, QFont.Weight.Medium))
            p.drawText(QRectF(cx - 34, cy + 2, 68, 14), Qt.AlignmentFlag.AlignCenter, "photo.png")
        else:
            p.setPen(QColor(255, 255, 255, 180))
            p.setFont(QFont("Segoe UI", 9, QFont.Weight.Medium))
            p.drawText(QRectF(cx - 32, cy - 10, 64, 20), Qt.AlignmentFlag.AlignCenter, "Convert")

        # Animated gliding file chip
        if self._hovered is None and phase in ("dragging", "hovering"):
            t = 1.0 if phase == "hovering" else (self._tick - 25) / 30.0
            ease = 1.0 - math.pow(1.0 - t, 3)
            fx = 200.0 + (cx - 200.0) * ease
            fy = 180.0 + (cy - 68.0 - 180.0) * ease
            chip_rect = QRectF(fx - 38, fy - 11, 76, 22)
            p.setBrush(QColor(44, 44, 48))
            p.setPen(QPen(QColor(255, 255, 255, 64), 0.9))
            p.drawRoundedRect(chip_rect, 11, 11)
            p.setPen(QColor(255, 255, 255))
            p.setFont(QFont("Segoe UI", 7, QFont.Weight.DemiBold))
            p.drawText(chip_rect, Qt.AlignmentFlag.AlignCenter, "photo.heic")


class InstructionPreview(QWidget):
    """Live Circle + Windows mechanical keycaps preview for Page 2."""

    def __init__(self, settings_getter: Callable[[], AppSettings], parent: Optional[QWidget] = None) -> None:
        super().__init__(parent)
        self._settings_getter = settings_getter
        self.setFixedSize(224, 260)
        self.step = 0
        self.mode_idx = 0
        self.pressed = False

    def paintEvent(self, event) -> None:  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing, True)

        # Panel frame
        p.setBrush(QColor(255, 255, 255, 8))
        p.setPen(QPen(QColor(255, 255, 255, 18), 1))
        p.drawRoundedRect(QRectF(0.5, 0.5, self.width() - 1, self.height() - 1), 14, 14)

        accent = _LEMON
        if self.step == 2:
            accent = [_LEMON, _TOOLS_BLUE, _ACTIONS_GREEN][self.mode_idx]

        center_lbl = "Convert"
        slices = ["PNG", "PDF", "MP4", "MP3", "ZIP", "GIF"]
        if self.step == 2:
            center_lbl = ["Convert", "Tools", "Actions"][self.mode_idx]
            if self.mode_idx == 1:
                slices = ["BG", "OCR", "QR", "Size", "Meta", "Zip"]
            elif self.mode_idx == 2:
                slices = ["Copy", "SHA", "Move", "Dup", "Open", "PS>"]
        elif self.step == 3:
            center_lbl = "Images"
            slices = ["PNG", "JPG", "WebP", "AVIF", "BMP", "PDF"]

        cx, cy = self.width() / 2.0, 108.0
        scale = 0.96 if (self.step == 0 and self.pressed) else 1.0
        outer_r, inner_r = 76.0 * scale, 31.0 * scale

        p.setBrush(QColor(28, 28, 31))
        p.setPen(QPen(QColor(255, 255, 255, 24), 1))
        p.drawEllipse(QPointF(cx, cy), outer_r + 6, outer_r + 6)

        for idx, lbl in enumerate(slices):
            hi = (self.step == 1 and idx == 1) or (self.step == 2 and idx == 0) or (self.step == 3 and idx == 0)
            s_deg, e_deg = rg.angle_range(idx, len(slices))
            path = RadialWheelWidget.wedge_path(cx, cy, inner_r + 3, outer_r, s_deg, e_deg)
            p.setBrush(accent if hi else QColor(255, 255, 255, 13))
            p.setPen(Qt.PenStyle.NoPen)
            p.drawPath(path)

            mx, my = rg.midpoint(idx, len(slices), (inner_r + outer_r) / 2.0 + 1, cx, cy)
            p.setPen(QColor(12, 12, 14) if hi else QColor(255, 255, 255, 180))
            p.setFont(QFont("Segoe UI", 7, QFont.Weight.DemiBold))
            p.drawText(QRectF(mx - 20, my - 8, 40, 16), Qt.AlignmentFlag.AlignCenter, lbl)

        p.setBrush(QColor(22, 22, 25))
        p.setPen(QPen(accent, 1.1))
        p.drawEllipse(QPointF(cx, cy), inner_r, inner_r)
        p.setPen(accent)
        p.setFont(QFont("Segoe UI", 8, QFont.Weight.DemiBold))
        p.drawText(QRectF(cx - 28, cy - 9, 56, 18), Qt.AlignmentFlag.AlignCenter, center_lbl)

        # Windows mechanical keycaps
        s = self._settings_getter()
        if self.step == 0:
            hk = GlobalHotkeyPreset(s.global_hotkey)
            keys = ["Ctrl", "Space"] if hk == GlobalHotkeyPreset.CTRL_SPACE else [hk.short_badge]
            sep = "+"
        elif self.step == 1:
            keys = ["Shift", "Drag"]
            sep = "+"
        elif self.step == 2:
            mod_name = [s.convert_modifier, s.tools_modifier, s.actions_modifier][self.mode_idx].title()
            keys = ["Shift", mod_name]
            sep = "+"
        else:
            keys = ["Space", "Esc"]
            sep = "·"

        y_base = 212.0 + (1.5 if self.pressed else 0.0)
        total_w = sum(max(46.0, len(k) * 8.0 + 18.0) for k in keys) + (20.0 * (len(keys) - 1))
        x = (self.width() - total_w) / 2.0
        for i, k in enumerate(keys):
            kw = max(46.0, len(k) * 8.0 + 18.0)
            rect = QRectF(x, y_base, kw, 26.0)
            p.setBrush(QColor(accent.red(), accent.green(), accent.blue(), 42) if self.pressed else QColor(41, 41, 46))
            p.setPen(QPen(accent if self.pressed else QColor(255, 255, 255, 48), 1))
            p.drawRoundedRect(rect, 6, 6)
            p.setPen(accent if self.pressed else QColor(255, 255, 255, 230))
            p.setFont(QFont("Segoe UI", 9, QFont.Weight.DemiBold))
            p.drawText(rect, Qt.AlignmentFlag.AlignCenter, k)
            x += kw
            if i < len(keys) - 1:
                p.setPen(QColor(255, 255, 255, 85))
                p.drawText(QRectF(x, y_base, 20.0, 26.0), Qt.AlignmentFlag.AlignCenter, sep)
                x += 20.0


class OnboardingWindow(QWidget):
    """Two-page first-run onboarding matching macOS design with Windows keycaps."""

    completed = Signal(bool)  # open_circle
    startup_toggled = Signal(bool)

    def __init__(self, settings_getter: Callable[[], AppSettings], parent: Optional[QWidget] = None) -> None:
        super().__init__(parent)
        self._settings_getter = settings_getter
        self.setWindowTitle("Welcome to Lemonn")
        self.setFixedSize(680, 530)
        self.setStyleSheet("""
            QWidget { background: #151517; color: #F5F5F7; font-family: 'Segoe UI', sans-serif; }
            QPushButton#primary {
                background: #FAD02C; color: #111; border: none; border-radius: 7px;
                padding: 8px 20px; font-weight: 600; font-size: 13px;
            }
            QPushButton#primary:hover { background: #FFE055; }
            QPushButton#ghost {
                background: transparent; color: rgba(255,255,255,0.65); border: none;
                padding: 6px 8px; font-size: 12.5px;
            }
            QPushButton#ghost:hover { color: #FFFFFF; }
            QCheckBox { color: rgba(255,255,255,0.60); font-size: 11.5px; spacing: 6px; }
        """)

        self._stack = QStackedWidget()
        self._demo = MiniCircleDemo()
        self._preview = InstructionPreview(settings_getter)
        self._step_labels: list[QLabel] = []
        self._user_locked = False

        self._loop_timer = QTimer(self)
        self._loop_timer.setInterval(2600)
        self._loop_timer.timeout.connect(self._advance_preview)

        root = QVBoxLayout(self)
        root.setContentsMargins(0, 0, 0, 0)
        root.setSpacing(0)

        self._stack.addWidget(self._build_intro_page())
        self._stack.addWidget(self._build_instructions_page())
        root.addWidget(self._stack, 1)

        divider = QWidget()
        divider.setFixedHeight(1)
        divider.setStyleSheet("background: rgba(255,255,255,0.09);")
        root.addWidget(divider)

        footer = QWidget()
        footer.setFixedHeight(62)
        f_layout = QHBoxLayout(footer)
        f_layout.setContentsMargins(32, 0, 32, 0)

        self._left_btn = QPushButton("Skip")
        self._left_btn.setObjectName("ghost")
        self._left_btn.clicked.connect(self._on_left_clicked)
        f_layout.addWidget(self._left_btn)

        self._startup_cb = QCheckBox("Start at Windows login")
        self._startup_cb.setVisible(False)
        self._startup_cb.setChecked(settings_getter().launch_at_startup)
        self._startup_cb.toggled.connect(self.startup_toggled.emit)
        f_layout.addWidget(self._startup_cb)

        f_layout.addStretch(1)

        self._dot0 = QLabel("●")
        self._dot1 = QLabel("○")
        self._dot0.setStyleSheet("color: #FAD02C; font-size: 11px;")
        self._dot1.setStyleSheet("color: rgba(255,255,255,0.25); font-size: 11px;")
        f_layout.addWidget(self._dot0)
        f_layout.addWidget(self._dot1)

        f_layout.addStretch(1)

        self._right_btn = QPushButton("Continue")
        self._right_btn.setObjectName("primary")
        self._right_btn.clicked.connect(self._on_right_clicked)
        f_layout.addWidget(self._right_btn)

        root.addWidget(footer)

    def _build_intro_page(self) -> QWidget:
        page = QWidget()
        layout = QVBoxLayout(page)
        layout.setContentsMargins(44, 24, 44, 20)
        layout.setAlignment(Qt.AlignmentFlag.AlignCenter)

        layout.addStretch(1)
        demo_wrap = QHBoxLayout()
        demo_wrap.addStretch(1)
        demo_wrap.addWidget(self._demo)
        demo_wrap.addStretch(1)
        layout.addLayout(demo_wrap)
        layout.addSpacing(22)

        title = QLabel("Meet Lemonn")
        title.setAlignment(Qt.AlignmentFlag.AlignCenter)
        title.setStyleSheet("font-size: 32px; font-weight: 600; letter-spacing: -0.5px; color: #F5F5F7;")
        layout.addWidget(title)
        layout.addSpacing(8)

        sub = QLabel("A quiet radial converter that lives under your cursor.\nDrop a file onto the Circle to convert, edit, or share it instantly.")
        sub.setAlignment(Qt.AlignmentFlag.AlignCenter)
        sub.setStyleSheet("font-size: 13.5px; color: #9E9EA8; line-height: 1.4;")
        layout.addWidget(sub)
        layout.addSpacing(20)

        spec = QLabel("On-device  ·  Zero uploads  ·  Remove BG, OCR & GIF")
        spec.setAlignment(Qt.AlignmentFlag.AlignCenter)
        spec.setStyleSheet("font-size: 11.5px; color: rgba(255,255,255,0.48);")
        layout.addWidget(spec)
        layout.addSpacing(6)

        credit = QLabel("Developed by Jyothi Raditya C  ·  © 2026 All rights reserved.")
        credit.setAlignment(Qt.AlignmentFlag.AlignCenter)
        credit.setStyleSheet("font-size: 11px; font-weight: 500; color: rgba(255,255,255,0.62);")
        layout.addWidget(credit)
        layout.addStretch(1)
        return page

    def _build_instructions_page(self) -> QWidget:
        page = QWidget()
        outer = QVBoxLayout(page)
        outer.setContentsMargins(44, 34, 44, 24)
        outer.setSpacing(18)

        title = QLabel("How it works")
        title.setStyleSheet("font-size: 26px; font-weight: 600; letter-spacing: -0.4px;")
        sub = QLabel("Hover any step to preview it on the right.")
        sub.setStyleSheet("font-size: 13px; color: #9E9EA8;")
        outer.addWidget(title)
        outer.addWidget(sub)

        split = QHBoxLayout()
        split.setSpacing(32)

        hk = GlobalHotkeyPreset(self._settings_getter().global_hotkey).short_badge
        rows = [
            ("01", "Open anywhere", hk, "Summons the Circle from any app."),
            ("02", "Drag from Explorer", "Shift + Drag", "Drop straight onto a conversion slice."),
            ("03", "Switch sections", "Shift+Ctrl / Alt / Win", "Convert, Tools, or Actions. Shift avoids mistypes."),
            ("04", "Browse folders", "Space · Esc", "Click Images, PDF, or Video for every option."),
        ]

        steps_col = QVBoxLayout()
        steps_col.setSpacing(0)
        for idx, (num, heading, key, desc) in enumerate(rows):
            row = QWidget()
            row.setObjectName(f"step_{idx}")
            row.setStyleSheet("border-bottom: 1px solid rgba(255,255,255,0.08);")
            rl = QHBoxLayout(row)
            rl.setContentsMargins(4, 13, 4, 13)
            rl.setSpacing(12)

            num_lbl = QLabel(num)
            num_lbl.setFixedWidth(22)
            num_lbl.setStyleSheet("font-family: Consolas, monospace; font-size: 11px; color: #FAD02C; border: none;")
            rl.addWidget(num_lbl, 0, Qt.AlignmentFlag.AlignTop)

            text_col = QVBoxLayout()
            text_col.setSpacing(3)
            top = QHBoxLayout()
            t_lbl = QLabel(heading)
            t_lbl.setStyleSheet("font-size: 13.5px; font-weight: 600; color: #F5F5F7; border: none;")
            k_lbl = QLabel(key)
            k_lbl.setStyleSheet(
                "font-family: Consolas, monospace; font-size: 10.5px; color: #FAD02C;"
                "background: rgba(250,208,44,0.14); padding: 2px 6px; border-radius: 4px; border: none;"
            )
            top.addWidget(t_lbl)
            top.addStretch(1)
            top.addWidget(k_lbl)
            text_col.addLayout(top)
            d_lbl = QLabel(desc)
            d_lbl.setStyleSheet("font-size: 12px; color: #9E9EA8; border: none;")
            text_col.addWidget(d_lbl)
            rl.addLayout(text_col, 1)

            row.enterEvent = lambda _e, i=idx: self._select_preview(i, locked=True)  # type: ignore[method-assign]
            row.leaveEvent = lambda _e: setattr(self, "_user_locked", False)  # type: ignore[method-assign]
            self._step_labels.append(num_lbl)
            steps_col.addWidget(row)

        split.addLayout(steps_col, 1)
        split.addWidget(self._preview)
        outer.addLayout(split, 1)
        return page

    def show_page(self, index: int) -> None:
        self._stack.setCurrentIndex(index)
        is_intro = index == 0
        self._left_btn.setText("Skip" if is_intro else "Back")
        self._startup_cb.setVisible(not is_intro)
        self._right_btn.setText("Continue" if is_intro else "Open Lemonn")
        self._dot0.setText("●" if is_intro else "○")
        self._dot1.setText("○" if is_intro else "●")
        self._dot0.setStyleSheet(f"color: {'#FAD02C' if is_intro else 'rgba(255,255,255,0.25)'}; font-size: 11px;")
        self._dot1.setStyleSheet(f"color: {'rgba(255,255,255,0.25)' if is_intro else '#FAD02C'}; font-size: 11px;")
        if is_intro:
            self._loop_timer.stop()
            self._demo.start()
        else:
            self._demo.stop()
            self._loop_timer.start()

    def _select_preview(self, step: int, locked: bool = False) -> None:
        self._user_locked = locked
        self._preview.step = step
        for i, lbl in enumerate(self._step_labels):
            col = "#FAD02C" if i == step else "rgba(255,255,255,0.32)"
            lbl.setStyleSheet(f"font-family: Consolas, monospace; font-size: 11px; color: {col}; border: none;")
        self._preview.update()

    def _advance_preview(self) -> None:
        if self._preview.step == 2:
            self._preview.mode_idx = (self._preview.mode_idx + 1) % 3
        self._preview.pressed = not self._preview.pressed
        if not self._user_locked and self._preview.pressed:
            self._select_preview((self._preview.step + 1) % 4, locked=False)
        else:
            self._preview.update()

    def _on_left_clicked(self) -> None:
        if self._stack.currentIndex() == 0:
            self._finish()
        else:
            self.show_page(0)

    def _on_right_clicked(self) -> None:
        if self._stack.currentIndex() == 0:
            self.show_page(1)
        else:
            self._finish()

    def _finish(self) -> None:
        self._demo.stop()
        self._loop_timer.stop()
        self.hide()
        self.completed.emit(True)

    def showEvent(self, event) -> None:  # noqa: N802
        super().showEvent(event)
        self.show_page(0)

    def closeEvent(self, event) -> None:  # noqa: N802
        self._demo.stop()
        self._loop_timer.stop()
        self.completed.emit(True)
        super().closeEvent(event)

    def keyPressEvent(self, event) -> None:  # noqa: N802
        if event.key() == Qt.Key.Key_Escape:
            self._finish()
        elif event.key() in (Qt.Key.Key_Return, Qt.Key.Key_Enter):
            self._on_right_clicked()
        elif event.key() == Qt.Key.Key_Right and self._stack.currentIndex() == 0:
            self.show_page(1)
        elif event.key() == Qt.Key.Key_Left and self._stack.currentIndex() == 1:
            self.show_page(0)
        else:
            super().keyPressEvent(event)
