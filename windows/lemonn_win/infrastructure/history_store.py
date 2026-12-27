# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Recent job history store (%APPDATA%\\Lemonn\\history.json on Windows)."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Optional

from lemonn_win.infrastructure.settings_store import app_data_dir
from lemonn_win.models import JobHistoryEntry


class HistoryStore:
    MAX_ENTRIES = 50

    def __init__(self, path: Optional[Path] = None) -> None:
        self.path = path or (app_data_dir() / "history.json")
        self._cache: list[JobHistoryEntry] = []

    def load(self) -> list[JobHistoryEntry]:
        if not self.path.exists():
            self._cache = []
            return []
        try:
            raw = json.loads(self.path.read_text(encoding="utf-8"))
            if isinstance(raw, list):
                self._cache = [JobHistoryEntry.from_dict(x) for x in raw if isinstance(x, dict)]
                return list(self._cache)
        except (OSError, json.JSONDecodeError):
            pass
        return []

    def append(self, entry: JobHistoryEntry) -> list[JobHistoryEntry]:
        self._cache = ([entry] + self._cache)[: self.MAX_ENTRIES]
        try:
            self.path.parent.mkdir(parents=True, exist_ok=True)
            self.path.write_text(
                json.dumps([e.to_dict() for e in self._cache], indent=2),
                encoding="utf-8",
            )
        except OSError:
            pass
        return list(self._cache)
