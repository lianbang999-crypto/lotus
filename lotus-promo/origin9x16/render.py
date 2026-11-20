"""Vertical Lotus films: scripture, design intent and actual app footage.

All interfaces are source recordings at their original speed. The pixel Lotus
is an editorial guide outside the app. Text comes only from the film JSON.
"""
from __future__ import annotations

import argparse
import io
import json
import math
import os
from pathlib import Path
import re
import subprocess
import sys
import wave

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT.parent / 'pixel16x9'))
from mascot import draw_mascot  # original film-only code asset, not upstream art

FF = os.environ.get('FFMPEG', '/private/tmp/lotus-promo-tools/imageio_ffmpeg/binaries/ffmpeg-macos-aarch64-v9.0')
FONT = ROOT.parent / 'experience60/fonts/NotoSansCJK-Regular.ttc'
W, H, FPS = 1080, 1920, 30
VIEW = (100, 340, 880, 1170)
INK, MUTED, CELADON = '#465248', '#718071', '#93b3a4'


def run(args, **kwargs):
    return subprocess.run([str(v) for v in args], check=True, **kwargs)


def font(size):
    return ImageFont.truetype(str(FONT), size, index=2)


def wrap(text, face, max_width):
    """Wrap by measured glyph width while respecting authored newlines."""
    d = ImageDraw.Draw(Image.new('RGB', (1, 1)))
    lines = []
    closing = set('，。！？；：、）》」』”’％%')
    for paragraph in str(text).split('\n'):
        if not paragraph:
            lines.append('')
            continue
        line = ''
        for char in paragraph:
            if line and d.textlength(line+char, font=face) > max_width and char not in closing:
                lines.append(line)
                line = char
            else:
                line += char
        lines.append(line)
    return lines


def text_lines(d, text, x, y, size, width, fill=INK, leading=None, align='left'):
    face = font(size)
    lines = wrap(text, face, width)
    leading = leading or round(size*1.42)
    for line in lines:
        tx = x if align == 'left' else x+(width-d.textlength(line, font=face))/2
        d.text((tx, y), line, font=face, fill=fill)
        y += leading
    return y, lines


def wallpaper():
    yy, xx = np.mgrid[0:H, 0:W]
    u = np.clip((xx/W+yy/H)*.5, 0, 1)[..., None]
    a, b = np.array([226,235,228]), np.array([247,237,218])
    im = Image.fromarray((a*(1-u)+b*u).astype('uint8'), 'RGB').convert('RGBA')
    cloud = Image.new('RGBA', (W,H))
    d = ImageDraw.Draw(cloud)
    d.ellipse((-200,-140,950,700), fill=(255,255,248,100))
    d.ellipse((580,1350,1480,2220), fill=(157,188,176,65))
    return Image.alpha_composite(im, cloud.filter(ImageFilter.GaussianBlur(90)))


def panel(im, rect, radius=28, fill=(249,249,239,245)):
    shadow = Image.new('RGBA', im.size)
    sd = ImageDraw.Draw(shadow)
    x0,y0,x1,y1 = rect
    sd.rounded_rectangle((x0,y0+13,x1+5,y1+18), radius, fill=(76,70,51,33))
    im.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(17)))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle(rect, radius, fill=fill, outline=(255,255,255,245), width=2)


def make_board(data, shot):
    """Static plate; original quotes and editorial design prose stay distinct."""
    im = wallpaper()
    d = ImageDraw.Draw(im)
    headline = shot.get('headline') or data['title']
    _, lines = text_lines(d, headline, 100, 156, 64, 880, leading=82)
    if len(lines) > 2:
        raise ValueError(f'{shot["id"]}: headline needs more than two lines')
    kind = shot.get('kind', 'footage')
    panel(im, (90,330,990,1525))
    d = ImageDraw.Draw(im)
    if kind == 'footage':
        d.text((120,346), '莲宝 · 实录片段', font=font(27), fill=MUTED)
        # Footage goes inside the panel without a fake device bezel or buttons.
        d.rectangle((100,390,980,1510), fill='#f4f5ec')
    elif kind == 'quote':
        d.text((135,410), '印光法师 · 原文', font=font(34), fill='#698171')
        d.line((135,475,945,475), fill='#d1dccb', width=2)
        quote = shot['quote']
        qsize = int(shot.get('quote_size', 64))
        qlines = wrap(quote, font(qsize), 790)
        while len(qlines)*round(qsize*1.48) > 660 and qsize > 54:
            qsize -= 2
            qlines = wrap(quote, font(qsize), 790)
        if len(qlines)*round(qsize*1.48) > 660:
            raise ValueError(f'{shot["id"]}: quote too long for a readable vertical card')
        y = 550
        d.text((128,488), '“', font=font(92), fill='#afbeac')
        for line in qlines:
            d.text((145,y), line, font=font(qsize), fill='#4a5548')
            y += round(qsize*1.48)
        source_y = max(1180, y+65)
        for line in shot.get('source_lines', []):
            source_y, _ = text_lines(d, line, 145, source_y, 34, 790, fill=MUTED, leading=48)
        if source_y > 1480:
            raise ValueError(f'{shot["id"]}: source label reaches outside quotation card')
    elif kind == 'message':
        d.text((135,410), shot.get('label', '我们的设计'), font=font(34), fill='#698171')
        d.line((135,475,945,475), fill='#d1dccb', width=2)
        body = shot.get('body', '')
        end, lines = text_lines(d, body, 145, 575, int(shot.get('body_size',60)), 790, leading=90)
        if end > 1440:
            raise ValueError(f'{shot["id"]}: design text too long for vertical card')
    else:
        raise ValueError(f'Unknown shot kind: {kind}')
    return im.convert('RGB')


def caption_layer(data, shot):
    im = Image.new('RGBA', (W,H))
    d = ImageDraw.Draw(im)
    label = shot.get('chapter','莲宝')
    cw = int(d.textlength(label, font=font(32)))+68
    d.rounded_rectangle((100,64,100+cw,126), radius=25, fill=(247,250,243,225), outline=(255,255,255,245), width=2)
    d.rectangle((119,88,130,99), fill=CELADON)
    d.text((145,71), label, font=font(32), fill='#4e6155')
    cap = shot.get('caption', '')
    d.rounded_rectangle((60,1720,1020,1860), radius=33, fill=(251,251,242,235), outline=(255,255,255,250), width=2)
    lines = wrap(cap, font(52), 880)
    if len(lines) > 2:
        raise ValueError(f'{shot["id"]}: caption needs more than two lines')
    y = 1755 if len(lines)==1 else 1729
    for line in lines:
        tw = d.textlength(line, font=font(52))
        d.text(((W-tw)/2,y), line, font=font(52), fill=INK)
        y += 68
    if shot.get('focuses'):
        d.text((120,1274), '这一句，近一点看', font=font(28), fill='#5d6d60')
    return im


def guide_layer(data, shot, t):
    im = caption_layer(data, shot)
    local = t-shot['start']
    gd = shot.get('guide') or {'pose':'idle','side':'left','look':0}
    left = gd.get('side','left')=='left'
    facing = 1 if left else -1
    pose = gd.get('pose','idle')
    x = 50 if left else 830
    if pose=='walk':
        x += round((min(local,1.2)/1.2*24-24)/4)*4*facing
        pose = 'walk' if local<1.2 else ('wave' if local<2.2 else 'idle')
    elif pose=='point':
        pose = 'point' if local%5<1.6 else 'idle'
    sprite = draw_mascot(t,pose,scale=4,facing=facing,look=gd.get('look',0)*facing)
    fade=min(1,max(0,local/.16))
    if fade<1:
        sprite.putalpha(sprite.getchannel('A').point(lambda v:int(v*fade)))
    im.alpha_composite(sprite,(x,1520))
    return im


def source_frame(clip, seconds):
    data = subprocess.run([FF,'-hide_banner','-loglevel','error','-ss',str(seconds),'-i',str(clip),
                           '-frames:v','1','-f','image2pipe','-vcodec','png','-'], capture_output=True,check=True).stdout
    return Image.open(io.BytesIO(data)).convert('RGB')


def fit_paste(im, frame, rect):
    x,y,w,h=rect
    scale=min(w/frame.width,h/frame.height)
    frame=frame.resize((round(frame.width*scale),round(frame.height*scale)), Image.Resampling.LANCZOS)
    im.paste(frame,(round(x+(w-frame.width)/2),round(y+(h-frame.height)/2)))


def preview_frame(data, shot, t, destination=None):
    """Deterministic still for root's design review, using the actual source time."""
    im=make_board(data,shot).convert('RGBA')
    local=t-shot['start']
    if shot.get('kind','footage')=='footage':
        f=source_frame((ROOT/shot['clip']).resolve(),shot.get('in',0)+local)
        orig=f.copy()
        x,y,w,h=shot.get('crop',[0,0,f.width,f.height])
        f=f.crop((x,y,x+w,y+h))
        focuses=shot.get('focuses',[])
        fit_paste(im,f,(100,390,880,860 if focuses else 1120))
        for focus in focuses:
            if focus['from']<=local<=focus['to']:
                x,y,w,h=focus['rect']
                detail=orig.crop((x,y,x+w,y+h))
                ImageDraw.Draw(im).rectangle((110,1320,970,1505),fill='#fbf9ef')
                fit_paste(im,detail,(115,1325,850,175))
    im.alpha_composite(guide_layer(data,shot,t))
    if destination:
        im.convert('RGB').save(destination)
    return im.convert('RGB')


def overlay_movie(data, out):
    print(f'{data["title"]}: vertical guide animation',flush=True)
    log=(out/'overlay-encode.log').open('w')
    proc=subprocess.Popen([FF,'-y','-hide_banner','-loglevel','error','-f','rawvideo','-pix_fmt','rgba',
                           '-s',f'{W}x{H}','-r',str(FPS),'-i','pipe:0','-an','-c:v','qtrle',str(out/'guide-overlay.mov')],stdin=subprocess.PIPE,stderr=log)
    try:
        for n in range(round(data['duration']*FPS)):
            t=n/FPS
            s=next((s for s in data['shots'] if s['start']<=t<s['end']),data['shots'][-1])
            proc.stdin.write(guide_layer(data,s,t).tobytes())
        proc.stdin.close()
        if proc.wait()!=0:
            raise RuntimeError((out/'overlay-encode.log').read_text())
    finally:
        if proc.poll() is None: proc.kill()
        log.close()


def render_shot(data, s, i, out):
    out.mkdir(parents=True,exist_ok=True)
    duration=s['end']-s['start']
    board=out/f'board-{i:02}.png'
    make_board(data,s).save(board)
    target=out/f'part-{i:02}.mp4'
    kind=s.get('kind','footage')
    source=s if kind=='footage' else s.get('background_clip')
    print(f'{data["title"]}: {i:02} {kind} {s["id"]} {duration}s',flush=True)
    args=[FF,'-y','-hide_banner','-loglevel','error','-loop','1','-framerate',FPS,'-i',board]
    if source:
        path=(ROOT/source['clip']).resolve()
        if not path.is_file(): raise ValueError(f'Missing actual footage: {path}')
        args+=['-ss',source.get('in',0),'-i',path]
        x,y,w,h=source.get('crop',[0,0,1080,2400])
        if kind=='footage':
            focuses=s.get('focuses',[])
            mh=860 if focuses else 1120
            g=f'[1:v]setpts=PTS-STARTPTS,fps=30,trim=duration={duration},tpad=stop_mode=clone:stop_duration={duration}'
            if focuses:
                g+=f',split={1+len(focuses)}[main]'+''.join(f'[d{j}]' for j in range(len(focuses)))+';[main]'
            else: g+=','
            g+=f'crop={w}:{h}:{x}:{y},scale=880:{mh}:force_original_aspect_ratio=decrease[video];'
            g+=f'[0:v][video]overlay=x=100+(880-w)/2:y=390+({mh}-h)/2[pic];'
            for j,f in enumerate(focuses):
                fx,fy,fw,fh=f['rect']
                g+=f'[d{j}]crop={fw}:{fh}:{fx}:{fy},scale=850:175:force_original_aspect_ratio=decrease,pad=860:185:(ow-iw)/2:(oh-ih)/2:color=0xfbf9ef[zoom{j}];'
                g+=f"[{'pic' if j==0 else 'detail'+str(j)}][zoom{j}]overlay=110:1320:enable='between(t,{f['from']},{f['to']})'[detail{j+1}];"
            end=f'detail{len(focuses)}' if focuses else 'pic'
            g+=f'[{end}]format=yuv420p[v]'
        else:
            # Optional moving source lives behind the editorial card, not beneath its words.
            # Its colours appear only around the outside; the authored text remains opaque.
            g=f'[1:v]setpts=PTS-STARTPTS,fps=30,tpad=stop_mode=clone:stop_duration={duration},crop={w}:{h}:{x}:{y},scale={W}:{H}:force_original_aspect_ratio=increase,crop={W}:{H},boxblur=35:2,eq=saturation=0.4:brightness=0.1[scene];'
            g+="[scene][0:v]blend=all_expr='if(between(X,90,990)*between(Y,140,1525),B,0.13*A+0.87*B)',format=yuv420p[v]"
        args+=['-filter_complex',g,'-map','[v]']
    else:
        args+=['-map','0:v','-vf','format=yuv420p']
    args+=['-an','-t',duration,'-r',FPS,'-c:v','libx264','-preset','fast','-crf','18',target]
    run(args)


def score(data,out):
    sr,duration=48000,data['duration']
    a=np.zeros((round(sr*duration),2),dtype=np.float64)
    beat=60/88
    pitches=[62,69,74,72,65,69,67,62,65,72,69,74]
    def add(t,sound,pan=0):
        at=round(t*sr)
        if at>=len(a): return
        n=min(len(sound),len(a)-at)
        a[at:at+n,0]+=sound[:n]*math.sqrt((1-pan)/2)
        a[at:at+n,1]+=sound[:n]*math.sqrt((1+pan)/2)
    for j,at in enumerate(np.arange(.24,max(.25,duration-2.6),beat*2)):
        age=np.arange(round(sr*2.1))/sr
        hz=440*2**((pitches[j%len(pitches)]-69)/12)
        env=(1-np.exp(-age*70))*np.exp(-age*2.8)
        tone=(np.sin(2*np.pi*hz*age)+.14*np.sin(2*np.pi*hz*4.01*age))*env*.085
        add(at,tone,.25 if j%2 else -.25)
    for j,s in enumerate(data['shots']):
        if s.get('kind')=='quote': continue
        age=np.arange(round(sr*.10))/sr
        hz=440*2**(([74,77,79,81][j%4]-69)/12)
        phase=2*np.pi*hz*age
        chip=sum(np.sin(phase*k)/k for k in [1,3,5,7])/1.7
        chip*=(1-np.exp(-age*200))*np.exp(-age*31)*.019
        add(s['start']+.25,chip,-.3)
    tt=np.arange(len(a))/sr
    env=np.minimum(1,tt/.45)*np.minimum(1,(duration-tt)/1.8)
    for s in data['shots']:
        if s.get('kind')=='quote':
            env[(tt>=s['start'])&(tt<s['start']+.25)]=0
    a*=env[:,None]
    with wave.open(str(out/'score.wav'),'wb') as f:
        f.setnchannels(2);f.setsampwidth(2);f.setframerate(sr)
        f.writeframes((np.clip(a,-1,1)*32767).astype('<i2').tobytes())


def tc(t):
    m=round(t*1000)
    return f'{m//3600000:02}:{m//60000%60:02}:{m//1000%60:02},{m%1000:03}'


def output_path(kind,data):
    name=data.get('output',f'lotus-{kind}-origin-60-zh-CN')
    if name.endswith('.mp4'): name=name[:-4]
    return ROOT/f'{name}.mp4'


def verify(kind,data,movie):
    log=ROOT/f'{kind}-verification.log'
    with log.open('w') as f:
        run([FF,'-hide_banner','-i',movie,'-vf','blackdetect=d=0.1:pix_th=0.1','-af','ebur128=peak=true','-f','null','-'],stdout=f,stderr=f)
    report=log.read_text()
    expected=round(data['duration']*FPS)
    frames=re.findall(r'frame=\s*(\d+)',report)
    if not frames or int(frames[-1])!=expected:
        raise ValueError(f'Expected {expected} decoded frames; inspect {log}')
    if f'{W}x{H}' not in report or '30 fps' not in report:
        raise ValueError(f'Unexpected video geometry or frame rate; inspect {log}')
    run([FF,'-y','-hide_banner','-loglevel','error','-i',movie,'-vf','fps=1/2:start_time=0,scale=216:-1,tile=6x5','-frames:v','1','-update','1',ROOT/f'{kind}-contact-sheet.jpg'])
    poster_at=float(data.get('poster_at', min(8,data['duration']-1)))
    run([FF,'-y','-hide_banner','-loglevel','error','-ss',poster_at,'-i',movie,'-frames:v','1','-update','1',ROOT/f'{kind}-poster.jpg'])
    loud=re.findall(r'Integrated loudness:\s+I:\s+(-?[\d.]+) LUFS',report)
    peak=re.findall(r'True peak:\s+Peak:\s+(-?[\d.]+) dBFS',report)
    (ROOT/f'{kind}-QA.md').write_text(
        f'# {data["title"]} 竖版核对\n\n'
        f'- {data["duration"]}秒，1080×1920，9:16，30fps，H.264 + AAC。\n'
        f'- 完整解码 {expected} 帧；黑画面区间 {report.count("black_start:")}；响度 {loud[-1] if loud else "见日志"} LUFS；真峰值 {peak[-1] if peak else "见日志"} dBFS。\n'
        '- 原文卡标为“印光法师 · 原文”，设计说明另标“我们的设计”。\n'
        '- App镜头为实际录屏、正常速度；同帧特写不重绘UI。\n'
        '- 像素莲宝为影片导览动画，站在底部字幕签上，不是App功能。\n'
        '- 原创轻柔程序音色，无旁白、唱诵或商业录音。未完成人工有声通看。\n'
        '- 每2秒联系表、原片区间、裁切和字幕均保留供复核。\n',encoding='utf-8')


def main(kind,part=None,assemble=False,check=False,preview_at=None):
    data=json.loads((ROOT/f'{kind}.json').read_text())
    out=ROOT/'out'/kind
    out.mkdir(parents=True,exist_ok=True)
    shots=data['shots']
    assert shots[0]['start']==0 and shots[-1]['end']==data['duration']
    assert all(a['end']==b['start'] for a,b in zip(shots,shots[1:]))
    if tuple(data.get('size',[W,H]))!=(W,H):
        raise ValueError('This is the 1080×1920 portrait renderer')
    movie=output_path(kind,data)
    if preview_at is not None:
        shot=next((s for s in shots if s['start']<=preview_at<s['end']),shots[-1])
        preview_frame(data,shot,preview_at,ROOT/f'{kind}-preview-{preview_at:g}.jpg')
        return
    if check: return verify(kind,data,movie)
    (movie.with_suffix('.srt')).write_text('\n'.join(
        f'{i+1}\n{tc(s["start"])} --> {tc(s["end"])}\n{s.get("caption") or s.get("quote") or s.get("body") or s.get("headline","")}\n' for i,s in enumerate(shots)),encoding='utf-8')
    if not assemble:
        for i,s in enumerate(shots):
            if part is None or part==i: render_shot(data,s,i,out)
    if part is not None: return
    overlay_movie(data,out)
    score(data,out)
    (out/'concat.txt').write_text(''.join(f"file 'part-{i:02}.mp4'\n" for i in range(len(shots))))
    run([FF,'-y','-hide_banner','-loglevel','error','-f','concat','-safe','0','-i',out/'concat.txt','-c','copy',out/'picture.mp4'])
    measured=subprocess.run([FF,'-hide_banner','-i',str(out/'score.wav'),'-af','loudnorm=I=-14:TP=-1.5:LRA=7:print_format=json','-f','null','-'],capture_output=True,text=True,check=True)
    v=json.loads(re.search(r'\{\s*"input_i".*?\}',measured.stderr,re.S).group())
    norm=('loudnorm=I=-14:TP=-1.5:LRA=7:linear=true:'f'measured_I={v["input_i"]}:measured_TP={v["input_tp"]}:measured_LRA={v["input_lra"]}:'f'measured_thresh={v["input_thresh"]}:offset={v["target_offset"]}')
    run([FF,'-y','-hide_banner','-loglevel','error','-i',out/'picture.mp4','-i',out/'guide-overlay.mov','-i',out/'score.wav',
         '-filter_complex','[0:v][1:v]overlay=0:0:shortest=1,format=yuv420p[v]','-map','[v]','-map','2:a',
         '-c:v','libx264','-preset','fast','-crf','18','-af',norm,'-c:a','aac','-b:a','192k','-ar','48000',
         '-t',data['duration'],'-r',FPS,'-movflags','+faststart',movie])
    verify(kind,data,movie)


if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('kind',choices=['pond','ledger'])
    p.add_argument('--part',type=int)
    p.add_argument('--assemble',action='store_true')
    p.add_argument('--verify',action='store_true')
    p.add_argument('--preview',type=float)
    a=p.parse_args()
    main(a.kind,a.part,a.assemble,a.verify,a.preview)
