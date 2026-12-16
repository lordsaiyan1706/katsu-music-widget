#!/usr/bin/env python3
"""
Renders the tactile button caps as PNGs (xxxhdpi) with real blurred shadows:
soft drop shadow -> cylinder side (visible below the cap) -> convex face with a
thin outline and a top-left highlight. A pressed variant travels down, its side
shrinks and the shadow tightens. Run from the repo root: python3 tools/gen_tactile.py

Geometry (fractions of the view's height H): the cap face is centred at
(W/2, 0.45H) with half-height 0.40H, so the extra space below holds the shadow.
Widget code offsets the glyph padding by the same amount (see WidgetRenderer).
"""
import os
from PIL import Image, ImageDraw, ImageFilter, ImageChops

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
OUT = os.path.join(RES, "drawable-xxxhdpi")
DRAW = os.path.join(RES, "drawable")
os.makedirs(OUT, exist_ok=True)
SS = 4  # supersampling

PALETTES = {
    "light": dict(face=((250, 248, 244), (229, 224, 217)), side=((198, 191, 182), (160, 152, 143)),
                  outline=(172, 164, 154, 255), shadow=(70, 52, 35), shadow_a=0.42, hi=200),
    "dark": dict(face=((78, 78, 82), (56, 56, 60)), side=((36, 36, 39), (22, 22, 24)),
                 outline=(22, 22, 24, 255), shadow=(0, 0, 0), shadow_a=0.65, hi=60),
    "accent": dict(face=((255, 132, 52), (246, 94, 6)), side=((206, 74, 0), (170, 58, 0)),
                   outline=(196, 74, 4, 255), shadow=(150, 50, 0), shadow_a=0.42, hi=150),
}

CY, HALF = 0.45, 0.40


def shape(draw, kind, box, fill=None, outline=None, width=0, radius=0, side=None):
    x0, y0, x1, y1 = box
    if kind == "round":
        draw.ellipse(box, fill=fill, outline=outline, width=width)
    elif kind == "square":
        draw.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)
    else:  # segment halves: rounded on the outer side only
        corners = (True, False, False, True) if side == "left" else (False, True, True, False)
        draw.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width, corners=corners)


def gradient(size, top, bottom):
    w, h = size
    g = Image.new("RGBA", (1, h))
    for y in range(h):
        t = y / max(1, h - 1)
        g.putpixel((0, y), tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)) + (255,))
    return g.resize((w, h))


def render(kind, theme, pressed, w_dp, h_dp, side=None):
    p = PALETTES[theme]
    W, H = int(w_dp * 4) * SS, int(h_dp * 4) * SS  # xxxhdpi = 4 px/dp
    travel = 0.028 * H if pressed else 0.0
    depth = (0.018 if pressed else 0.05) * H
    cy = CY * H + travel
    half = HALF * H
    if kind == "round":
        x0, x1 = W / 2 - half, W / 2 + half
    elif kind == "square":
        x0, x1 = W / 2 - half, W / 2 + half
    else:
        x0, x1 = (0.10 * H, W - 0.5 * SS) if side == "left" else (0.5 * SS, W - 0.10 * H)
    box = (x0, cy - half, x1, cy + half)
    radius = 0.2 * H if kind == "square" else 0.36 * H
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))

    # 1. soft drop shadow + tight contact shadow
    for off, blur, alpha in ([(0.075, 0.05, p["shadow_a"]), (0.035, 0.018, p["shadow_a"] * 0.8)] if not pressed
                             else [(0.045, 0.03, p["shadow_a"] * 0.8), (0.02, 0.01, p["shadow_a"] * 0.7)]):
        m = Image.new("L", (W, H), 0)
        d = ImageDraw.Draw(m)
        b = (box[0] + 0.01 * H, box[1] + off * H, box[2] - 0.01 * H, box[3] + off * H)
        shape(d, kind, b, fill=int(255 * alpha), radius=radius, side=side)
        m = m.filter(ImageFilter.GaussianBlur(blur * H))
        sh = Image.new("RGBA", (W, H), p["shadow"] + (0,))
        sh.putalpha(m)
        img = Image.alpha_composite(img, sh)

    # 2. cylinder side (the cap seen from slightly above)
    m = Image.new("L", (W, H), 0)
    sbox = (box[0], box[1] + depth, box[2], box[3] + depth)
    shape(ImageDraw.Draw(m), kind, sbox, fill=255, radius=radius, side=side)
    side_img = gradient((W, H), p["side"][0], p["side"][1])
    layer = Image.new("RGBA", (W, H), (0, 0, 0, 0)); layer.paste(side_img, (0, 0), m)
    img = Image.alpha_composite(img, layer)
    ol = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    shape(ImageDraw.Draw(ol), kind, sbox, outline=p["outline"], width=int(0.012 * H), radius=radius, side=side)
    img = Image.alpha_composite(img, ol)

    # 3. face: vertical gradient (darker when pressed) + top-left sheen
    m = Image.new("L", (W, H), 0)
    shape(ImageDraw.Draw(m), kind, box, fill=255, radius=radius, side=side)
    ft, fb = p["face"]
    if pressed:
        ft = tuple(int(c * 0.93) for c in ft); fb = tuple(int(c * 0.95) for c in fb)
    face = gradient((W, H), ft, fb)
    sheen = Image.new("L", (W, H), 0)
    sd = ImageDraw.Draw(sheen)
    cx0 = (box[0] + box[2]) / 2 - 0.25 * half
    sd.ellipse((cx0 - 0.9 * half, cy - 1.25 * half, cx0 + 0.9 * half, cy + 0.2 * half), fill=p["hi"] // (3 if pressed else 2))
    sheen = sheen.filter(ImageFilter.GaussianBlur(0.12 * H))
    face = Image.composite(Image.new("RGBA", (W, H), (255, 255, 255, 255)), face, sheen)
    layer = Image.new("RGBA", (W, H), (0, 0, 0, 0)); layer.paste(face, (0, 0), m)
    img = Image.alpha_composite(img, layer)

    # 4. outline + inner top highlight / bottom shade ring
    ol = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    od = ImageDraw.Draw(ol)
    shape(od, kind, box, outline=p["outline"], width=int(0.014 * H), radius=radius, side=side)
    img = Image.alpha_composite(img, ol)
    rim = Image.new("L", (W, H), 0)
    inner = (box[0] + 0.03 * H, box[1] + 0.03 * H, box[2] - 0.03 * H, box[3] - 0.03 * H)
    shape(ImageDraw.Draw(rim), kind, inner, outline=255, width=int(0.02 * H), radius=max(0, radius - 0.03 * H), side=side)
    rim = rim.filter(ImageFilter.GaussianBlur(0.008 * H))
    topmask = gradient((W, H), (255,) * 3, (0,) * 3).convert("L")
    rim_hi = ImageChops.multiply(rim, topmask)
    hl = Image.new("RGBA", (W, H), (255, 255, 255, 0)); hl.putalpha(rim_hi.point(lambda v: int(v * (0.55 if theme != "dark" else 0.18))))
    img = Image.alpha_composite(img, hl)

    return img.resize((W // SS, H // SS), Image.LANCZOS)


SPECS = [("round", 36, 36, None), ("square", 36, 36, None), ("seg_left", 46, 36, "left"), ("seg_right", 46, 36, "right")]
for kind, w, h, side in SPECS:
    shape_kind = "seg" if kind.startswith("seg") else kind
    for theme in ("light", "dark", "accent"):
        if theme == "accent" and kind != "round":
            continue
        for pressed in (False, True):
            name = f"cap_{kind}_{theme}_{'p' if pressed else 'n'}.png"
            render(shape_kind, theme, pressed, w, h, side).save(os.path.join(OUT, name), optimize=True)
        sel = f"btn_{kind}_{theme}.xml"
        with open(os.path.join(DRAW, sel), "w") as f:
            f.write(f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/gen_tactile.py. Tactile cap: normal / pressed. -->
<selector xmlns:android="http://schemas.android.com/apk/res/android"
    android:exitFadeDuration="140">
    <item android:state_pressed="true" android:drawable="@drawable/cap_{kind}_{theme}_p"/>
    <item android:drawable="@drawable/cap_{kind}_{theme}_n"/>
</selector>
''')
print("tactile caps generated")
