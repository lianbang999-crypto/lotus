"""Footage-led, sound-off-first 16:9 Lotus films, from original emulator captures."""
from pathlib import Path
import argparse
import json
import math
import os
import re
import subprocess
import wave

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent
FF = os.environ.get('FFMPEG', '/private/tmp/lotus-promo-tools/imageio_ffmpeg/binaries/ffmpeg-macos-aarch64-v9.0')
FONT = ROOT.parent / 'experience60/fonts/NotoSansCJK-Regular.ttc'
W, H, FPS = 1920, 1080, 30


def run(args, **kw):
    return subprocess.run([str(v) for v in args], check=True, **kw)


def face(size):
    return ImageFont.truetype(str(FONT), size, index=2)


def overlay(title, shot):
    im = Image.new('RGBA', (W, H))
    d = ImageDraw.Draw(im)
    # The bottom gradient protects one caption without putting a slide over the picture.
    for y in range(770, H):
        d.line((0, y, W, y), fill=(37, 37, 30, int(210 * ((y-770)/310)**.7)))
    label = f'莲宝 · {title}'
    box = d.textbbox((0, 0), label, font=face(28))
    d.rounded_rectangle((74, 54, 113+box[2], 112), radius=13, fill=(50, 51, 42, 190))
    d.text((94, 63), label, font=face(28), fill='#fff6e7')
    d.text((W-270, 70), '实际操作实录', font=face(24), fill='#f9f6ed', stroke_width=1, stroke_fill='#514b40')
    if shot.get('focuses'):
        d.text((920, 298), '同帧近看', font=face(28), fill='#fff9ed', stroke_width=1, stroke_fill='#514b40')
    cap, key = shot['caption'], shot.get('keyword', '')
    x, y = 110, 907
    if key and key in cap:
        before, after = cap.split(key, 1)
        for segment, marked in [(before, False), (key, True), (after, False)]:
            width = d.textlength(segment, font=face(80))
            if marked:
                d.rounded_rectangle((x-12, y+8, x+width+12, y+105), radius=7, fill='#e9bc64')
            d.text((x, y), segment, font=face(80), fill='#37372f' if marked else '#fff9ed', stroke_width=1)
            x += width
    else:
        d.text((x, y), cap, font=face(80), fill='#fff9ed', stroke_width=1)
    return im


def stamp(t):
    ms = round(t*1000)
    return f'{ms//3600000:02}:{ms//60000%60:02}:{ms//1000%60:02},{ms%1000:03}'


def audio(data, out):
    """Original 96 BPM mallets, a soft pulse, two literal silences and edit foley."""
    sr, duration = 48000, data.get('duration', 60)
    a = np.zeros((sr*duration, 2), dtype=np.float64)
    rng = np.random.default_rng(20261114)
    notes = [62, 69, 74, 65, 69, 72, 62, 67, 69, 65, 72, 74]
    beat = 60/96
    for i, at in enumerate(np.arange(.16, duration-2.8, beat*2)):
        t = np.arange(int(sr*2.6))/sr
        hz = 440*2**((notes[i%len(notes)]-69)/12)
        envelope = (1-np.exp(-90*t))*np.exp(-2.6*t)
        tone = (np.sin(2*np.pi*hz*t)+.18*np.sin(2*np.pi*hz*3.98*t))*envelope*.11
        start = int(at*sr)
        n = min(len(tone), len(a)-start)
        a[start:start+n, i%2] += tone[:n]
        a[start:start+n, 1-i%2] += tone[:n]*.63
    for at in np.arange(0, duration-1, beat*2):
        t = np.arange(int(sr*.18))/sr
        pulse = np.sin(2*np.pi*(85*t-70*t*t))*np.exp(-35*t)*.025
        start = int(at*sr)
        a[start:start+len(pulse)] += pulse[:, None]
    for shot in data['shots'][1:]:
        n = int(sr*.11)
        noise = rng.normal(0, 1, n)
        noise = np.convolve(noise, np.ones(12)/12, mode='same')
        noise *= np.sin(np.linspace(0, np.pi, n))**2*.018
        at = max(0, int((shot['start']-.04)*sr))
        a[at:at+n] += noise[:, None]
    tt = np.arange(len(a))/sr
    env = np.minimum(1, tt/.3)*np.minimum(1, (duration-tt)/1.8)
    for start in [18.7, 47.0]:
        silence = (tt >= start) & (tt <= start+.38)
        env[silence] = 0
    a *= env[:, None]
    with wave.open(str(out/'score.wav'), 'wb') as f:
        f.setnchannels(2); f.setsampwidth(2); f.setframerate(sr)
        f.writeframes((np.clip(a, -1, 1)*32767).astype('<i2').tobytes())


def render_shot(kind, title, shot, idx, out):
    path = (ROOT / shot['clip']).resolve()
    duration = shot['end']-shot['start']
    if not path.is_file():
        raise ValueError(f'Missing actual footage: {path}')
    overlay(title, shot).save(out/f'caption-{idx:02}.png')
    x, y, w, h = shot['crop']
    mode = shot.get('mode', 'hero')
    focuses = shot.get('focuses', [])
    raw = f'[0:v]setpts=PTS-STARTPTS,fps={FPS},trim=duration={duration},tpad=stop_mode=clone:stop_duration={duration}'
    if focuses:
        raw += f',split={len(focuses)+1}[base]' + ''.join(f'[z{n}]' for n in range(len(focuses))) + ';[base]'
        source = raw+f'crop={w}:{h}:{x}:{y}'
    else:
        source = raw+f',crop={w}:{h}:{x}:{y}'
    if mode == 'hero' and w/h > 1.4:
        graph = source+f',scale={W}:{H}:force_original_aspect_ratio=increase,crop={W}:{H}[pic];'
    else:
        # Fit a tall gesture in full; a blurred copy fills the surrounding horizontal canvas.
        # The sharp foreground is the recording, with its original proportions unchanged.
        graph = source+' ,split=2[bg][main];'.replace(' ', '')
        graph += f'[bg]scale={W}:{H}:force_original_aspect_ratio=increase,crop={W}:{H},boxblur=35:2,eq=brightness=-0.08:saturation=0.65[back];'
        graph += f'[main]scale={850 if focuses else 1640}:850:force_original_aspect_ratio=decrease[front];'
        graph += f'[back][front]overlay={100 if focuses else "(W-w)/2"}:28[pic];'
    for n, f in enumerate(focuses):
        fx,fy,fw,fh = f['rect']
        graph += f'[z{n}]crop={fw}:{fh}:{fx}:{fy},scale=960:180:force_original_aspect_ratio=decrease,pad=960:180:(ow-iw)/2:(oh-ih)/2:color=0xfbf7ee[zoom{n}];'
        graph += f"[{'pic' if n == 0 else 'detail'+str(n)}][zoom{n}]overlay=900:350:enable='between(t,{f['from']},{f['to']})'[detail{n+1}];"
    final = f'detail{len(focuses)}' if focuses else 'pic'
    # A restrained caption lift is a native caption-led move. The actual footage stays at 1x.
    graph += f"[1:v]fade=t=in:st=0:d=0.12:alpha=1[cap];[{final}][cap]overlay=0:'12*(1-min(t/0.18,1))':shortest=1,format=yuv420p[v]"
    print(f'{kind} {idx:02} {shot["id"]} {duration}s', flush=True)
    run([FF, '-y', '-hide_banner', '-loglevel', 'error', '-ss', shot.get('in', 0), '-i', path,
         '-loop', '1', '-framerate', FPS, '-i', out/f'caption-{idx:02}.png',
         '-filter_complex', graph, '-map', '[v]', '-an', '-t', duration, '-r', FPS,
         '-c:v', 'libx264', '-preset', 'fast', '-crf', '18', out/f'part-{idx:02}.mp4'])


def verify(kind, data, movie, out):
    with (ROOT/f'{kind}-verification.log').open('w') as f:
        run([FF, '-hide_banner', '-i', movie, '-vf', 'blackdetect=d=0.1:pix_th=0.1',
             '-af', 'ebur128=peak=true', '-f', 'null', '-'], stdout=f, stderr=f)
    run([FF, '-y', '-hide_banner', '-loglevel', 'error', '-i', movie,
         '-vf', 'fps=1/2:start_time=0,scale=384:-1,tile=5x6', '-frames:v', '1', '-update', '1', ROOT/f'{kind}-contact-sheet.jpg'])
    run([FF, '-y', '-hide_banner', '-loglevel', 'error', '-ss', '1', '-i', movie,
         '-frames:v', '1', '-update', '1', ROOT/f'{kind}-poster.jpg'])
    report = (ROOT/f'{kind}-verification.log').read_text()
    loud = re.findall(r'Integrated loudness:\s+I:\s+(-?[\d.]+) LUFS', report)
    peak = re.findall(r'True peak:\s+Peak:\s+(-?[\d.]+) dBFS', report)
    (ROOT/f'{kind}-QA.md').write_text(
        f'# {data["title"]} 核对\n\n'
        f'- 60秒，1920×1080，16:9，30fps，H.264 + AAC。\n'
        f'- 全片解码通过；黑画面区间 {report.count("black_start:")}。\n'
        f'- 响度 {loud[-1] if loud else "见日志"} LUFS，真峰值 {peak[-1] if peak else "见日志"} dBFS。\n'
        '- 全部界面来自原录屏，保持实际速度；纵向手势按比例完整呈现。\n'
        '- 原片较短时仅定格末帧，不循环动作。示例文字是功能演示记录。\n'
        '- 无旁白；原创新配乐，无商业录音。未完成人工有声通看。\n'
        '- 画面总览为每2秒一帧；素材时间与裁切见JSON。\n', encoding='utf-8')


def main(kind, only=None, assemble=False, check=False):
    data = json.loads((ROOT/f'{kind}.json').read_text())
    out = ROOT/'out'/kind
    out.mkdir(parents=True, exist_ok=True)
    shots = data['shots']
    assert shots[0]['start'] == 0 and shots[-1]['end'] == 60
    assert all(a['end'] == b['start'] for a,b in zip(shots, shots[1:]))
    movie = ROOT/f'lotus-{kind}-social-60-zh-CN.mp4'
    if check:
        return verify(kind, data, movie, out)
    (ROOT/f'lotus-{kind}-social-60-zh-CN.srt').write_text('\n'.join(
        f'{i+1}\n{stamp(s["start"])} --> {stamp(s["end"])}\n{s["caption"]}\n' for i,s in enumerate(shots)), encoding='utf-8')
    if not assemble:
        for i, shot in enumerate(shots):
            if only is None or only == i:
                render_shot(kind, data['title'], shot, i, out)
    if only is not None:
        return
    audio(data, out)
    (out/'concat.txt').write_text(''.join(f"file 'part-{i:02}.mp4'\n" for i in range(len(shots))))
    run([FF, '-y', '-hide_banner', '-loglevel', 'error', '-f', 'concat', '-safe', '0', '-i', out/'concat.txt', '-c', 'copy', out/'picture.mp4'])
    measured = subprocess.run([FF, '-hide_banner', '-i', str(out/'score.wav'), '-af',
        'loudnorm=I=-14:TP=-1.5:LRA=7:print_format=json', '-f', 'null', '-'], capture_output=True, text=True, check=True)
    value = json.loads(re.search(r'\{\s*"input_i".*?\}', measured.stderr, re.S).group())
    norm = ('loudnorm=I=-14:TP=-1.5:LRA=7:linear=true:'
            f'measured_I={value["input_i"]}:measured_TP={value["input_tp"]}:measured_LRA={value["input_lra"]}:'
            f'measured_thresh={value["input_thresh"]}:offset={value["target_offset"]}')
    run([FF, '-y', '-hide_banner', '-loglevel', 'error', '-i', out/'picture.mp4', '-i', out/'score.wav',
         '-map', '0:v', '-map', '1:a', '-c:v', 'copy', '-af', norm, '-c:a', 'aac', '-b:a', '192k',
         '-ar', '48000', '-t', '60', '-movflags', '+faststart', movie])
    verify(kind, data, movie, out)


if __name__ == '__main__':
    p = argparse.ArgumentParser()
    p.add_argument('kind', choices=['pond', 'ledger'])
    p.add_argument('--part', type=int)
    p.add_argument('--assemble', action='store_true')
    p.add_argument('--verify', action='store_true')
    a = p.parse_args()
    main(a.kind, a.part, a.assemble, a.verify)
