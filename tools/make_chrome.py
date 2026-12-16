#!/usr/bin/env python3
"""
Turns the enclosure parts exported by ChromeAssetsTest (app/build/chrome, xxxhdpi)
into widget drawables:
  enclosure_{light,dark}.9.png  stretchable body (shadow, bevel, face) the launcher scales
  tab_accent.9.png              orange slider tab (stretches horizontally)
  screw_{light,dark}.png, led_on.png, led_off.png, grain_tile.png

Run:  ./gradlew testDebugUnitTest --tests '*ChromeAssetsTest*' && python3 tools/make_chrome.py
"""
import os, random
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app", "build", "chrome")
RES = os.path.join(ROOT, "app", "src", "main", "res")
X4 = os.path.join(RES, "drawable-xxxhdpi")
NODPI = os.path.join(RES, "drawable-nodpi")
os.makedirs(X4, exist_ok=True); os.makedirs(NODPI, exist_ok=True)
D = 4  # px per dp


def ninepatch(img, sx, sy, px=None, py=None):
    """sx/sy: stretch ranges (px) on x/y; px/py: content padding ranges (px)."""
    w, h = img.size
    out = Image.new("RGBA", (w + 2, h + 2), (0, 0, 0, 0))
    out.paste(img, (1, 1))
    black = (0, 0, 0, 255)
    if sx:
        for x in range(*sx): out.putpixel((x + 1, 0), black)
    if sy:
        for y in range(*sy): out.putpixel((0, y + 1), black)
    if px:
        for x in range(*px): out.putpixel((x + 1, h + 1), black)
    if py:
        for y in range(*py): out.putpixel((w + 1, y + 1), black)
    return out


for theme in ("light", "dark"):
    body = Image.open(os.path.join(SRC, f"body_{theme}.png")).convert("RGBA")
    # Sample is 120 x 132 dp. Corners (radius 20 + insets) stay fixed; the middle band stretches.
    np_img = ninepatch(body, (32 * D, 88 * D), (32 * D, 90 * D), (6 * D, 114 * D), (8 * D, 117 * D))
    np_img.save(os.path.join(X4, f"enclosure_{theme}.9.png"), optimize=True)
    Image.open(os.path.join(SRC, f"screw_{theme}.png")).save(os.path.join(X4, f"screw_{theme}.png"), optimize=True)

for n in ("led_on", "led_off"):
    Image.open(os.path.join(SRC, f"{n}.png")).save(os.path.join(X4, f"{n}.png"), optimize=True)

tab = Image.open(os.path.join(SRC, "tab.png")).convert("RGBA")
ninepatch(tab, (8 * D, 26 * D), None).save(os.path.join(X4, "tab_accent.9.png"), optimize=True)

# Matte grain: tiled over the face by an inset ImageView (stays inside the rounded corners).
random.seed(11)
g = Image.new("LA", (96, 96))
px = g.load()
for y in range(96):
    for x in range(96):
        px[x, y] = (0, random.randint(0, 22)) if random.random() < 0.5 else (255, random.randint(0, 30))
g.save(os.path.join(NODPI, "grain_tile.png"), optimize=True)
print("chrome drawables written")
