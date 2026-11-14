#!/usr/bin/env python3
"""
Cut a seamless loop of a sung 佛號 for the 放生池 (`res/raw/chant_*.m4a`).

The source is decoded first with macOS's own afconvert (no ffmpeg needed):

    afconvert -f WAVE -d LEI16@44100 source.mp3 source.wav

This takes whole melodic cycles from `--start` on (the length found near `--cycles` x `--period` where the
waveform after the loop's end best matches its start), lays the audio just after the end over the loop's first
`--fade` seconds with an equal-power crossfade so that the end runs on into the start with no seam, and sets the
loudness to `--rms` dBFS (never past -1 dBFS peak). Then encode it:

    afconvert -f m4af -d aac -b 96000 loop.wav app/src/main/res/raw/chant_amituofo.m4a

Made for the app (11-13):
  chant_amituofo  東林佛號欣賞版 女聲 (foyue.org/audio/fohao): --start 14 --period 23.9 --cycles 5
  chant_guanyin   南無觀世音菩薩 NWGYPS0407 (download.buda.idv.tw/music): --start 40 --period 32.45 --cycles 4
"""
import argparse
import array
import math
import wave


def read(path):
    w = wave.open(path)
    assert w.getsampwidth() == 2, "16-bit WAV please"
    ch, sr = w.getnchannels(), w.getframerate()
    a = array.array("h")
    a.frombytes(w.readframes(w.getnframes()))
    return ch, sr, [a[c::ch] for c in range(ch)]


def mono(chans, step=1):
    n = len(chans[0])
    return [sum(c[i] for c in chans) / len(chans) for i in range(0, n, step)]


def score(x, a, b, win):
    """Normalised correlation of x[a:a+win] with x[b:b+win]."""
    s = sa = sb = 0.0
    for i in range(win):
        u = x[a + i]
        v = x[b + i]
        s += u * v
        sa += u * u
        sb += v * v
    return s / math.sqrt(sa * sb + 1e-9)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("src")
    p.add_argument("out")
    p.add_argument("--start", type=float, required=True, help="seconds into the source where the loop begins")
    p.add_argument("--period", type=float, required=True, help="one melodic cycle, seconds (from autocorrelation)")
    p.add_argument("--cycles", type=int, required=True)
    p.add_argument("--fade", type=float, default=1.5)
    p.add_argument("--rms", type=float, default=-22.0)
    o = p.parse_args()

    ch, sr, chans = read(o.src)
    start = int(o.start * sr)
    guess = int(o.cycles * o.period * sr)

    # Coarse: on a thinned mono mix, the end whose next two seconds look most like the start's.
    step = 16
    x = mono(chans, step)
    win = int(2.0 * sr / step)
    a = start // step
    reach = int(0.5 * sr / step)
    best = max(range(guess // step - reach, guess // step + reach), key=lambda l: score(x, a, a + l, win))
    # Fine: at full rate around it.
    x = mono(chans)
    win = int(0.5 * sr)
    length = max(range(best * step - 2 * step, best * step + 2 * step), key=lambda l: score(x, start, start + l, win))
    print("loop %.4f s (guess %.4f), match %.3f" % (length / sr, guess / sr, score(x, start, start + length, win)))

    fade = int(o.fade * sr)
    out = []
    for c in chans:
        loop = [float(v) for v in c[start:start + length]]
        tail = c[start + length:start + length + fade]
        for i in range(fade):
            t = i / fade
            loop[i] = loop[i] * math.sin(t * math.pi / 2) + tail[i] * math.cos(t * math.pi / 2)
        out.append(loop)

    rms = math.sqrt(sum(v * v for c in out for v in c) / (len(out) * length)) / 32768.0
    peak = max(abs(v) for c in out for v in c) / 32768.0
    gain = min(10 ** (o.rms / 20) / rms, 10 ** (-1 / 20) / peak)
    print("rms %.1f dBFS peak %.1f dBFS, gain %.2f dB" % (20 * math.log10(rms), 20 * math.log10(peak), 20 * math.log10(gain)))

    pcm = array.array("h", [0] * (length * ch))
    for c in range(ch):
        for i, v in enumerate(out[c]):
            pcm[i * ch + c] = max(-32768, min(32767, int(round(v * gain))))
    w = wave.open(o.out, "wb")
    w.setnchannels(ch)
    w.setsampwidth(2)
    w.setframerate(sr)
    w.writeframes(pcm.tobytes())
    w.close()


if __name__ == "__main__":
    main()
