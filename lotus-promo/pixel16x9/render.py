"""A film-only pixel guide beside verified Lotus screen recordings.

No app UI is reconstructed or invented. Caption, chapter, pose and audio timing
come from each film's JSON. A fixed margin keeps the character off the app.
"""
from pathlib import Path
import argparse
import json
import math
import os
import re
import subprocess
import wave

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont
from mascot import draw_mascot

ROOT = Path(__file__).resolve().parent
FF = os.environ.get('FFMPEG', '/private/tmp/lotus-promo-tools/imageio_ffmpeg/binaries/ffmpeg-macos-aarch64-v9.0')
FONT = ROOT.parent/'experience60/fonts/NotoSansCJK-Regular.ttc'
W, H, FPS = 1920, 1080, 30
VIEW = (240, 145, 1440, 730)


def run(args, **kwargs):
    return subprocess.run([str(v) for v in args], check=True, **kwargs)


def font(size):
    return ImageFont.truetype(str(FONT), size, index=2)


def background(title):
    yy, xx = np.mgrid[0:H, 0:W]
    u = np.clip((xx/W+yy/H)*.5, 0, 1)[...,None]
    a, b = np.array([226,235,228]), np.array([247,237,218])
    pixels = (a*(1-u)+b*u).astype('uint8')
    im = Image.fromarray(pixels, 'RGB').convert('RGBA')
    cloud = Image.new('RGBA', (W,H))
    cd = ImageDraw.Draw(cloud)
    cd.ellipse((-150,-300,950,450), fill=(255,255,248,100))
    cd.ellipse((1200,650,2200,1400), fill=(157,188,176,65))
    im = Image.alpha_composite(im, cloud.filter(ImageFilter.GaussianBlur(90)))
    shadow = Image.new('RGBA', (W,H))
    sd = ImageDraw.Draw(shadow)
    sd.rounded_rectangle((219,99,1713,923), radius=30, fill=(76,70,51,44))
    im = Image.alpha_composite(im, shadow.filter(ImageFilter.GaussianBlur(21)))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((220,90,1700,905), radius=27, fill='#f5f5ec', outline='#ffffff', width=2)
    d.line((240,135,1680,135), fill='#d7dfd6', width=1)
    d.text((253,99), f'莲宝 · {title}', font=font(23), fill='#6d786b')
    d.text((1490,102), '实际操作实录', font=font(18), fill='#7b857b')
    return im.convert('RGB')


def find_shot(data, t):
    return next((s for s in data['shots'] if s['start'] <= t < s['end']), data['shots'][-1])


def caption_layer(data, shot):
    im = Image.new('RGBA', (W,H))
    d = ImageDraw.Draw(im)
    # The caption's real top edge is also the guide's floor; the app stays clear.
    d.rounded_rectangle((94,944,1826,1040), radius=33, fill=(251,251,242,231), outline=(255,255,255,250), width=2)
    tw = d.textlength(shot['caption'], font=font(60))
    d.text(((W-tw)/2,957), shot['caption'], font=font(60), fill='#465248')
    label = shot['chapter']
    cw = int(d.textlength(label, font=font(30)))+68
    d.rounded_rectangle((240,24,240+cw,77), radius=22, fill=(247,250,243,225), outline=(255,255,255,245), width=2)
    d.rectangle((259,43,270,54), fill='#93b3a4')
    d.text((285,29), label, font=font(30), fill='#4e6155')
    if shot.get('focuses'):
        d.text((832,349), '这一句，近一点看', font=font(26), fill='#5d6d60')
    return im


def overlay_movie(data, out):
    print(f'{data["title"]}: animating original guide', flush=True)
    layers = {s['id']:caption_layer(data,s) for s in data['shots']}
    log = (out/'overlay-encode.log').open('w')
    proc = subprocess.Popen([FF,'-y','-hide_banner','-loglevel','error',
        '-f','rawvideo','-pix_fmt','rgba','-s',f'{W}x{H}','-r',str(FPS),'-i','pipe:0',
        '-an','-c:v','qtrle',str(out/'guide-overlay.mov')],stdin=subprocess.PIPE,stderr=log)
    try:
        for n in range(data['duration']*FPS):
            t = n/FPS
            s = find_shot(data,t)
            local = t-s['start']
            im = layers[s['id']].copy()
            gd = s['guide']
            left = gd.get('side','left') == 'left'
            facing = 1 if left else -1
            pose = gd.get('pose','idle')
            x = 40 if left else 1710
            if pose == 'walk':
                # Short approach on the caption edge, then a quiet greeting.
                walk_time = min(local,1.2)
                x += round((walk_time/1.2*28-28)/4)*4*facing
                pose = 'walk' if local < 1.2 else ('wave' if local < 2.2 else 'idle')
            elif pose == 'point':
                # Point briefly, then let the actual interaction lead.
                pose = 'point' if local % 5 < 1.6 else 'idle'
            if s['id'] == 'words':
                pose = 'hold' if local > 1.4 else 'idle'
            sprite = draw_mascot(t,pose,scale=4,facing=facing,look=gd.get('look',0)*facing)
            fade = min(1,local/.18)
            if local < .18:
                sprite.putalpha(sprite.getchannel('A').point(lambda v:int(v*fade)))
            im.alpha_composite(sprite,(x,744))
            # A small pixel sweep marks chapter changes. It never impersonates a UI state.
            prev = data['shots'][max(0,data['shots'].index(s)-1)]
            if s['start'] > 0 and prev['chapter'] != s['chapter'] and local < .36:
                dd = ImageDraw.Draw(im)
                edge = 240+int(local/.36*1440/32)*32
                for row in range(23):
                    for offset in [-1,0,1]:
                        px = edge+offset*32+((row%3)-1)*32
                        if 240 <= px < 1680:
                            dd.rectangle((px,145+row*32,px+31,min(874,176+row*32)),fill=(231,240,230,190-abs(offset)*45))
            proc.stdin.write(im.tobytes())
        proc.stdin.close()
        if proc.wait() != 0:
            raise RuntimeError((out/'overlay-encode.log').read_text())
    finally:
        if proc.poll() is None:
            proc.kill()
        log.close()


def render_shot(data,s,i,out):
    duration = s['end']-s['start']
    path = (ROOT/s['clip']).resolve()
    if not path.is_file():
        raise ValueError(f'Missing original footage: {path}')
    vx,vy,vw,vh = VIEW
    x,y,w,h = s['crop']
    focuses = s.get('focuses',[])
    raw = f'[1:v]setpts=PTS-STARTPTS,fps=30,trim=duration={duration},tpad=stop_mode=clone:stop_duration={duration}'
    raw += f',split={2+len(focuses)}[b][m]' + ''.join(f'[d{j}]' for j in range(len(focuses)))+';'
    g = raw+f'[b]crop={w}:{h}:{x}:{y},scale={vw}:{vh}:force_original_aspect_ratio=increase,crop={vw}:{vh},boxblur=22:2,eq=saturation=0.65:brightness=0.06[blur];'
    g += f'[0:v][blur]overlay={vx}:{vy}[wall];'
    mw = 520 if focuses else vw
    g += f'[m]crop={w}:{h}:{x}:{y},scale={mw}:{vh}:force_original_aspect_ratio=decrease[main];'
    px = '265' if focuses else f'{vx}+({vw}-w)/2'
    g += f'[wall][main]overlay=x={px}:y={vy}+({vh}-h)/2[pic];'
    for j,f in enumerate(focuses):
        fx,fy,fw,fh = f['rect']
        g += f'[d{j}]crop={fw}:{fh}:{fx}:{fy},scale=850:176:force_original_aspect_ratio=decrease,pad=850:176:(ow-iw)/2:(oh-ih)/2:color=0xfbf9ef[zoom{j}];'
        g += f"[{'pic' if j==0 else 'focus'+str(j)}][zoom{j}]overlay=820:390:enable='between(t,{f['from']},{f['to']})'[focus{j+1}];"
    end = f'focus{len(focuses)}' if focuses else 'pic'
    g += f'[{end}]format=yuv420p[v]'
    print(f'{data["title"]}: {i:02} {s["id"]} {duration}s',flush=True)
    run([FF,'-y','-hide_banner','-loglevel','error','-loop','1','-framerate','30','-i',out/'wallpaper.png',
         '-ss',s.get('in',0),'-i',path,'-filter_complex',g,'-map','[v]','-an','-t',duration,
         '-c:v','libx264','-preset','fast','-crf','18','-r','30',out/f'part-{i:02}.mp4'])


def score(data,out):
    sr = 48000
    a = np.zeros((sr*60,2),dtype=np.float64)
    beat = 60/104
    pitches = [62,69,74,77,72,69,65,74,72,67,69,62]
    def add(t,sound,pan=0):
        at = int(t*sr)
        if at >= len(a): return
        n = min(len(sound),len(a)-at)
        a[at:at+n,0] += sound[:n]*math.sqrt((1-pan)/2)
        a[at:at+n,1] += sound[:n]*math.sqrt((1+pan)/2)
    for i,at in enumerate(np.arange(.20,57,beat*2)):
        age = np.arange(int(sr*2.1))/sr
        hz = 440*2**((pitches[i%len(pitches)]-69)/12)
        env = (1-np.exp(-80*age))*np.exp(-2.7*age)
        mallet = (np.sin(2*np.pi*hz*age)+.16*np.sin(2*np.pi*hz*4.01*age))*env*.09
        add(at,mallet,.3 if i%2 else -.3)
    for j,s in enumerate(data['shots']):
        # Chiptune voice belongs to the guide, not a fake app confirmation.
        for offset in ([.25,.65,1.05] if s['guide']['pose']=='walk' else [.28]):
            age=np.arange(int(sr*.115))/sr
            hz=440*2**(([74,77,81,79][j%4]-69)/12)
            phase=2*np.pi*hz*age
            chip=sum(np.sin(phase*k)/k for k in [1,3,5,7])/1.7
            chip *= (1-np.exp(-age*200))*np.exp(-age*28)
            add(s['start']+offset,chip*.025,-.35 if s['guide']['side']=='left' else .35)
    # Two clear breaths; the melodic world and pixel voice both stop.
    tt=np.arange(len(a))/sr
    env=np.minimum(1,tt/.45)*np.minimum(1,(60-tt)/2)
    for moment in [25.7,55.7]:
        env[(tt>=moment)&(tt<moment+.3)]=0
    a*=env[:,None]
    with wave.open(str(out/'score.wav'),'wb') as f:
        f.setnchannels(2);f.setsampwidth(2);f.setframerate(sr)
        f.writeframes((np.clip(a,-1,1)*32767).astype('<i2').tobytes())


def tc(t):
    m=round(t*1000)
    return f'{m//3600000:02}:{m//60000%60:02}:{m//1000%60:02},{m%1000:03}'


def verify(kind,data,movie):
    log=ROOT/f'{kind}-verification.log'
    with log.open('w') as f:
        run([FF,'-hide_banner','-i',movie,'-vf','blackdetect=d=0.1:pix_th=0.1','-af','ebur128=peak=true','-f','null','-'],stdout=f,stderr=f)
    run([FF,'-y','-hide_banner','-loglevel','error','-i',movie,'-vf','fps=1/2:start_time=0,scale=384:-1,tile=5x6','-frames:v','1','-update','1',ROOT/f'{kind}-contact-sheet.jpg'])
    run([FF,'-y','-hide_banner','-loglevel','error','-ss','8','-i',movie,'-frames:v','1','-update','1',ROOT/f'{kind}-poster.jpg'])
    text=log.read_text()
    loud=re.findall(r'Integrated loudness:\s+I:\s+(-?[\d.]+) LUFS',text)
    peak=re.findall(r'True peak:\s+Peak:\s+(-?[\d.]+) dBFS',text)
    (ROOT/f'{kind}-QA.md').write_text(
        f'# {data["title"]} 像素导览版\n\n'
        '- 60秒，1920×1080，16:9，30fps，H.264 + AAC。\n'
        f'- 完整解码；黑画面区间 {text.count("black_start:")}；响度 {loud[-1]} LUFS；真峰值 {peak[-1]} dBFS。\n'
        '- 全部界面来自实际操作录屏，正常速度，不重绘按钮或结果。\n'
        '- 莲宝像素小人是影片导览动画，站在字幕签上，未植入App，不触发操作。\n'
        '- 文字特写来自与主窗相同帧；输入内容是带“示例”的虚构演示。\n'
        '- 无假光标、无新增UI提示；轻芯片音色只对应影片导览层。\n'
        '- 原创合成音乐，无旁白；未完成人工有声通看。\n'
        '- 每2秒联系表和关键动作条另存；原片时间与裁切在JSON中。\n',encoding='utf-8')


def main(kind,part=None,assemble=False,check=False):
    data=json.loads((ROOT/f'{kind}.json').read_text())
    out=ROOT/'out'/kind
    out.mkdir(parents=True,exist_ok=True)
    movie=ROOT/f'lotus-{kind}-pixel-60-zh-CN.mp4'
    assert data['shots'][0]['start']==0 and data['shots'][-1]['end']==60
    assert all(a['end']==b['start'] for a,b in zip(data['shots'],data['shots'][1:]))
    if check: return verify(kind,data,movie)
    background(data['title']).save(out/'wallpaper.png')
    (ROOT/f'lotus-{kind}-pixel-60-zh-CN.srt').write_text('\n'.join(
        f'{i+1}\n{tc(s["start"])} --> {tc(s["end"])}\n{s["caption"]}\n' for i,s in enumerate(data['shots'])),encoding='utf-8')
    if not assemble:
        for i,s in enumerate(data['shots']):
            if part is None or part==i: render_shot(data,s,i,out)
    if part is not None: return
    overlay_movie(data,out)
    score(data,out)
    (out/'concat.txt').write_text(''.join(f"file 'part-{i:02}.mp4'\n" for i in range(len(data['shots']))))
    run([FF,'-y','-hide_banner','-loglevel','error','-f','concat','-safe','0','-i',out/'concat.txt','-c','copy',out/'picture.mp4'])
    measured=subprocess.run([FF,'-hide_banner','-i',str(out/'score.wav'),'-af','loudnorm=I=-14:TP=-1.5:LRA=7:print_format=json','-f','null','-'],capture_output=True,text=True,check=True)
    v=json.loads(re.search(r'\{\s*"input_i".*?\}',measured.stderr,re.S).group())
    norm=('loudnorm=I=-14:TP=-1.5:LRA=7:linear=true:'f'measured_I={v["input_i"]}:measured_TP={v["input_tp"]}:measured_LRA={v["input_lra"]}:'f'measured_thresh={v["input_thresh"]}:offset={v["target_offset"]}')
    run([FF,'-y','-hide_banner','-loglevel','error','-i',out/'picture.mp4','-i',out/'guide-overlay.mov','-i',out/'score.wav',
         '-filter_complex','[0:v][1:v]overlay=0:0:shortest=1,format=yuv420p[v]','-map','[v]','-map','2:a',
         '-c:v','libx264','-preset','fast','-crf','18','-af',norm,'-c:a','aac','-b:a','192k','-ar','48000',
         '-t','60','-r','30','-movflags','+faststart',movie])
    verify(kind,data,movie)


if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('kind',choices=['pond','ledger'])
    p.add_argument('--part',type=int)
    p.add_argument('--assemble',action='store_true')
    p.add_argument('--verify',action='store_true')
    a=p.parse_args()
    main(a.kind,a.part,a.assemble,a.verify)
