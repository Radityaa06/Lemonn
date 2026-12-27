# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Core data models, Windows keyboard presets, and two-level radial recipe catalog."""

from __future__ import annotations

from dataclasses import dataclass, field, asdict
from enum import Enum
from pathlib import Path
from typing import Optional
import uuid


class FileCategory(str, Enum):
    IMAGE = "image"
    PDF = "pdf"
    DOCUMENT = "document"
    VIDEO = "video"
    AUDIO = "audio"
    ARCHIVE = "archive"
    OTHER = "other"

    @property
    def display_name(self) -> str:
        return {
            FileCategory.IMAGE: "Images",
            FileCategory.PDF: "PDF",
            FileCategory.DOCUMENT: "Docs",
            FileCategory.VIDEO: "Video",
            FileCategory.AUDIO: "Audio",
            FileCategory.ARCHIVE: "Archives",
            FileCategory.OTHER: "Files",
        }[self]

    @classmethod
    def detect(cls, path: str | Path) -> "FileCategory":
        p = Path(path)
        name = p.name.lower()
        if name.endswith((".tar.gz", ".tar.bz2", ".tar.xz", ".tgz", ".tbz2", ".txz")):
            return cls.ARCHIVE
        ext = p.suffix.lower().lstrip(".")
        if ext in {
            "png", "jpg", "jpeg", "webp", "bmp", "tif", "tiff", "gif", "ico",
            "avif", "heic", "heif", "jp2", "svg", "dng", "cr2", "cr3", "nef", "arw", "raf",
        }:
            return cls.IMAGE
        if ext == "pdf":
            return cls.PDF
        if ext in {"txt", "md", "markdown", "html", "htm", "rtf", "docx", "doc", "odt", "epub", "csv", "json", "xml", "pptx", "xlsx"}:
            return cls.DOCUMENT
        if ext in {"mp4", "mov", "m4v", "mkv", "webm", "avi", "wmv", "flv", "ts"}:
            return cls.VIDEO
        if ext in {"mp3", "wav", "m4a", "aac", "flac", "ogg", "opus", "wma", "aiff", "caf"}:
            return cls.AUDIO
        if ext in {"zip", "tar", "gz", "bz2", "xz", "7z", "rar"}:
            return cls.ARCHIVE
        return cls.OTHER


class RadialMode(str, Enum):
    CONVERT = "convert"
    TOOLS = "tools"
    ACTIONS = "actions"

    @property
    def title(self) -> str:
        return {
            RadialMode.CONVERT: "Convert",
            RadialMode.TOOLS: "Tools",
            RadialMode.ACTIONS: "Actions",
        }[self]

    @property
    def accent_hex(self) -> str:
        return {
            RadialMode.CONVERT: "#FAD02C",  # Lemon gold
            RadialMode.TOOLS: "#40D9F5",    # Cyan
            RadialMode.ACTIONS: "#57E085",  # Green
        }[self]


class GlobalHotkeyPreset(str, Enum):
    CTRL_SPACE = "ctrlSpace"
    CTRL_ALT_SPACE = "ctrlAltSpace"
    CTRL_SHIFT_L = "ctrlShiftL"
    CTRL_ALT_L = "ctrlAltL"
    ALT_SPACE = "altSpace"
    DISABLED = "disabled"

    @property
    def display_name(self) -> str:
        return {
            self.CTRL_SPACE: "Ctrl + Space",
            self.CTRL_ALT_SPACE: "Ctrl + Alt + Space",
            self.CTRL_SHIFT_L: "Ctrl + Shift + L",
            self.CTRL_ALT_L: "Ctrl + Alt + L",
            self.ALT_SPACE: "Alt + Space",
            self.DISABLED: "Disabled",
        }[self]

    @property
    def short_badge(self) -> str:
        return {
            self.CTRL_SPACE: "Ctrl+Space",
            self.CTRL_ALT_SPACE: "Ctrl+Alt+Space",
            self.CTRL_SHIFT_L: "Ctrl+Shift+L",
            self.CTRL_ALT_L: "Ctrl+Alt+L",
            self.ALT_SPACE: "Alt+Space",
            self.DISABLED: "Off",
        }[self]

    @property
    def win32_spec(self) -> tuple[int, int]:
        """Returns (MOD_*, VK_*) flags for Win32 RegisterHotKey."""
        MOD_ALT = 0x0001
        MOD_CONTROL = 0x0002
        MOD_SHIFT = 0x0004
        MOD_NOREPEAT = 0x4000
        VK_SPACE = 0x20
        VK_L = 0x4C
        return {
            self.CTRL_SPACE: (MOD_CONTROL | MOD_NOREPEAT, VK_SPACE),
            self.CTRL_ALT_SPACE: (MOD_CONTROL | MOD_ALT | MOD_NOREPEAT, VK_SPACE),
            self.CTRL_SHIFT_L: (MOD_CONTROL | MOD_SHIFT | MOD_NOREPEAT, VK_L),
            self.CTRL_ALT_L: (MOD_CONTROL | MOD_ALT | MOD_NOREPEAT, VK_L),
            self.ALT_SPACE: (MOD_ALT | MOD_NOREPEAT, VK_SPACE),
            self.DISABLED: (0, 0),
        }[self]


class SectionModifierChoice(str, Enum):
    CTRL = "ctrl"
    ALT = "alt"
    WIN = "win"
    SHIFT = "shift"

    @property
    def label(self) -> str:
        return {
            self.CTRL: "Ctrl",
            self.ALT: "Alt",
            self.WIN: "Win",
            self.SHIFT: "Shift",
        }[self]


class OutputDestination(str, Enum):
    SAME_FOLDER = "sameFolder"
    DOWNLOADS = "downloads"
    DESKTOP = "desktop"
    CUSTOM = "custom"

    @property
    def label(self) -> str:
        return {
            self.SAME_FOLDER: "Same folder as original",
            self.DOWNLOADS: "Downloads",
            self.DESKTOP: "Desktop",
            self.CUSTOM: "Custom folder",
        }[self]


@dataclass
class ConversionOptions:
    output_destination: str = OutputDestination.SAME_FOLDER.value
    custom_output_folder: str = ""
    filename_suffix: str = ""
    overwrite_existing: bool = False
    replace_original_recycle_bin: bool = False
    reveal_in_explorer_on_finish: bool = False
    image_quality: int = 90
    image_resize_mode: str = "original"  # original, max1920, max1280, square1080
    image_grayscale: bool = False
    image_rotate_deg: int = 0
    image_watermark: str = ""
    target_size_kb: int = 0
    pdf_page_range: str = ""
    video_preset: str = "mp4"  # mp4, mp4_1080p, mp4_720p, gif, mov, webm, mkv
    audio_bitrate_kbps: int = 192
    strip_metadata: bool = False

    def to_dict(self) -> dict:
        return asdict(self)

    @classmethod
    def from_dict(cls, data: dict) -> "ConversionOptions":
        valid = {k: v for k, v in data.items() if k in cls.__dataclass_fields__}
        return cls(**valid)


@dataclass
class AppSettings:
    options: ConversionOptions = field(default_factory=ConversionOptions)
    global_hotkey: str = GlobalHotkeyPreset.CTRL_SPACE.value
    enable_shift_drag_wheel: bool = True
    convert_modifier: str = SectionModifierChoice.CTRL.value   # Shift + Ctrl
    tools_modifier: str = SectionModifierChoice.ALT.value      # Shift + Alt
    actions_modifier: str = SectionModifierChoice.WIN.value    # Shift + Win
    launch_at_startup: bool = False
    has_completed_onboarding: bool = False
    auto_check_updates: bool = True
    silent_auto_update: bool = True

    def to_dict(self) -> dict:
        return {
            "options": self.options.to_dict(),
            "global_hotkey": self.global_hotkey,
            "enable_shift_drag_wheel": self.enable_shift_drag_wheel,
            "convert_modifier": self.convert_modifier,
            "tools_modifier": self.tools_modifier,
            "actions_modifier": self.actions_modifier,
            "launch_at_startup": self.launch_at_startup,
            "has_completed_onboarding": self.has_completed_onboarding,
            "auto_check_updates": self.auto_check_updates,
            "silent_auto_update": self.silent_auto_update,
        }

    @classmethod
    def from_dict(cls, data: dict) -> "AppSettings":
        opts = ConversionOptions.from_dict(data.get("options", {}))
        return cls(
            options=opts,
            global_hotkey=data.get("global_hotkey", GlobalHotkeyPreset.CTRL_SPACE.value),
            enable_shift_drag_wheel=bool(data.get("enable_shift_drag_wheel", True)),
            convert_modifier=data.get("convert_modifier", SectionModifierChoice.CTRL.value),
            tools_modifier=data.get("tools_modifier", SectionModifierChoice.ALT.value),
            actions_modifier=data.get("actions_modifier", SectionModifierChoice.WIN.value),
            launch_at_startup=bool(data.get("launch_at_startup", False)),
            has_completed_onboarding=bool(data.get("has_completed_onboarding", False)),
            auto_check_updates=bool(data.get("auto_check_updates", True)),
            silent_auto_update=bool(data.get("silent_auto_update", True)),
        )


@dataclass
class JobHistoryEntry:
    operation: str
    file_extension: str
    item_count: int
    succeeded: bool
    timestamp: str
    id: str = field(default_factory=lambda: str(uuid.uuid4()))

    def to_dict(self) -> dict:
        return asdict(self)

    @classmethod
    def from_dict(cls, data: dict) -> "JobHistoryEntry":
        return cls(
            id=data.get("id", str(uuid.uuid4())),
            operation=data.get("operation", "Convert"),
            file_extension=data.get("file_extension", "file"),
            item_count=int(data.get("item_count", 1)),
            succeeded=bool(data.get("succeeded", True)),
            timestamp=data.get("timestamp", ""),
        )


@dataclass(frozen=True)
class ConversionRecipe:
    id: str
    title: str
    icon: str
    mode: RadialMode
    engine: str  # folder_enter, folder_back, page_nav, image, pdf, document, video, audio, archive, tool, action
    target: str = ""
    folder: Optional[FileCategory] = None
    description: str = ""


MAX_SLICES_PER_PAGE = 8


# Root folder recipes for each of the 3 sections
def _convert_folders() -> list[ConversionRecipe]:
    return [
        ConversionRecipe("folder_img", "Images", "IMG", RadialMode.CONVERT, "folder_enter", "png", FileCategory.IMAGE, "PNG, JPG, WebP, BMP, TIFF, GIF, ICO, AVIF, PDF"),
        ConversionRecipe("folder_pdf", "PDF", "PDF", RadialMode.CONVERT, "folder_enter", "png", FileCategory.PDF, "PNG, JPG, TIFF, BMP, TXT"),
        ConversionRecipe("folder_doc", "Docs", "DOC", RadialMode.CONVERT, "folder_enter", "pdf", FileCategory.DOCUMENT, "PDF, HTML, TXT, RTF, DOCX, MD"),
        ConversionRecipe("folder_vid", "Video", "VID", RadialMode.CONVERT, "folder_enter", "mp4", FileCategory.VIDEO, "MP4, 1080p, 720p, GIF, MOV, WebM, MKV"),
        ConversionRecipe("folder_aud", "Audio", "AUD", RadialMode.CONVERT, "folder_enter", "mp3", FileCategory.AUDIO, "MP3, WAV, M4A, FLAC, OGG, Opus"),
        ConversionRecipe("folder_arc", "Archives", "ZIP", RadialMode.CONVERT, "folder_enter", "zip", FileCategory.ARCHIVE, "ZIP, TAR, TAR.GZ, TAR.BZ2, TAR.XZ, Extract"),
    ]


def _convert_items(folder: FileCategory) -> list[ConversionRecipe]:
    if folder == FileCategory.IMAGE:
        return [
            ConversionRecipe("img_png", "PNG", "PNG", RadialMode.CONVERT, "image", "png", folder),
            ConversionRecipe("img_jpg", "JPG", "JPG", RadialMode.CONVERT, "image", "jpg", folder),
            ConversionRecipe("img_webp", "WebP", "WBP", RadialMode.CONVERT, "image", "webp", folder),
            ConversionRecipe("img_avif", "AVIF", "AVF", RadialMode.CONVERT, "image", "avif", folder),
            ConversionRecipe("img_bmp", "BMP", "BMP", RadialMode.CONVERT, "image", "bmp", folder),
            ConversionRecipe("img_tiff", "TIFF", "TIF", RadialMode.CONVERT, "image", "tiff", folder),
            ConversionRecipe("img_gif", "GIF", "GIF", RadialMode.CONVERT, "image", "gif", folder),
            ConversionRecipe("img_ico", "ICO", "ICO", RadialMode.CONVERT, "image", "ico", folder),
            ConversionRecipe("img_pdf", "To PDF", "PDF", RadialMode.CONVERT, "image", "pdf", folder),
        ]
    if folder == FileCategory.PDF:
        return [
            ConversionRecipe("pdf_png", "To PNG", "PNG", RadialMode.CONVERT, "pdf", "png", folder),
            ConversionRecipe("pdf_jpg", "To JPG", "JPG", RadialMode.CONVERT, "pdf", "jpg", folder),
            ConversionRecipe("pdf_tiff", "To TIFF", "TIF", RadialMode.CONVERT, "pdf", "tiff", folder),
            ConversionRecipe("pdf_bmp", "To BMP", "BMP", RadialMode.CONVERT, "pdf", "bmp", folder),
            ConversionRecipe("pdf_txt", "To TXT", "TXT", RadialMode.CONVERT, "pdf", "txt", folder),
        ]
    if folder == FileCategory.DOCUMENT:
        return [
            ConversionRecipe("doc_pdf", "To PDF", "PDF", RadialMode.CONVERT, "document", "pdf", folder),
            ConversionRecipe("doc_html", "To HTML", "HTM", RadialMode.CONVERT, "document", "html", folder),
            ConversionRecipe("doc_txt", "To TXT", "TXT", RadialMode.CONVERT, "document", "txt", folder),
            ConversionRecipe("doc_md", "To MD", "MD", RadialMode.CONVERT, "document", "md", folder),
            ConversionRecipe("doc_rtf", "To RTF", "RTF", RadialMode.CONVERT, "document", "rtf", folder),
            ConversionRecipe("doc_docx", "To DOCX", "DOC", RadialMode.CONVERT, "document", "docx", folder),
        ]
    if folder == FileCategory.VIDEO:
        return [
            ConversionRecipe("vid_mp4", "MP4", "MP4", RadialMode.CONVERT, "video", "mp4", folder),
            ConversionRecipe("vid_1080p", "1080p", "HD", RadialMode.CONVERT, "video", "mp4_1080p", folder),
            ConversionRecipe("vid_720p", "720p", "720", RadialMode.CONVERT, "video", "mp4_720p", folder),
            ConversionRecipe("vid_gif", "GIF", "GIF", RadialMode.CONVERT, "video", "gif", folder),
            ConversionRecipe("vid_mov", "MOV", "MOV", RadialMode.CONVERT, "video", "mov", folder),
            ConversionRecipe("vid_webm", "WebM", "WBM", RadialMode.CONVERT, "video", "webm", folder),
            ConversionRecipe("vid_mkv", "MKV", "MKV", RadialMode.CONVERT, "video", "mkv", folder),
            ConversionRecipe("vid_mp3", "To MP3", "MP3", RadialMode.CONVERT, "video", "mp3", folder),
        ]
    if folder == FileCategory.AUDIO:
        return [
            ConversionRecipe("aud_mp3", "MP3", "MP3", RadialMode.CONVERT, "audio", "mp3", folder),
            ConversionRecipe("aud_wav", "WAV", "WAV", RadialMode.CONVERT, "audio", "wav", folder),
            ConversionRecipe("aud_m4a", "M4A", "M4A", RadialMode.CONVERT, "audio", "m4a", folder),
            ConversionRecipe("aud_flac", "FLAC", "FLC", RadialMode.CONVERT, "audio", "flac", folder),
            ConversionRecipe("aud_ogg", "OGG", "OGG", RadialMode.CONVERT, "audio", "ogg", folder),
            ConversionRecipe("aud_opus", "Opus", "OPS", RadialMode.CONVERT, "audio", "opus", folder),
        ]
    return [
        ConversionRecipe("arc_zip", "ZIP", "ZIP", RadialMode.CONVERT, "archive", "zip", folder),
        ConversionRecipe("arc_tar", "TAR", "TAR", RadialMode.CONVERT, "archive", "tar", folder),
        ConversionRecipe("arc_targz", "TAR.GZ", "GZ", RadialMode.CONVERT, "archive", "tar.gz", folder),
        ConversionRecipe("arc_tarbz2", "TAR.BZ2", "BZ2", RadialMode.CONVERT, "archive", "tar.bz2", folder),
        ConversionRecipe("arc_tarxz", "TAR.XZ", "XZ", RadialMode.CONVERT, "archive", "tar.xz", folder),
        ConversionRecipe("arc_extract", "Extract", "EXT", RadialMode.CONVERT, "archive", "extract", folder),
    ]


def _tools_folders() -> list[ConversionRecipe]:
    return [
        ConversionRecipe("tfolder_img", "Image", "IMG", RadialMode.TOOLS, "folder_enter", "", FileCategory.IMAGE),
        ConversionRecipe("tfolder_pdf", "PDF", "PDF", RadialMode.TOOLS, "folder_enter", "", FileCategory.PDF),
        ConversionRecipe("tfolder_vid", "Video", "VID", RadialMode.TOOLS, "folder_enter", "", FileCategory.VIDEO),
        ConversionRecipe("tfolder_priv", "Privacy", "LCK", RadialMode.TOOLS, "folder_enter", "", FileCategory.ARCHIVE),
    ]


def _tools_items(folder: FileCategory) -> list[ConversionRecipe]:
    if folder == FileCategory.IMAGE:
        return [
            ConversionRecipe("tool_nobg", "Remove BG", "BG", RadialMode.TOOLS, "tool", "remove_bg", folder),
            ConversionRecipe("tool_ocr_img", "OCR Text", "OCR", RadialMode.TOOLS, "tool", "ocr", folder),
            ConversionRecipe("tool_qr", "Read QR", "QR", RadialMode.TOOLS, "tool", "read_qr", folder),
            ConversionRecipe("tool_collage", "Collage", "GRD", RadialMode.TOOLS, "tool", "collage", folder),
            ConversionRecipe("tool_cmp500", "≤ 500 KB", "500", RadialMode.TOOLS, "tool", "compress_500kb", folder),
            ConversionRecipe("tool_cmp200", "≤ 200 KB", "200", RadialMode.TOOLS, "tool", "compress_200kb", folder),
            ConversionRecipe("tool_1080sq", "1080 Sq", "1:1", RadialMode.TOOLS, "tool", "square_1080", folder),
            ConversionRecipe("tool_hd", "Resize HD", "HD", RadialMode.TOOLS, "tool", "resize_hd", folder),
            ConversionRecipe("tool_gray", "Grayscale", "BW", RadialMode.TOOLS, "tool", "grayscale", folder),
            ConversionRecipe("tool_rot90", "Rotate 90", "ROT", RadialMode.TOOLS, "tool", "rotate_90", folder),
        ]
    if folder == FileCategory.PDF:
        return [
            ConversionRecipe("tool_pdf_merge", "Merge PDF", "MRG", RadialMode.TOOLS, "tool", "pdf_merge", folder),
            ConversionRecipe("tool_pdf_split", "Split PDF", "SPL", RadialMode.TOOLS, "tool", "pdf_split", folder),
            ConversionRecipe("tool_pdf_ocr", "OCR PDF", "OCR", RadialMode.TOOLS, "tool", "ocr", folder),
            ConversionRecipe("tool_pdf_rot", "Rotate 90", "ROT", RadialMode.TOOLS, "tool", "pdf_rotate", folder),
            ConversionRecipe("tool_pdf_rev", "Reverse", "REV", RadialMode.TOOLS, "tool", "pdf_reverse", folder),
            ConversionRecipe("tool_pdf_comp", "Compress", "CMP", RadialMode.TOOLS, "tool", "pdf_compress", folder),
        ]
    if folder == FileCategory.VIDEO:
        return [
            ConversionRecipe("tool_vid_mute", "Mute", "MTE", RadialMode.TOOLS, "tool", "video_mute", folder),
            ConversionRecipe("tool_vid_aud", "Extract Audio", "AUD", RadialMode.TOOLS, "tool", "video_extract_audio", folder),
            ConversionRecipe("tool_vid_gif", "To GIF", "GIF", RadialMode.TOOLS, "video", "gif", folder),
            ConversionRecipe("tool_vid_720", "720p MP4", "720", RadialMode.TOOLS, "video", "mp4_720p", folder),
            ConversionRecipe("tool_vid_1080", "1080p MP4", "HD", RadialMode.TOOLS, "video", "mp4_1080p", folder),
        ]
    return [
        ConversionRecipe("tool_strip_meta", "Strip Meta", "CLR", RadialMode.TOOLS, "tool", "strip_meta", folder),
        ConversionRecipe("tool_inspect", "Metadata", "INF", RadialMode.TOOLS, "action", "get_info", folder),
    ]


def _actions_folders() -> list[ConversionRecipe]:
    return [
        ConversionRecipe("afolder_copy", "Copy", "CPY", RadialMode.ACTIONS, "folder_enter", "", FileCategory.PDF),
        ConversionRecipe("afolder_org", "Organize", "ORG", RadialMode.ACTIONS, "folder_enter", "", FileCategory.DOCUMENT),
        ConversionRecipe("afolder_sys", "System", "SYS", RadialMode.ACTIONS, "folder_enter", "", FileCategory.VIDEO),
    ]


def _actions_items(folder: FileCategory) -> list[ConversionRecipe]:
    if folder == FileCategory.PDF:  # Copy
        return [
            ConversionRecipe("act_copy_files", "Copy Files", "FIL", RadialMode.ACTIONS, "action", "copy_files", folder),
            ConversionRecipe("act_copy_path", "Copy Path", "PTH", RadialMode.ACTIONS, "action", "copy_path", folder),
            ConversionRecipe("act_copy_name", "Copy Name", "NAM", RadialMode.ACTIONS, "action", "copy_name", folder),
            ConversionRecipe("act_copy_dir", "Copy Folder", "DIR", RadialMode.ACTIONS, "action", "copy_folder", folder),
            ConversionRecipe("act_sha256", "SHA-256", "SHA", RadialMode.ACTIONS, "action", "copy_sha256", folder),
            ConversionRecipe("act_base64", "Base64", "B64", RadialMode.ACTIONS, "action", "copy_base64", folder),
        ]
    if folder == FileCategory.DOCUMENT:  # Organize
        return [
            ConversionRecipe("act_move", "Move To...", "MOV", RadialMode.ACTIONS, "action", "move", folder),
            ConversionRecipe("act_dup", "Duplicate", "DUP", RadialMode.ACTIONS, "action", "duplicate", folder),
            ConversionRecipe("act_reveal", "Explorer", "EXP", RadialMode.ACTIONS, "action", "reveal", folder),
            ConversionRecipe("act_trash", "Recycle Bin", "BIN", RadialMode.ACTIONS, "action", "trash", folder),
        ]
    return [
        ConversionRecipe("act_open", "Open", "OPN", RadialMode.ACTIONS, "action", "open_default", folder),
        ConversionRecipe("act_term", "Terminal", "PS>", RadialMode.ACTIONS, "action", "terminal", folder),
        ConversionRecipe("act_info", "Properties", "INF", RadialMode.ACTIONS, "action", "get_info", folder),
    ]


def resolve_wheel_items(
    mode: RadialMode,
    folder: Optional[FileCategory] = None,
    page: int = 0,
) -> list[ConversionRecipe]:
    """Returns up to 8 wheel slices with folder back and pagination entries."""
    if folder is None:
        if mode == RadialMode.CONVERT:
            items = _convert_folders()
        elif mode == RadialMode.TOOLS:
            items = _tools_folders()
        else:
            items = _actions_folders()
    else:
        if mode == RadialMode.CONVERT:
            items = _convert_items(folder)
        elif mode == RadialMode.TOOLS:
            items = _tools_items(folder)
        else:
            items = _actions_items(folder)
        back = ConversionRecipe("folder_back", "All", "◂", mode, "folder_back", "", folder)
        return _paginate_with_prefix(items, prefix=back, mode=mode, folder=folder, page=page)

    return _paginate(items, mode=mode, folder=None, page=page)


def _paginate(
    items: list[ConversionRecipe],
    mode: RadialMode,
    folder: Optional[FileCategory],
    page: int,
) -> list[ConversionRecipe]:
    if len(items) <= MAX_SLICES_PER_PAGE:
        return items
    per_page = MAX_SLICES_PER_PAGE - 1
    total_pages = (len(items) + per_page - 1) // per_page
    p = page % total_pages
    chunk = items[p * per_page : (p + 1) * per_page]
    next_p = (p + 1) % total_pages
    nav = ConversionRecipe(
        f"nav_page_{next_p}",
        "More" if next_p > 0 else "Page 1",
        "▸",
        mode,
        "page_nav",
        str(next_p),
        folder,
    )
    return chunk + [nav]


def _paginate_with_prefix(
    items: list[ConversionRecipe],
    prefix: ConversionRecipe,
    mode: RadialMode,
    folder: Optional[FileCategory],
    page: int,
) -> list[ConversionRecipe]:
    slots = MAX_SLICES_PER_PAGE - 1
    if len(items) <= slots:
        return [prefix] + items
    per_page = slots - 1
    total_pages = (len(items) + per_page - 1) // per_page
    p = page % total_pages
    chunk = items[p * per_page : (p + 1) * per_page]
    next_p = (p + 1) % total_pages
    nav = ConversionRecipe(
        f"nav_page_{next_p}",
        "More" if next_p > 0 else "Page 1",
        "▸",
        mode,
        "page_nav",
        str(next_p),
        folder,
    )
    return [prefix] + chunk + [nav]
