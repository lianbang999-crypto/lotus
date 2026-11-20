"""Original integer-grid Lotus guide for the film, not an Android app feature.

The little forelock, warm complexion and pale lotus bib refer to the user's
Lotus character. Every pixel below is newly drawn; no source image is sampled.
The fixed canvas is 48 x 56 source pixels, including animation headroom.
"""
from __future__ import annotations

import json
import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont, ImageOps

ROOT = Path(__file__).resolve().parent
SIZE = (48, 56)
PALETTE = {
    'ink': '#674c3c',
    'hair_dark': '#61483b',
    'hair': '#805b46',
    'hair_light': '#aa7c56',
    'skin_shadow': '#d7a17e',
    'skin': '#f2c4a0',
    'skin_light': '#ffddbb',
    'cheek': '#e5a690',
    'cloth_shadow': '#b8c7b8',
    'cloth': '#e4e9d7',
    'cloth_light': '#f7f3df',
    'ochre': '#ba9153',
    'ochre_light': '#e2c27a',
    'celadon': '#91b6a7',
    'eye': '#594434',
    'eye_light': '#fff7df',
}


def _base(t: float, pose: str, look: float) -> Image.Image:
    im = Image.new('RGBA', SIZE)
    d = ImageDraw.Draw(im)
    p = PALETTE
    # All dimensions are integer source pixels. No antialiasing or vector edges.
    breath = 1 if math.sin(t * 2 * math.pi / 2.6) > .55 else 0
    walk = int(t * 6) % 2
    sleeping = pose == 'sleep'
    blink = sleeping or ((t + .38) % 4.7 < .13) or ((t + 2.1) % 10.9 < .10)
    # Pixel shadow is deliberately faint and stepped, never a soft raster blur.
    if pose != 'jump':
        d.rectangle((13, 51, 34, 52), fill=(85, 73, 53, 24))
        d.rectangle((16, 50, 31, 53), fill=(85, 73, 53, 24))

    if sleeping:
        # Seated folded legs: the head remains in the same calm, recognisable pose.
        body_y = 33
        d.rectangle((10, 46, 35, 48), fill=p['ink'])
        d.rectangle((11, 44, 34, 47), fill=p['skin'])
        d.rectangle((14, 43, 31, 46), fill=p['cloth'])
        d.rectangle((13, 47, 20, 48), fill=p['skin_light'])
        d.rectangle((27, 47, 33, 48), fill=p['skin_light'])
    else:
        body_y = 29 + breath
        # Shorts and two independently stepped feet make walking legible.
        d.rectangle((15, 41, 30, 45), fill=p['ink'])
        d.rectangle((16, 41, 29, 45), fill=p['cloth_shadow'])
        lift_l = 1 if pose == 'walk' and walk == 0 else 0
        lift_r = 1 if pose == 'walk' and walk == 1 else 0
        d.rectangle((16, 44-lift_l, 21, 48-lift_l), fill=p['skin_shadow'])
        d.rectangle((17, 44-lift_l, 20, 47-lift_l), fill=p['skin'])
        d.rectangle((24, 44-lift_r, 29, 48-lift_r), fill=p['skin_shadow'])
        d.rectangle((25, 44-lift_r, 28, 47-lift_r), fill=p['skin'])
        d.rectangle((14 if lift_l else 15, 48-lift_l, 21, 49-lift_l), fill=p['ink'])
        d.rectangle((15 if lift_l else 16, 48-lift_l, 21, 48-lift_l), fill=p['skin_light'])
        d.rectangle((24, 48-lift_r, 31 if lift_r else 30, 49-lift_r), fill=p['ink'])
        d.rectangle((24, 48-lift_r, 30 if lift_r else 29, 48-lift_r), fill=p['skin_light'])

    # Torso, neck and two warm arms are behind the pale lotus bib.
    d.rectangle((19, 26, 26, body_y+4), fill=p['skin_shadow'])
    d.rectangle((20, 27, 25, body_y+3), fill=p['skin'])
    d.rectangle((15, body_y, 30, 40), fill=p['ink'])
    d.rectangle((16, body_y, 29, 40), fill=p['skin'])
    d.rectangle((13, body_y+2, 16, 40), fill=p['skin_shadow'])
    d.rectangle((14, body_y+2, 16, 39), fill=p['skin_light'])
    d.rectangle((30, body_y+2, 33, 40), fill=p['skin_shadow'])
    d.rectangle((30, body_y+2, 32, 39), fill=p['skin_light'])
    if pose == 'walk':
        ay = 36 + (1 if walk else -1)
        d.rectangle((12, ay, 16, ay+4), fill=p['skin'])
        d.rectangle((31, 38-(1 if walk else -1), 34, 41-(1 if walk else -1)), fill=p['skin'])
    if pose == 'point':
        # One straight pointing finger, never a floating prop or an extra hand.
        d.rectangle((30, 31, 36, 34), fill=p['skin_shadow'])
        d.rectangle((30, 31, 37, 33), fill=p['skin_light'])
        d.rectangle((36, 29, 41, 31), fill=p['ink'])
        d.rectangle((36, 29, 40, 30), fill=p['skin_light'])
        d.rectangle((36, 32, 38, 34), fill=p['skin'])
    elif pose == 'wave':
        d.rectangle((30, 26, 33, 34), fill=p['skin_shadow'])
        d.rectangle((31, 25, 34, 30), fill=p['skin_light'])
        d.rectangle((32, 23 if int(t*5)%2 else 24, 35, 27), fill=p['skin'])
    elif pose == 'hold':
        d.rectangle((29, 33, 35, 36), fill=p['skin_shadow'])
        d.rectangle((29, 33, 34, 35), fill=p['skin_light'])
        # Tiny writing brush, drawn on the same integer grid as the character.
        d.line((35, 24, 38, 42), fill=p['ink'], width=2)
        d.line((35, 24, 37, 38), fill=p['ochre_light'], width=1)
        d.rectangle((37, 40, 39, 43), fill=p['hair_dark'])
        d.point((39, 44), fill=p['ink'])

    # Cloth silhouette is a small rectangular bib with a tapered hem.
    d.rectangle((17, body_y+2, 28, 39), fill=p['cloth_shadow'])
    d.rectangle((18, body_y+2, 27, 40), fill=p['cloth'])
    d.rectangle((19, body_y+3, 26, 41), fill=p['cloth_light'])
    d.rectangle((20, 41, 25, 42), fill=p['cloth_shadow'])
    d.line((18, body_y+1, 17, 34), fill=p['ochre'], width=1)
    d.line((27, body_y+1, 28, 34), fill=p['ochre'], width=1)
    # Five-petal lotus in celadon and ochre; it is a flower, never a heart.
    ly = body_y + 7
    d.line((20, ly+2, 22, ly+4, 25, ly+2), fill=p['celadon'], width=1)
    d.line((20, ly+2, 19, ly, 21, ly+1, 22, ly-2, 24, ly+1, 26, ly, 25, ly+2), fill=p['ochre'], width=1)
    d.point((22, ly+2), fill=p['ochre_light'])

    # Baby-shaped head, ears and the existing character's single brown forelock.
    hy = 3 if sleeping else 0
    d.rectangle((13, 11+hy, 31, 25+hy), fill=p['skin_shadow'])
    d.rectangle((10, 16+hy, 12, 21+hy), fill=p['skin_shadow'])
    d.rectangle((32, 16+hy, 34, 21+hy), fill=p['skin_shadow'])
    d.rectangle((11, 17+hy, 13, 20+hy), fill=p['skin'])
    d.rectangle((31, 17+hy, 33, 20+hy), fill=p['skin'])
    d.rectangle((14, 10+hy, 30, 26+hy), fill=p['skin'])
    d.rectangle((16, 9+hy, 28, 27+hy), fill=p['skin'])
    d.rectangle((14, 12+hy, 30, 21+hy), fill=p['skin_light'])
    d.rectangle((16, 10+hy, 27, 23+hy), fill=p['skin_light'])
    d.rectangle((16, 24+hy, 28, 26+hy), fill=p['skin'])
    d.rectangle((17, 27+hy, 27, 27+hy), fill=p['skin_shadow'])
    # Forelock is asymmetrical, with a one-pixel curl to the left.
    d.rectangle((23, 6+hy, 28, 10+hy), fill=p['hair_dark'])
    d.rectangle((25, 5+hy, 28, 9+hy), fill=p['hair_dark'])
    d.rectangle((24, 6+hy, 28, 9+hy), fill=p['hair'])
    d.rectangle((23, 8+hy, 26, 10+hy), fill=p['hair'])
    d.rectangle((20, 8+hy, 24, 9+hy), fill=p['hair_dark'])
    d.rectangle((18, 7+hy, 20, 8+hy), fill=p['hair_dark'])
    d.point((17, 8+hy), fill=p['hair'])
    d.line((25, 6+hy, 27, 6+hy), fill=p['hair_light'], width=1)
    d.point((24, 7+hy), fill=p['hair_light'])
    # Eyes do not grin at records; their attention follows the current action.
    gaze = max(-1, min(1, round(look)))
    if blink:
        d.line((16, 18+hy, 19, 18+hy), fill=p['eye'], width=1)
        d.line((25, 18+hy, 28, 18+hy), fill=p['eye'], width=1)
    else:
        for ex in [17+gaze, 26+gaze]:
            d.rectangle((ex, 17+hy, ex+1, 19+hy), fill=p['eye'])
            d.point((ex, 17+hy), fill=p['eye_light'])
    d.rectangle((14, 21+hy, 16, 22+hy), fill=p['cheek'])
    d.rectangle((28, 21+hy, 30, 22+hy), fill=p['cheek'])
    d.point((22, 21+hy), fill=p['skin_shadow'])
    d.line((21, 24+hy, 23, 24+hy), fill=p['ink'], width=1)

    if pose == 'jump':
        # This transforms only our freshly drawn integer-grid character, not source art.
        phase = t % 1.2
        if phase < .18:
            new_h = 51
            result = Image.new('RGBA', SIZE)
            result.alpha_composite(im.resize((48, new_h), Image.Resampling.NEAREST), (0, 5))
            im = result
        elif phase < .85:
            u = (phase-.18)/.67
            lift = round(4*5*u*(1-u))
            result = Image.new('RGBA', SIZE)
            result.alpha_composite(im, (0, -lift))
            im = result
        # A jump leaves its shadow on the same floor, rather than taking it along.
        shadow = Image.new('RGBA', SIZE)
        sd = ImageDraw.Draw(shadow)
        sd.rectangle((13, 51, 34, 52), fill=(85, 73, 53, 24))
        sd.rectangle((16, 50, 31, 53), fill=(85, 73, 53, 24))
        shadow.alpha_composite(im)
        im = shadow
    return im


def draw_mascot(t: float, pose: str = 'idle', scale: int = 4,
                facing: int = 1, look: float = 0) -> Image.Image:
    """Return a fixed-size RGBA sprite. Positive facing points right.

    Poses: idle, walk, point, hold, sleep, jump, wave. The art occupies about
    25 x 45 pixels on a 48 x 56 transparent canvas. `scale` must be an integer;
    only nearest-neighbour scaling is used, keeping every pixel crisp.
    """
    if not isinstance(scale, int) or scale < 1:
        raise ValueError('scale must be a positive integer')
    if pose not in {'idle', 'walk', 'point', 'hold', 'sleep', 'jump', 'wave'}:
        raise ValueError(f'Unknown pose: {pose}')
    im = _base(float(t), pose, float(look))
    if facing < 0:
        im = ImageOps.mirror(im)
    return im.resize((SIZE[0]*scale, SIZE[1]*scale), Image.Resampling.NEAREST)


def make_sheet():
    poses = [('idle', 0), ('idle', 4.34), ('walk', .05), ('walk', .23),
             ('point', .3), ('hold', .3), ('sleep', .3), ('jump', .10),
             ('jump', .5), ('wave', .3)]
    s = 4
    cell_w, cell_h = 222, 264
    sheet = Image.new('RGB', (cell_w*5, cell_h*2), '#f4eee2')
    d = ImageDraw.Draw(sheet)
    font = ImageFont.truetype('/System/Library/Fonts/Menlo.ttc', 17)
    for i, (pose, t) in enumerate(poses):
        x, y = (i%5)*cell_w, (i//5)*cell_h
        d.rectangle((x+5, y+5, x+cell_w-6, y+cell_h-6), outline='#d4c7af')
        sheet.paste(draw_mascot(t, pose, s, 1, 1 if pose == 'point' else 0), (x+15, y+4),
                    draw_mascot(t, pose, s, 1, 1 if pose == 'point' else 0))
        d.text((x+17, y+235), f'{pose} {t:.2f}', font=font, fill='#675344')
    sheet.save(ROOT/'mascot-sheet.png')
    (ROOT/'mascot-palette.json').write_text(json.dumps({
        'canvas': list(SIZE), 'palette': PALETTE,
        'authoring': 'Original integer-grid code drawing for the Lotus film guide; source images not sampled.',
        'reference': 'User Lotus character: single brown forelock, warm complexion, pale lotus bib.',
        'film_only': True,
    }, ensure_ascii=False, indent=2)+'\n')


if __name__ == '__main__':
    make_sheet()
