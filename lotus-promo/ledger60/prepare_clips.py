"""Normal editorial cuts from actual recordings; preserve all source footage."""
from pathlib import Path
import subprocess

ROOT=Path(__file__).resolve().parent

def prepare(ffmpeg, which='words'):
    configs={'words':('words.mp4','words-result.mp4',6.5,7.5,14)}
    source,result,a,b,duration=configs[which]
    first=ROOT/'raw'/source
    second=ROOT/'raw'/result
    target=ROOT/'raw'/f'{which}-edited.mp4'
    if target.is_file() and target.stat().st_mtime >= max(first.stat().st_mtime,second.stat().st_mtime): return
    filters=(f'[0:v]trim=duration={a},setpts=PTS-STARTPTS,fps=30[a];'
             f'[1:v]trim=duration={b},setpts=PTS-STARTPTS,fps=30,tpad=stop_mode=clone:stop_duration={duration}[b];'
             f'[a][b]concat=n=2:v=1:a=0,trim=duration={duration},format=yuv420p[v]')
    subprocess.run([ffmpeg,'-y','-hide_banner','-loglevel','warning','-i',str(first),'-i',str(second),'-filter_complex',filters,'-map','[v]','-an','-t',str(duration),'-r','30','-c:v','libx264','-preset','fast','-crf','18',str(target)],check=True)
