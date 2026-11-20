#!/usr/bin/env python3
"""Cuts the counter's bead sound (res/raw/bead_rosary.wav) from a CC0 recording: jaset13045's "rosary.wav" on
Freesound (https://freesound.org/people/jaset13045/sounds/347928/), its public MP3 preview decoded to 44.1 kHz mono
first with macOS's afconvert:

    afconvert -f WAVE -d LEI16@44100 -c 1 rosary-preview.mp3 rosary.wav
    python3 -I tools/sound/cut_bead.py rosary.wav app/src/main/res/raw/bead_rosary.wav

The click at 5.82 s, from 4 ms before its peak for 174 ms; a 1 ms fade in and a 60 ms fade out; two passes of a
one-pole low-pass at 3.6 kHz, as the glass-bright click would tick at the ear; peak at -3 dBFS. Plain Python."""
import array, math, sys, wave

AT, LENGTH, CUTOFF, PEAK_DB = 5.820, 0.17, 3600.0, -3.0


def main(src: str, out: str) -> None:
    w = wave.open(src)
    r = w.getframerate()
    a = array.array("h", w.readframes(w.getnframes()))
    on = int(AT * r)
    window = a[on:on + int(r * 0.006)]
    peak_at = on + max(range(len(window)), key=lambda i: abs(window[i]))
    start = max(0, peak_at - int(r * 0.004))
    x = [float(v) for v in a[start:peak_at + int(r * LENGTH)]]
    n, fade_in, fade_out = len(x), int(r * 0.001), min(int(r * 0.06), len(x) // 2)
    for j in range(fade_in):
        x[j] *= j / fade_in
    for j in range(fade_out):
        x[n - 1 - j] *= (j / fade_out) ** 2
    k = 1 - math.exp(-2 * math.pi * CUTOFF / r)
    for _ in range(2):
        s, y = 0.0, []
        for v in x:
            s += k * (v - s)
            y.append(s)
        x = y
    g = 32767 * 10 ** (PEAK_DB / 20) / max(abs(v) for v in x)
    o = wave.open(out, "wb")
    o.setnchannels(1)
    o.setsampwidth(2)
    o.setframerate(r)
    o.writeframes(array.array("h", [int(round(v * g)) for v in x]).tobytes())
    o.close()
    print(f"{out}: {n / r * 1000:.0f} ms")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
