"""Reproducible editorial cuts of actual recordings. Original files stay intact."""
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parent

def prepare(ffmpeg, name):
    configs = {
        'journal': [('journal.mp4',0,3.5), ('journal-result.mp4',0,6.5)],
        'listen': [('listen-select.mp4',0,3), ('listen-player.mp4',0,10)],
    }
    sections = configs[name]
    target=ROOT/'raw'/f'{name}-edited.mp4'
    if target.is_file() and target.stat().st_mtime >= max((ROOT/'raw'/s[0]).stat().st_mtime for s in sections): return
    args=[ffmpeg,'-y','-hide_banner','-loglevel','warning']
    for file,_,_ in sections: args += ['-i',str(ROOT/'raw'/file)]
    filters=[]
    for i,(_,start,duration) in enumerate(sections):
        filters.append(f'[{i}:v]trim=start={start}:duration={duration},setpts=PTS-STARTPTS,fps=30,tpad=stop_mode=clone:stop_duration={duration},trim=duration={duration}[s{i}]')
    filters.append(''.join(f'[s{i}]' for i in range(len(sections)))+f'concat=n={len(sections)}:v=1:a=0,format=yuv420p[v]')
    args+=['-filter_complex',';'.join(filters),'-map','[v]','-an','-c:v','libx264','-preset','fast','-crf','18',str(target)]
    subprocess.run(args,check=True)
