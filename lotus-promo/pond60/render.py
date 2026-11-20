"""Render a reproducible 60-second film from actual Android screen recordings.

The timeline is the source of truth for picture, captions, chapter marks and score.
No app interaction is fabricated: clips are trimmed at their given in-point and
shown at normal speed unless a timeline entry explicitly sets speed.
"""
from __future__ import annotations

import argparse
import json
import math
import os
from pathlib import Path
import random
import re
import shutil
import subprocess
import sys
import wave

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent
OUT = ROOT / "out"
FONT_DEFAULT = "/System/Library/Fonts/STHeiti Medium.ttc"


def binary(name, env, candidates):
    value = os.environ.get(env) or shutil.which(name)
    if value:
        return value
    for item in candidates:
        if Path(item).is_file():
            return item
    raise SystemExit(f"Set {env} to an installed {name} executable.")


def ffmpeg_path():
    return binary("ffmpeg", "FFMPEG", [
        "/private/tmp/lotus-promo-tools/imageio_ffmpeg/binaries/ffmpeg-macos-aarch64-v9.0",
    ])


def run(command, **kwargs):
    print("Running:", " ".join(map(str, command[:5])), flush=True)
    return subprocess.run(list(map(str, command)), check=True, **kwargs)


def font(size):
    local = ROOT / "fonts" / "NotoSansCJK-Regular.ttc"
    default = str(local) if local.is_file() else FONT_DEFAULT
    chosen = os.environ.get("LOTUS_DEMO_FONT", default)
    # Android's TTC contains JP, KR, SC, TC and HK; select Simplified Chinese.
    index = 2 if Path(chosen).name == "NotoSansCJK-Regular.ttc" else 0
    return ImageFont.truetype(chosen, size, index=index)


def multiline(draw, position, text, face, fill, spacing=14):
    x, y = position
    for line in text.split("\n"):
        draw.text((x, y), line, font=face, fill=fill)
        y += face.size + spacing
    return y


def base_paper(width, height):
    paper = Image.new("RGB", (width, height), "#f4eee2")
    d = ImageDraw.Draw(paper)
    rng = random.Random(114)
    for _ in range(55000):
        x, y = rng.randrange(width), rng.randrange(height)
        d.point((x, y), fill=rng.choice(["#f0e9dc", "#f6f1e8", "#ede4d4"]))
    wash = Image.new("RGBA", paper.size)
    wd = ImageDraw.Draw(wash)
    wd.ellipse((-240, -280, 550, 500), fill="#cfb69a28")
    wd.ellipse((1100, 700, 2000, 1400), fill="#9aada22e")
    return Image.alpha_composite(paper.convert("RGBA"), wash.filter(ImageFilter.GaussianBlur(110)))


def make_background(data, scene, index):
    width, height = data["size"]
    im = base_paper(width, height)
    d = ImageDraw.Draw(im)
    ink, muted, accent = "#403b34", "#867c6c", "#9d7156"
    d.text((112, 58), "莲 宝  ·  放 生 池", font=font(39), fill=accent)
    d.text((112, 118), "一 分 钟 · 实 际 游 玩", font=font(22), fill=muted)
    d.line((112, 174, 1190, 174), fill="#ccbaa4", width=2)
    d.text((112, 212), f"{index + 1:02d} / {scene['label']}", font=font(27), fill=accent)
    # One compact heading leaves the large detail view as the hero.
    title = scene["title"].replace("\n", "，")
    d.text((108, 264), title, font=font(53), fill=ink)
    d.text((112, 350), scene["body"].replace("\n", ""), font=font(28), fill=muted)
    d.rounded_rectangle((112, 911, 1190, 979), radius=18, fill="#e9dfce")
    d.ellipse((137, 938, 151, 952), fill="#a1775d")
    d.text((175, 925), scene["action"], font=font(27), fill="#675647")
    screen=data["screen"]
    x,y,sw,sh=(screen[k] for k in ("x","y","width","height"))
    shadow=Image.new("RGBA", im.size);sd=ImageDraw.Draw(shadow)
    sd.rounded_rectangle((x-14,y-8,x+sw+15,y+sh+16),30,fill=(71,48,30,56))
    im=Image.alpha_composite(im,shadow.filter(ImageFilter.GaussianBlur(20)))
    d=ImageDraw.Draw(im)
    d.rounded_rectangle((x-8,y-8,x+sw+8,y+sh+8),28,fill="#fffdf8")
    d.rectangle((x,y,x+sw,y+sh),fill="#fafafa")
    labels=["入池","放鱼","拖鱼","喂食","水纹","地图","回池"]
    for n,label in enumerate(labels):
        lx=112+n*150
        d.line((lx,1014,lx+120,1014),fill=accent if n==index else "#d4c8b5",width=4 if n==index else 2)
        d.text((lx,1030),label,font=font(18),fill=accent if n==index else "#a39886")
    return im.convert("RGB")


def timecode(t):
    ms = round(t * 1000)
    return f"{ms // 3600000:02d}:{ms // 60000 % 60:02d}:{ms // 1000 % 60:02d},{ms % 1000:03d}"


def captions(data):
    lines = []
    for i, s in enumerate(data["chapters"], 1):
        lines += [str(i), f"{timecode(s['start'])} --> {timecode(s['end'])}", s["title"].replace("\n", "，"), s["action"], ""]
    (ROOT / "lotus-pond-60-zh-CN.srt").write_text("\n".join(lines), encoding="utf-8")


def make_score(data):
    # Original pentatonic, soft plucked tones. No existing melody or chant used.
    import numpy as np
    sr = 48000
    duration = data["duration"]
    out = np.zeros((int(sr * duration), 2), dtype=np.float64)
    rng = np.random.default_rng(114)
    pitches = [62, 67, 69, 74, 69, 67, 64, 62, 69, 74, 76, 74]
    events = []
    for i, at in enumerate(range(0, int(duration) - 3, 2)):
        midi = pitches[i % len(pitches)]
        events.append((at + 0.22, midi, 0.13, -0.18 if i % 2 else 0.18))
        if i % 4 == 1:
            events.append((at + 1.22, midi + 7, 0.065, 0.3))
    for at, midi, gain, pan in events:
        hz = 440 * 2 ** ((midi - 69) / 12)
        age = np.arange(int(sr * 3.4)) / sr
        env = (1 - np.exp(-age * 80)) * np.exp(-age * 1.9)
        tone = (np.sin(2 * np.pi * hz * age) + 0.22 * np.sin(2 * np.pi * hz * 2.004 * age) + 0.08 * np.sin(2 * np.pi * hz * 3.01 * age)) * env * gain
        offset = int(at * sr)
        count = min(len(tone), len(out) - offset)
        out[offset:offset+count, 0] += tone[:count] * math.sqrt((1 - pan)/2)
        out[offset:offset+count, 1] += tone[:count] * math.sqrt((1 + pan)/2)
    # Short paper sounds accompany chapter changes; no synthetic clicks imply an app effect.
    for scene in data["chapters"][1:]:
        start = max(0, scene["start"] - 0.09)
        n = int(sr * 0.17)
        noise = rng.normal(0, 1, n)
        noise = np.convolve(noise, np.ones(9)/9, mode="same")
        noise *= np.sin(np.linspace(0, np.pi, n)) ** 2 * 0.025
        at = int(start * sr)
        out[at:at+n] += noise[:, None]
    # Original soft water foley aligned to the visible releases, feeding and touch cues.
    # Editorial sound design only: no sacred chant is treated as a game cue.
    for at in [7.35, 11.35, 20.4, 25.4, 31.5, 37.5, 43.2, 45.5, 49.2]:
        age=np.arange(int(sr*0.6))/sr
        drop=(np.sin(2*np.pi*(680*age-260*age*age))*np.exp(-age*13)
              + rng.normal(0,0.08,len(age))*np.exp(-age*8))*0.014
        offset=int(at*sr);count=min(len(drop),len(out)-offset)
        out[offset:offset+count]+=drop[:count,None]
    t = np.arange(len(out))/sr
    envelope = np.minimum(1, t/1.2) * np.minimum(1, (duration-t)/2)
    for pause in [28.5, 49.5]:
        envelope *= 1 - 0.95 * np.exp(-((t-pause)/0.27)**4)
    out *= envelope[:, None]
    with wave.open(str(OUT / "score.wav"), "wb") as f:
        f.setnchannels(2); f.setsampwidth(2); f.setframerate(sr)
        f.writeframes((np.clip(out, -1, 1)*32767).astype("<i2").tobytes())


def clip_duration(ffmpeg, clip):
    p = subprocess.run([ffmpeg, "-hide_banner", "-i", str(clip)], capture_output=True, text=True)
    match = re.search(r"Duration: (\d+):(\d+):(\d+(?:\.\d+)?)", p.stderr)
    if not match:
        raise SystemExit(f"Cannot read duration: {clip}")
    h, m, s = map(float, match.groups())
    return h*3600+m*60+s


def normalizer(ffmpeg):
    measurement = subprocess.run([ffmpeg, "-hide_banner", "-i", str(OUT / "score.wav"), "-af", "loudnorm=I=-14:TP=-1.5:LRA=7:print_format=json", "-f", "null", "-"], capture_output=True, text=True, check=True)
    match = re.search(r'\{\s*"input_i".*?\}', measurement.stderr, re.S)
    if not match:
        raise SystemExit("Cannot read the audio loudness measurement")
    measured = json.loads(match.group(0))
    (OUT / "loudness-pass1.json").write_text(json.dumps(measured, indent=2)+"\n")
    return ("loudnorm=I=-14:TP=-1.5:LRA=7:linear=true:"
            f"measured_I={measured['input_i']}:measured_TP={measured['input_tp']}:"
            f"measured_LRA={measured['input_lra']}:measured_thresh={measured['input_thresh']}:"
            f"offset={measured['target_offset']}")


def verify(data):
    ffmpeg = ffmpeg_path()
    movie = ROOT / "lotus-pond-60-zh-CN.mp4"
    with (ROOT / "verification.log").open("w") as log:
        run([ffmpeg, "-hide_banner", "-i", movie, "-vf", "blackdetect=d=0.1:pix_th=0.1", "-af", "ebur128=peak=true", "-f", "null", "-"], stdout=log, stderr=log)
    run([ffmpeg, "-y", "-hide_banner", "-loglevel", "error", "-i", movie, "-vf", "fps=1/3:start_time=0,scale=480:-1,tile=5x4", "-frames:v", "1", "-update", "1", ROOT / "contact-sheet.jpg"])
    report=(ROOT/"verification.log").read_text()
    loudness=re.findall(r"Integrated loudness:\s+I:\s+(-?[\d.]+) LUFS",report)
    peak=re.findall(r"True peak:\s+Peak:\s+(-?[\d.]+) dBFS",report)
    black=len(re.findall(r"black_start:",report))
    (ROOT/"QA.md").write_text(
        "# 成片核对\n\n"
        f"- 格式：{data['duration']}秒，{data['size'][0]}×{data['size'][1]}，{data['fps']}fps，H.264 + AAC。\n"
        f"- 已完整解码；黑画面检测区间：{black}。\n"
        f"- 整体响度：{loudness[-1] if loudness else '见日志'} LUFS；真峰值：{peak[-1] if peak else '见日志'} dBFS。\n"
        "- 关键区域来自同一原录屏同步裁切，没有重绘 UI。\n"
        "- 原始录屏、正常剪接脚本和分段输出均已保留。\n"
        "- 画面为真实模拟器的放生池游戏录屏。\n"
        "- 配乐为原创合成；无讲经音频、无旁白。\n"
        "- 已做逐段抽帧与解码、黑画面、响度检查；未完成人工有声通看。\n\n"
        "完整测量见 verification.log，画面总览见 contact-sheet.jpg。\n",encoding="utf-8")
    print("Decoded every video frame and audio sample. See verification.log and contact-sheet.jpg.", flush=True)


def prepare(data):
    OUT.mkdir(exist_ok=True)
    captions(data)
    for i, scene in enumerate(data["chapters"]):
        make_background(data, scene, i).save(OUT / f"bg-{i:02d}.png")
        focus = scene.get("focus") or next(iter(scene.get("focuses", [])), None)
        if focus:
            panel = Image.new("RGBA", tuple(data["size"]))
            pd=ImageDraw.Draw(panel)
            pd.rounded_rectangle((108, 430, 1194, 886),radius=18,fill="#fffdf8",outline="#cdbda8",width=2)
            pd.text((112,396),scene.get("focus_caption",focus.get("caption","实际界面放大")),font=font(22),fill="#9d7156")
            panel.save(OUT/f"focus-{i:02d}.png")


def render(data, only=None, assemble_only=False):
    ffmpeg = ffmpeg_path()
    prepare(data)
    screen = data["screen"]
    width, height = data["size"]
    fps = data["fps"]
    scenes = data["chapters"]
    for i, scene in enumerate(scenes):
        if assemble_only:
            continue
        if only is not None and i != only:
            continue
        clip = ROOT / scene["clip"]
        if not clip.is_file():
            raise SystemExit(f"Missing real screen recording: {clip}")
        duration = scene["end"] - scene["start"]
        available = clip_duration(ffmpeg, clip) - scene.get("in", 0)
        if available <= 0:
            raise SystemExit(f"Clip in-point is past the end: {clip}")
        speed = scene.get("speed", 1.0)
        # No looping of interactions. If shorter, hold only the clip's final frame.
        if available / speed < duration - 0.5:
            print(f"NOTE: {clip.name} holds its final frame for {duration-available/speed:.2f}s", flush=True)
        source = f"[1:v]setpts=(PTS-STARTPTS)/{speed},fps={fps},tpad=stop_mode=clone:stop_duration={duration}"
        phone = f"scale={screen['width']}:{screen['height']}:force_original_aspect_ratio=decrease,pad={screen['width']}:{screen['height']}:(ow-iw)/2:(oh-ih)/2:color=white"
        focuses = scene.get("focuses", []) or ([scene["focus"]] if scene.get("focus") else [])
        if focuses:
            outlets = "[p]" + "".join(f"[c{n}]" for n in range(len(focuses)))
            fg = source + f",split={len(focuses)+1}{outlets};[p]" + phone + "[phone];"
            active = '+'.join(f"between(t,{f.get('from',0)},{f.get('to',duration)})" for f in focuses)
            fg += f"[0:v][phone]overlay={screen['x']}:{screen['y']}:shortest=1[before];"
            fg += f"[before][2:v]overlay=0:0:enable='{active}'[full0];"
            for n, focus in enumerate(focuses):
                cx,cy,cw,ch = focus["rect"]
                start,end = focus.get("from", 0),focus.get("to", duration)
                fg += f"[c{n}]crop={cw}:{ch}:{cx}:{cy},scale=1062:432:force_original_aspect_ratio=decrease,pad=1062:432:(ow-iw)/2:(oh-ih)/2:color=white[detail{n}];"
                fg += f"[full{n}][detail{n}]overlay=120:442:enable='between(t,{start},{end})'[full{n+1}];"
            fg += f"[full{len(focuses)}]format=yuv420p[v]"
        else:
            fg = source + "[p];[p]" + phone + f"[phone];[0:v][phone]overlay={screen['x']}:{screen['y']}:shortest=1,format=yuv420p[v]"
        command = [ffmpeg, "-y", "-hide_banner", "-loglevel", "warning", "-loop", "1", "-framerate", str(fps), "-i", OUT / f"bg-{i:02d}.png", "-ss", scene.get("in", 0), "-i", clip]
        if focuses:
            command += ["-loop","1","-framerate",str(fps),"-i",OUT/f"focus-{i:02d}.png"]
        command += ["-filter_complex", fg, "-map", "[v]", "-an", "-t", duration, "-r", fps, "-c:v", "libx264", "-preset", "fast", "-crf", "18", OUT / f"part-{i:02d}.mp4"]
        run(command)
    if only is not None:
        return
    for i in range(len(scenes)):
        if not (OUT / f"part-{i:02d}.mp4").is_file():
            raise SystemExit(f"Missing rendered segment: part-{i:02d}.mp4")
    make_score(data)
    (OUT / "concat.txt").write_text("\n".join(f"file 'part-{i:02d}.mp4'" for i in range(len(scenes)))+"\n")
    run([ffmpeg, "-y", "-hide_banner", "-loglevel", "warning", "-f", "concat", "-safe", "0", "-i", OUT / "concat.txt", "-c", "copy", OUT / "picture.mp4"])
    run([ffmpeg, "-y", "-hide_banner", "-loglevel", "warning", "-i", OUT / "picture.mp4", "-i", OUT / "score.wav", "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-af", normalizer(ffmpeg), "-c:a", "aac", "-b:a", "192k", "-ar", "48000", "-t", data["duration"], "-movflags", "+faststart", ROOT / "lotus-pond-60-zh-CN.mp4"])
    run([ffmpeg, "-y", "-hide_banner", "-loglevel", "error", "-ss", "3", "-i", ROOT / "lotus-pond-60-zh-CN.mp4", "-frames:v", "1", "-update", "1", ROOT / "poster.jpg"])
    # These are files independent reviewers can open without running the source.
    verify(data)
    print(f"Finished: {ROOT / 'lotus-pond-60-zh-CN.mp4'}", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--prepare", action="store_true", help="Render title boards and captions only")
    parser.add_argument("--part", type=int, help="Render one timeline segment, zero-based")
    parser.add_argument("--verify", action="store_true", help="Decode and measure an existing final film; make the contact sheet")
    parser.add_argument("--assemble", action="store_true", help="Reuse all existing segment videos and only build score/final film/review files")
    args = parser.parse_args()
    data = json.loads((ROOT / "timeline.json").read_text(encoding="utf-8"))
    if sum(s["end"]-s["start"] for s in data["chapters"]) != data["duration"]:
        raise SystemExit("Timeline segments do not add up to the film duration")
    if args.verify:
        verify(data)
    elif args.prepare:
        prepare(data)
    else:
        render(data, args.part, args.assemble)
