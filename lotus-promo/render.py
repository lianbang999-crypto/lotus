from PIL import Image, ImageDraw, ImageFont, ImageFilter
import math, os, random, struct, subprocess, wave
from pathlib import Path

ROOT = Path(__file__).resolve().parent
FFMPEG = os.environ.get('FFMPEG', '/private/tmp/lotus-promo-tools/imageio_ffmpeg/binaries/ffmpeg-macos-aarch64-v9.0')
W, H, FPS, DURATION = 1280, 720, 24, 28
FONT = '/System/Library/Fonts/STHeiti Medium.ttc'
title = ImageFont.truetype(FONT, 56)
small = ImageFont.truetype(FONT, 27)
brand = ImageFont.truetype(FONT, 31)
scenes = [
    (0, 5, 'home.png', '把修行，安放在日常', '蓮寶'),
    (5, 11, 'practice.png', '一聲佛號，一份日常功課', '功課'),
    (11, 17, 'journal.png', '日子與心事，輕輕記下', '日曆'),
    (17, 23, 'books.png', '經教在手，隨時閱讀', '閱讀'),
    (23, 28, 'home.png', '信願持名，敦倫盡分', '蓮寶'),
]
screens = {}
for _, _, path, _, _ in scenes:
    im = Image.open(ROOT / 'assets' / path).convert('RGB')
    im.thumbnail((260, 590), Image.Resampling.LANCZOS)
    screens[path] = im

random.seed(41)
bg = Image.new('RGB', (W, H), '#f1e9d9')
d = ImageDraw.Draw(bg)
for _ in range(16000):
    x, y = random.randrange(W), random.randrange(H)
    shade = random.choice(['#eee4d3', '#f3ecdf', '#e9dfcc'])
    d.point((x, y), fill=shade)
for x, y, r, color in [(60, 92, 175, '#e9d7c2'), (1190, 650, 200, '#d8e0d6')]:
    wash = Image.new('RGBA', (W, H)); ImageDraw.Draw(wash).ellipse((x-r,y-r,x+r,y+r), fill=color+'55')
    bg = Image.alpha_composite(bg.convert('RGBA'), wash.filter(ImageFilter.GaussianBlur(70))).convert('RGB')

def frame(t):
    idx = next((i for i, (a,b,*_) in enumerate(scenes) if a <= t < b), len(scenes)-1)
    start, end, filename, heading, label = scenes[idx]
    local = t-start
    im = bg.copy().convert('RGBA')
    draw = ImageDraw.Draw(im)
    draw.text((95, 83), '蓮 寶', font=brand, fill='#856552')
    draw.line((95, 142, 560, 142), fill='#baa28a', width=2)
    draw.text((95, 249), label, font=small, fill='#9e7865')
    draw.text((95, 311), heading, font=title, fill='#473b35')
    draw.text((97, 422), '修行與生活，從容同行', font=small, fill='#897d6f')
    draw.text((97, 642), 'LOTUS  ·  蓮寶', font=small, fill='#a39582')
    screen = screens[filename]
    x = 811 + round(5 * math.sin(t/8))
    y = 63 - round(3 * math.cos(t/7))
    sw, sh = screen.size
    shadow = Image.new('RGBA', (W,H)); sd = ImageDraw.Draw(shadow)
    sd.rounded_rectangle((x-13,y-11,x+sw+13,y+sh+15), radius=25, fill=(75,53,40,65))
    im = Image.alpha_composite(im, shadow.filter(ImageFilter.GaussianBlur(18)))
    card = ImageDraw.Draw(im)
    card.rounded_rectangle((x-9,y-9,x+sw+9,y+sh+9), radius=23, fill='#fffdf8')
    im.alpha_composite(screen.convert('RGBA'), (x,y))
    alpha = min(1, local/0.6, (end-t)/0.6)
    if alpha < 1:
        im = Image.blend(bg.convert('RGBA'), im, max(0,alpha))
    return im.convert('RGB')

def music(path):
    rate = 44100
    notes = [(0, 261.63), (2,329.63), (4,392), (7,293.66), (9,349.23), (11,440), (14,261.63), (16,329.63), (18,392), (21,293.66), (23,329.63), (25,261.63)]
    with wave.open(str(path), 'wb') as f:
        f.setparams((1, 2, rate, 0, 'NONE', 'not compressed'))
        out = bytearray()
        for n in range(rate*DURATION):
            t=n/rate; v=0.0
            for at, hz in notes:
                age=t-at
                if 0 <= age < 3:
                    env = min(age*5,1)*math.exp(-age*1.3)
                    v += env*(math.sin(2*math.pi*hz*age)+0.25*math.sin(2*math.pi*hz*2*age))*0.13
            v *= min(1,t/1.4,(DURATION-t)/2)
            out.extend(struct.pack('<h',int(max(-1,min(1,v))*32767)))
        f.writeframes(out)

if __name__ == '__main__':
    audio = ROOT / 'score.wav'; music(audio)
    frame(2).save(ROOT / 'poster.jpg', quality=92)
    cmd=[FFMPEG, '-y', '-loglevel','error', '-f','rawvideo','-pix_fmt','rgb24','-s',f'{W}x{H}', '-r',str(FPS), '-i','-', '-i',str(audio), '-c:v','libx264','-preset','medium','-crf','19','-pix_fmt','yuv420p','-c:a','aac','-b:a','160k','-shortest','-movflags','+faststart',str(ROOT/'lotus-promo.mp4')]
    proc=subprocess.Popen(cmd, stdin=subprocess.PIPE)
    for n in range(DURATION*FPS):
        proc.stdin.write(frame(n/FPS).tobytes())
    proc.stdin.close()
    if proc.wait(): raise SystemExit('Video encoding failed')
