#!/usr/bin/env python3
"""Makes the short touch sounds into app/src/main/res/raw: a wooden fish's knock, two wooden beads meeting, one drop
on still water (the 功過格's pond), a harmonic for the lotus pond's count, a bean landing in a glazed bowl, and the 引磬
that ends a timed sitting. Made by arithmetic with a fixed seed, so they come out the same every time and owe
nothing to any recording. Usage: counter_sounds.py [directory]; prints each one's length and level to check."""
import math, os, random, struct, sys, wave

RATE = 44100


def modes(t, parts, slide=0.0):
    """A struck thing: a few resonances, each dying at its own rate."""
    s = 0.0
    for f, a, d in parts:
        ph = 2 * math.pi * f * (t + slide * (1 - math.exp(-t * 60)))
        s += a * math.exp(-d * t) * math.sin(ph)
    return s


def woodfish(n):
    # A hollow note, the wood over it, and a dry top; the mallet touching is a few milliseconds of soft noise.
    parts = [(198.0, 0.30, 24.0), (392.0, 1.00, 21.0), (611.0, 0.34, 34.0), (884.0, 0.42, 46.0), (1470.0, 0.16, 80.0), (2630.0, 0.06, 150.0)]
    low = 0.0
    out = []
    for i in range(n):
        t = i / RATE
        low += (random.uniform(-1, 1) - low) * 0.35
        out.append(modes(t, parts, 0.0016) + 0.55 * low * math.exp(-t * 900))
    return out


def bead(n):
    # Small, hard and over at once: kept low in level and without its highest ring, so that it never ticks at the ear.
    parts = [(1180.0, 0.55, 95.0), (1920.0, 1.00, 120.0), (3040.0, 0.40, 170.0), (4300.0, 0.10, 260.0)]
    low = 0.0
    out = []
    for i in range(n):
        t = i / RATE
        low += (random.uniform(-1, 1) - low) * 0.25
        # The second bead settles against the first a moment later, more softly.
        later = t - 0.021
        s = modes(t, parts) + 0.35 * low * math.exp(-t * 1100)
        if later > 0:
            s += 0.32 * modes(later, parts)
        out.append(s)
    return out


def drop(n):
    # A drop's note rises as its bubble closes, and it has no attack to speak of; a smaller one follows.
    def one(t, start, rise, decay):
        ph = 2 * math.pi * (start * t + rise * (1 - math.exp(-t * 26)) / 26)
        return math.sin(ph) * min(1.0, t / 0.004) * math.exp(-t * decay)

    out = []
    for i in range(n):
        t = i / RATE
        s = one(t, 470.0, 620.0, 17.0)
        later = t - 0.085
        if later > 0:
            s += 0.28 * one(later, 690.0, 540.0, 26.0)
        out.append(s)
    return out


def lotus(n):
    # The lotus pond's 聲: a string touched at its harmonic (泛音), round and warm, with no drop's rising chirp. A soft
    # beginning, the note itself and two quiet overtones that go first, so that a thousand in a row do not tire the ear.
    f = 587.33
    parts = [(f, 1.00, 7.5), (f * 2, 0.26, 11.0), (f * 3, 0.07, 17.0)]
    out = []
    for i in range(n):
        t = i / RATE
        out.append(modes(t, parts) * (1 - math.exp(-t / 0.004)))
    return out


def bowl_bean(n):
    # A small dry bean on glaze: a light high tick, and the little hop after it.
    parts = [(2350.0, 1.00, 170.0), (3650.0, 0.55, 230.0), (5500.0, 0.18, 340.0), (820.0, 0.22, 90.0)]
    out = []
    for i in range(n):
        t = i / RATE
        later = t - 0.058
        s = modes(t, parts)
        if later > 0:
            s += 0.26 * modes(later, parts)
        out.append(s)
    return out


def bell(n):
    # A small hand bell (引磬) struck once with its rod: a bright first ring that dies slowly, a bowl's partials over it
    # (near 1 : 2.7 : 5.1, as cup bells go), each pair a hair apart so that the note breathes as it fades.
    parts = [(1046.0, 1.00, 0.9), (1049.0, 0.55, 0.9), (2830.0, 0.42, 1.7), (2836.0, 0.20, 1.7),
             (5310.0, 0.12, 3.6), (8240.0, 0.035, 6.0), (523.0, 0.06, 1.4)]
    out = []
    for i in range(n):
        t = i / RATE
        s = modes(t, parts)
        # The rod meeting the rim: a few milliseconds of bright noise, soft enough not to click.
        s += 0.18 * random.uniform(-1, 1) * math.exp(-t * 700)
        out.append(s)
    return out


def write(path, make, seconds, level):
    random.seed(108)
    n = int(RATE * seconds)
    raw = make(n)
    out = []
    for i, v in enumerate(raw):
        t = i / RATE
        v *= min(1.0, t / 0.0008) * min(1.0, (seconds - t) / 0.03)
        out.append(v)
    peak = max(abs(v) for v in out)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(v / peak * level * 32767)) for v in out))
    rms = math.sqrt(sum((v / peak * level) ** 2 for v in out) / n)
    print(f"{os.path.basename(path)}: {seconds:.2f} s, peak {level:.2f}, rms {rms:.3f}")


if __name__ == "__main__":
    where = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/res/raw"
    os.makedirs(where, exist_ok=True)
    write(os.path.join(where, "woodfish.wav"), woodfish, 0.32, 0.86)
    write(os.path.join(where, "bead.wav"), bead, 0.14, 0.55)
    write(os.path.join(where, "drop.wav"), drop, 0.42, 0.62)
    write(os.path.join(where, "bean.wav"), bowl_bean, 0.16, 0.5)
    write(os.path.join(where, "lotus.wav"), lotus, 0.6, 0.5)
    write(os.path.join(where, "bell.wav"), bell, 4.2, 0.62)
