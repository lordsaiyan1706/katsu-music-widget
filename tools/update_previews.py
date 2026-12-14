#!/usr/bin/env python3
"""
Copies the Robolectric renders (docs/previews, produced by `./gradlew testDebugUnitTest`)
into the widget-picker preview images (res/drawable-nodpi/preview_*.png).
"""
import os
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "docs", "previews")
DST = os.path.join(ROOT, "app", "src", "main", "res", "drawable-nodpi")

for size in ["1x1", "2x1", "2x2", "4x1", "4x2"]:
    im = Image.open(os.path.join(SRC, f"widget_{size}_light.png")).convert("RGBA")
    # Renders are xxhdpi; the picker scales previews to its cell, so ~2x is plenty.
    im = im.resize((im.width * 2 // 3, im.height * 2 // 3), Image.LANCZOS)
    im.save(os.path.join(DST, f"preview_{size}.png"), optimize=True)
    print("preview", size, im.size)
