"""Normal editorial cuts of actual screen recordings; originals stay intact."""
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parent


def prepare(ffmpeg, which="journal"):
    configurations = {
        "journal": ("journal.mp4", "journal-result.mp4", "journal-edited.mp4", 2.5, 6, 10),
        "listen": ("listen.mp4", "listen-player.mp4", "listen-edited.mp4", 3, 10, 13),
    }
    source, result_name, edited, first_duration, second_duration, total = configurations[which]
    original = ROOT / "raw" / source
    result = ROOT / "raw" / result_name
    target = ROOT / "raw" / edited
    if not original.is_file() or not result.is_file():
        raise SystemExit(f"{which} edit needs {original.name} and {result.name}")
    if target.is_file() and target.stat().st_mtime >= max(original.stat().st_mtime, result.stat().st_mtime):
        return
    # Keep the parsed input, then cut to the actual saved row. Hold only the
    # saved result as needed; never loop or synthesize an interaction.
    filters = (f"[0:v]trim=duration={first_duration},setpts=PTS-STARTPTS,fps=30[a];"
               f"[1:v]trim=duration={second_duration},setpts=PTS-STARTPTS,fps=30,tpad=stop_mode=clone:stop_duration={total}[b];"
               f"[a][b]concat=n=2:v=1:a=0,trim=duration={total},format=yuv420p[v]")
    subprocess.run([ffmpeg, "-y", "-hide_banner", "-loglevel", "warning", "-i", str(original), "-i", str(result), "-filter_complex", filters, "-map", "[v]", "-an", "-t", str(total), "-r", "30", "-c:v", "libx264", "-preset", "fast", "-crf", "18", str(target)], check=True)

