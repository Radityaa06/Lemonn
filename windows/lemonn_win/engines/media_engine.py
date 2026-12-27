# Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
# Unauthorized copying, modification, or distribution is strictly prohibited.
"""Video & Audio conversions (MP4, 1080p, 720p, GIF, MOV, WebM, MKV, MP3, WAV, M4A, FLAC, OGG, Opus)."""

from __future__ import annotations

from pathlib import Path

from lemonn_win.engines.external_tools import ConverterError, tools
from lemonn_win.models import ConversionOptions


def _require_ffmpeg() -> str:
    ffmpeg = tools.path("ffmpeg")
    if not ffmpeg:
        raise ConverterError(
            "Video/audio conversion requires free open-source FFmpeg. "
            "Install on Windows: winget install Gyan.FFmpeg"
        )
    return ffmpeg


def convert_video(input_path: Path, output_path: Path, preset: str, options: ConversionOptions) -> Path:
    ffmpeg = _require_ffmpeg()
    p = preset.lower()

    if p == "gif":
        vf = "fps=10,scale='min(640,iw)':-1:flags=lanczos,split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse"
        tools.run_process([ffmpeg, "-y", "-i", str(input_path), "-vf", vf, str(output_path)])
        return output_path
    if p == "mp4_1080p":
        tools.run_process([
            ffmpeg, "-y", "-i", str(input_path),
            "-vf", "scale='min(1920,iw)':-2", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "22", "-preset", "medium",
            "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", str(output_path),
        ])
        return output_path
    if p == "mp4_720p":
        tools.run_process([
            ffmpeg, "-y", "-i", str(input_path),
            "-vf", "scale='min(1280,iw)':-2", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "23", "-preset", "medium",
            "-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", str(output_path),
        ])
        return output_path
    if p == "mp3":
        return convert_audio(input_path, output_path, "mp3", options)
    if p == "webm":
        tools.run_process([ffmpeg, "-y", "-i", str(input_path), "-c:v", "libvpx-vp9", "-crf", "32", "-b:v", "0", "-c:a", "libopus", str(output_path)])
        return output_path

    tools.run_process([ffmpeg, "-y", "-i", str(input_path), "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "22", "-c:a", "aac", "-movflags", "+faststart", str(output_path)])
    return output_path


def mute_video(input_path: Path, output_path: Path) -> Path:
    ffmpeg = _require_ffmpeg()
    tools.run_process([ffmpeg, "-y", "-i", str(input_path), "-c:v", "copy", "-an", str(output_path)])
    return output_path


def convert_audio(input_path: Path, output_path: Path, fmt: str, options: ConversionOptions) -> Path:
    ffmpeg = _require_ffmpeg()
    br = f"{options.audio_bitrate_kbps}k"
    target = fmt.lower().lstrip(".")
    args = [ffmpeg, "-y", "-i", str(input_path), "-vn"]
    if target == "mp3":
        args += ["-c:a", "libmp3lame", "-b:a", br]
    elif target == "m4a":
        args += ["-c:a", "aac", "-b:a", br]
    elif target == "ogg":
        args += ["-c:a", "libvorbis", "-b:a", br]
    elif target == "opus":
        args += ["-c:a", "libopus", "-b:a", br]
    elif target == "flac":
        args += ["-c:a", "flac"]
    elif target == "wav":
        args += ["-c:a", "pcm_s16le"]
    args.append(str(output_path))
    tools.run_process(args)
    return output_path
