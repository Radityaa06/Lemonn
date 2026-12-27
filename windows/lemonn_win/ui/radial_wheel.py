# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Borderless translucent Radial Circle overlay for Windows 10/11 (Qt 6 / PySide6)."""

from __future__ import annotations

import math
import os
from pathlib import Path
from typing import Callable, Optional

from PySide6.QtCore import QPointF, QRectF, Qt, QTimer, Signal
from PySide6.QtGui import QColor, QFont, QPainter, QPainterPath, QPen
from PySide6.QtWidgets import QApplication, QWidget

from lemonn_win.infrastructure.platform_win import get_modifier_state
from lemonn_win.models import (
    AppSettings,
    ConversionRecipe,
    FileCategory,
    RadialMode,
    resolve_wheel_items,
)
from lemonn_win.ui import radial_geometry as rg


class RadialWheelWidget(QWidget):
    """Pure Circle-only translucent overlay with clickable Convert / Tools / Actions mode bar."""

    recipe_triggered = Signal(object, list)  # (ConversionRecipe, list[Path])

    WHEEL_WIDTH = 340
    MODE_BAR_HEIGHT = 40
    WHEEL_SIZE = 340
    TOTAL_HEIGHT = WHEEL_SIZE + MODE_BAR_HEIGHT

    def __init__(self, settings_getter: Callable[[], AppSettings], parent: Optional[QWidget] = None) -> None:
        super().__init__(parent)
        self._settings_getter = settings_getter
        self.setWindowFlags(
            Qt.WindowType.FramelessWindowHint
            | Qt.WindowType.WindowStaysOnTopHint
            | Qt.WindowType.Tool
        )
        self.setAttribute(Qt.WidgetAttribute.WA_TranslucentBackground, True)
        self.setAcceptDrops(True)
        self.setMouseTracking(True)
        self.setFocusPolicy(Qt.FocusPolicy.StrongFocus)
        self.resize(self.WHEEL_WIDTH, self.TOTAL_HEIGHT)

        self.mode: RadialMode = RadialMode.CONVERT
        self.folder: Optional[FileCategory] = None
        self.page: int = 0
        self.selected_index: Optional[int] = None
        self.hovered_mode: Optional[RadialMode] = None
        self.preview_paths: list[Path] = []

        # Poll Shift-guarded Windows modifiers while visible (Shift+Ctrl, Shift+Alt, Shift+Win)
        self._mod_timer = QTimer(self)
        self._mod_timer.setInterval(45)
        self._mod_timer.timeout.connect(self._poll_section_modifiers)

    @property
    def _center(self) -> tuple[float, float]:
        return (self.WHEEL_WIDTH / 2.0, self.MODE_BAR_HEIGHT + self.WHEEL_SIZE / 2.0)

    def _mode_pill_rects(self) -> dict[RadialMode, QRectF]:
        gap = 8.0
        pill_w = 88.0
        pill_h = 26.0
        total_w = pill_w * 3 + gap * 2
        start_x = (self.WHEEL_WIDTH - total_w) / 2.0
        y = 6.0
        return {
            RadialMode.CONVERT: QRectF(start_x, y, pill_w, pill_h),
            RadialMode.TOOLS: QRectF(start_x + pill_w + gap, y, pill_w, pill_h),
            RadialMode.ACTIONS: QRectF(start_x + (pill_w + gap) * 2, y, pill_w, pill_h),
        }

    def current_recipes(self) -> list[ConversionRecipe]:
        return resolve_wheel_items(self.mode, self.folder, self.page)

    def switch_mode(self, mode: RadialMode) -> None:
        self.mode = mode
        self.folder = None
        self.page = 0
        self.selected_index = None
        self.update()

    def _force_foreground_win32(self) -> None:
        if os.name != "nt":
            return
        try:
            import ctypes
            user32 = ctypes.windll.user32
            hwnd = int(self.winId())
            user32.ShowWindow(hwnd, 5)  # SW_SHOW
            user32.SetForegroundWindow(hwnd)
        except Exception:
            pass

    def show_at_cursor(self, mode: RadialMode = RadialMode.CONVERT, paths: Optional[list[Path]] = None) -> None:
        from PySide6.QtGui import QCursor

        self.mode = mode
        self.folder = None
        self.page = 0
        self.selected_index = None
        self.hovered_mode = None
        self.preview_paths = list(paths or [])
        pos = QCursor.pos()
        screen = QApplication.screenAt(pos) or QApplication.primaryScreen()
        geo = screen.availableGeometry()
        cx, cy = self._center
        x = max(geo.left() + 8, min(geo.right() - self.WHEEL_WIDTH - 8, pos.x() - int(cx)))
        y = max(geo.top() + 8, min(geo.bottom() - self.TOTAL_HEIGHT - 8, pos.y() - int(cy)))
        self.move(x, y)
        self.show()
        self.raise_()
        self._force_foreground_win32()
        self.activateWindow()
        self.setFocus()
        self._mod_timer.start()
        self.update()

    def show_centered(self, mode: RadialMode = RadialMode.CONVERT, paths: Optional[list[Path]] = None) -> None:
        self.mode = mode
        self.folder = None
        self.page = 0
        self.selected_index = None
        self.hovered_mode = None
        self.preview_paths = list(paths or [])
        screen = QApplication.primaryScreen()
        geo = screen.availableGeometry()
        self.move(geo.center().x() - self.WHEEL_WIDTH // 2, geo.center().y() - self.TOTAL_HEIGHT // 2)
        self.show()
        self.raise_()
        self._force_foreground_win32()
        self.activateWindow()
        self.setFocus()
        self._mod_timer.start()
        self.update()

    def dismiss(self) -> None:
        self._mod_timer.stop()
        self.selected_index = None
        self.hovered_mode = None
        self.hide()

    def _poll_section_modifiers(self) -> None:
        if not self.isVisible():
            self._mod_timer.stop()
            return
        state = get_modifier_state()
        if not state["shift"]:
            return
        settings = self._settings_getter()
        conv = bool(state.get(settings.convert_modifier))
        tls = bool(state.get(settings.tools_modifier))
        act = bool(state.get(settings.actions_modifier))
        # Strict single-modifier match prevents stale/combo glitches from blocking Tools/Actions
        active_count = sum((conv, tls, act))
        if active_count != 1:
            return
        next_mode = RadialMode.CONVERT if conv else (RadialMode.TOOLS if tls else RadialMode.ACTIONS)
        if next_mode != self.mode:
            self.switch_mode(next_mode)

    # ---- Painting ----

    @staticmethod
    def wedge_path(cx: float, cy: float, inner_r: float, outer_r: float, start_deg: float, end_deg: float) -> QPainterPath:
        path = QPainterPath()
        outer_rect = QRectF(cx - outer_r, cy - outer_r, outer_r * 2, outer_r * 2)
        inner_rect = QRectF(cx - inner_r, cy - inner_r, inner_r * 2, inner_r * 2)
        span = end_deg - start_deg
        qt_start = -start_deg
        qt_span = -span
        path.arcMoveTo(outer_rect, qt_start)
        path.arcTo(outer_rect, qt_start, qt_span)
        path.arcTo(inner_rect, qt_start + qt_span, -qt_span)
        path.closeSubpath()
        return path

    def paintEvent(self, event) -> None:  # noqa: N802
        painter = QPainter(self)
        painter.setRenderHint(QPainter.RenderHint.Antialiasing, True)

        # Clickable Convert | Tools | Actions pills at top (works even if Shift+Alt is taken by Windows IME!)
        pills = self._mode_pill_rects()
        for m, rect in pills.items():
            m_accent = QColor(m.accent_hex)
            is_active = self.mode == m
            is_hov = self.hovered_mode == m
            if is_active:
                painter.setBrush(m_accent)
                painter.setPen(QPen(m_accent, 1.0))
                txt_col = QColor(12, 12, 14)
            else:
                painter.setBrush(QColor(24, 24, 29, 235 if is_hov else 215))
                painter.setPen(QPen(m_accent if is_hov else QColor(255, 255, 255, 42), 1.0))
                txt_col = m_accent if is_hov else QColor(235, 235, 240)
            painter.drawRoundedRect(rect, 13, 13)
            painter.setPen(txt_col)
            painter.setFont(QFont("Segoe UI", 8, QFont.Weight.Bold))
            painter.drawText(rect, Qt.AlignmentFlag.AlignCenter, m.title)

        cx, cy = self._center
        accent = QColor(self.mode.accent_hex)

        # Frosted obsidian circular backing
        outer_bg = rg.OUTER_RADIUS + 8
        painter.setPen(QPen(QColor(255, 255, 255, 42), 1.4))
        painter.setBrush(QColor(18, 18, 22, 236))
        painter.drawEllipse(QPointF(cx, cy), outer_bg, outer_bg)

        recipes = self.current_recipes()
        for idx, recipe in enumerate(recipes):
            is_sel = self.selected_index == idx
            s_deg, e_deg = rg.angle_range(idx, len(recipes))
            outer_r = rg.OUTER_RADIUS + (5.0 if is_sel else 0.0)
            path = self.wedge_path(cx, cy, rg.INNER_RADIUS + 4.0, outer_r, s_deg, e_deg)

            if is_sel:
                painter.setBrush(accent)
                painter.setPen(QPen(QColor(255, 255, 255, 210), 1.5))
                fg = QColor(12, 12, 14)
                sub_fg = QColor(12, 12, 14, 215)
            else:
                painter.setBrush(QColor(255, 255, 255, 16))
                painter.setPen(QPen(QColor(255, 255, 255, 28), 0.9))
                fg = QColor(245, 245, 247)
                sub_fg = accent

            painter.drawPath(path)

            mx, my = rg.midpoint(idx, len(recipes), (rg.INNER_RADIUS + rg.OUTER_RADIUS) / 2.0 + 1.0, cx, cy)
            painter.setPen(sub_fg)
            painter.setFont(QFont("Segoe UI", 10, QFont.Weight.Bold))
            painter.drawText(QRectF(mx - 34, my - 18, 68, 18), Qt.AlignmentFlag.AlignCenter, recipe.icon)

            painter.setPen(fg)
            painter.setFont(QFont("Segoe UI", 8, QFont.Weight.DemiBold))
            painter.drawText(QRectF(mx - 38, my + 2, 76, 18), Qt.AlignmentFlag.AlignCenter, recipe.title)

        # Center hub
        painter.setBrush(QColor(14, 14, 17, 246))
        painter.setPen(QPen(QColor(accent.red(), accent.green(), accent.blue(), 175), 1.4))
        painter.drawEllipse(QPointF(cx, cy), rg.INNER_RADIUS, rg.INNER_RADIUS)

        center_title = self.mode.title
        center_sub = ""
        if self.folder is not None:
            folder_names = {
                FileCategory.IMAGE: "Images" if self.mode == RadialMode.CONVERT else "Image",
                FileCategory.PDF: "Copy" if self.mode == RadialMode.ACTIONS else "PDF",
                FileCategory.DOCUMENT: "Organize" if self.mode == RadialMode.ACTIONS else "Docs",
                FileCategory.VIDEO: "System" if self.mode == RadialMode.ACTIONS else "Video",
                FileCategory.AUDIO: "Audio",
                FileCategory.ARCHIVE: "Privacy" if self.mode == RadialMode.TOOLS else "Archives",
            }
            center_sub = folder_names.get(self.folder, self.folder.display_name)
        if self.selected_index is not None and 0 <= self.selected_index < len(recipes):
            center_title = recipes[self.selected_index].title

        painter.setPen(QColor(255, 255, 255))
        painter.setFont(QFont("Segoe UI", 10, QFont.Weight.Bold))
        if center_sub:
            painter.drawText(QRectF(cx - 46, cy - 16, 92, 18), Qt.AlignmentFlag.AlignCenter, center_title)
            painter.setPen(accent)
            painter.setFont(QFont("Segoe UI", 8, QFont.Weight.Medium))
            painter.drawText(QRectF(cx - 46, cy + 2, 92, 16), Qt.AlignmentFlag.AlignCenter, center_sub)
        else:
            painter.drawText(QRectF(cx - 46, cy - 10, 92, 20), Qt.AlignmentFlag.AlignCenter, center_title)

    # ---- Pointer / Drag-Drop / Keyboard ----

    def _hit_mode_pill(self, x: float, y: float) -> Optional[RadialMode]:
        pt = QPointF(x, y)
        for m, rect in self._mode_pill_rects().items():
            if rect.contains(pt):
                return m
        return None

    def _update_hit(self, x: float, y: float) -> None:
        pill = self._hit_mode_pill(x, y)
        cx, cy = self._center
        recipes = self.current_recipes()
        idx = None if pill is not None else rg.segment_index(x, y, cx, cy, len(recipes))
        if pill != self.hovered_mode or idx != self.selected_index:
            self.hovered_mode = pill
            self.selected_index = idx
            self.update()

    def _activate_recipe(self, recipe: ConversionRecipe, paths: list[Path]) -> None:
        if recipe.engine == "page_nav":
            self.page = int(recipe.target or 0)
            self.selected_index = None
            self.update()
            return
        if recipe.engine == "folder_back":
            self.folder = None
            self.page = 0
            self.selected_index = None
            self.update()
            return
        if recipe.engine == "folder_enter":
            if paths and recipe.target:
                self.dismiss()
                self.recipe_triggered.emit(recipe, paths)
                return
            self.folder = recipe.folder
            self.page = 0
            self.selected_index = None
            self.update()
            return
        self.dismiss()
        self.recipe_triggered.emit(recipe, paths)

    def mouseMoveEvent(self, event) -> None:  # noqa: N802
        self._update_hit(event.position().x(), event.position().y())

    def mousePressEvent(self, event) -> None:  # noqa: N802
        if event.button() == Qt.MouseButton.RightButton:
            self.dismiss()
            return
        x, y = event.position().x(), event.position().y()
        pill = self._hit_mode_pill(x, y)
        if pill is not None:
            self.switch_mode(pill)
            return

        self._update_hit(x, y)
        cx, cy = self._center
        dist = math.hypot(x - cx, y - cy)
        if dist < rg.INNER_RADIUS:
            if self.folder is not None:
                self.folder = None
                self.page = 0
                self.selected_index = None
                self.update()
            else:
                self.dismiss()
            return
        recipes = self.current_recipes()
        if self.selected_index is not None and 0 <= self.selected_index < len(recipes):
            self._activate_recipe(recipes[self.selected_index], self.preview_paths)

    def dragEnterEvent(self, event) -> None:  # noqa: N802
        if event.mimeData().hasUrls():
            event.acceptProposedAction()
            self.preview_paths = [Path(u.toLocalFile()) for u in event.mimeData().urls() if u.isLocalFile()]
            self._update_hit(event.position().x(), event.position().y())

    def dragMoveEvent(self, event) -> None:  # noqa: N802
        if event.mimeData().hasUrls():
            event.acceptProposedAction()
            x, y = event.position().x(), event.position().y()
            pill = self._hit_mode_pill(x, y)
            if pill is not None and pill != self.mode:
                # Hovering a file directly over Convert / Tools / Actions pill switches mode seamlessly during drag!
                self.switch_mode(pill)
            self._update_hit(x, y)

    def dragLeaveEvent(self, event) -> None:  # noqa: N802
        self.selected_index = None
        self.hovered_mode = None
        self.update()

    def dropEvent(self, event) -> None:  # noqa: N802
        urls = event.mimeData().urls()
        paths = [Path(u.toLocalFile()) for u in urls if u.isLocalFile()]
        x, y = event.position().x(), event.position().y()
        pill = self._hit_mode_pill(x, y)
        if pill is not None:
            event.acceptProposedAction()
            self.preview_paths = paths
            self.switch_mode(pill)
            return
        self._update_hit(x, y)
        recipes = self.current_recipes()
        if self.selected_index is not None and 0 <= self.selected_index < len(recipes):
            event.acceptProposedAction()
            self._activate_recipe(recipes[self.selected_index], paths)
        else:
            self.dismiss()

    def keyPressEvent(self, event) -> None:  # noqa: N802
        key = event.key()
        recipes = self.current_recipes()
        if key == Qt.Key.Key_Escape:
            if self.folder is not None:
                self.folder = None
                self.page = 0
                self.selected_index = None
                self.update()
            else:
                self.dismiss()
        elif key == Qt.Key.Key_Backspace:
            if self.folder is not None:
                self.folder = None
                self.page = 0
                self.selected_index = None
                self.update()
        elif key == Qt.Key.Key_1:
            self.switch_mode(RadialMode.CONVERT)
        elif key == Qt.Key.Key_2:
            self.switch_mode(RadialMode.TOOLS)
        elif key == Qt.Key.Key_3:
            self.switch_mode(RadialMode.ACTIONS)
        elif key == Qt.Key.Key_Tab:
            order = [RadialMode.CONVERT, RadialMode.TOOLS, RadialMode.ACTIONS]
            self.switch_mode(order[(order.index(self.mode) + 1) % len(order)])
        elif key in (Qt.Key.Key_M, Qt.Key.Key_Space):
            self.page += 1
            self.selected_index = None
            self.update()
        elif key in (Qt.Key.Key_Left, Qt.Key.Key_Up) and recipes:
            cur = 0 if self.selected_index is None else self.selected_index
            self.selected_index = (cur - 1) % len(recipes)
            self.update()
        elif key in (Qt.Key.Key_Right, Qt.Key.Key_Down) and recipes:
            cur = -1 if self.selected_index is None else self.selected_index
            self.selected_index = (cur + 1) % len(recipes)
            self.update()
        elif key in (Qt.Key.Key_Return, Qt.Key.Key_Enter) and recipes:
            if self.selected_index is not None and 0 <= self.selected_index < len(recipes):
                self._activate_recipe(recipes[self.selected_index], self.preview_paths)
        else:
            super().keyPressEvent(event)
