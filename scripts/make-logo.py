#!/usr/bin/env python3
"""Draws the OrbisLink TV logo and every asset made from it, from geometry.

The aurora disc with the four controller shapes on one 2x2 grid centred on the disc, and the "TV" tab in the
circle's lower-right corner, inside the grid. Each shape is drawn from its distance field at the output's own size,
so every density is sharp. The disc's colours are a fit of the earlier artwork (AURORA below).

Run from the repository root: python3 scripts/make-logo.py. Needs Pillow and numpy.
"""
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

RES = Path("app/src/main/res")
FONT = RES / "font/figtree_bold.ttf"
NAVY = (11, 16, 32)  # @color/ic_launcher_background
WORDMARK = (244, 241, 234)

# Degree-5 polynomial in (u, v), the disc's unit coordinates (y down), per channel; terms u^i v^j for i + j <= 5.
TERMS = [(i, j) for i in range(6) for j in range(6 - i)]
AURORA = [
    (190.6, -107.9, -102.1, 191.4, 64.2, -103.9, -1.4, 68.2, -18.2, 60.9, 23.1, -80.7, -40.3, 282.7, 75.6, 81.4,
     -77.9, -2.1, 51.3, -13.9, -52.2),
    (58.4, -46.7, -31.9, 75.5, 21.3, -43.6, 10.1, -15.8, 15.2, 41.8, -8.6, -26.5, -12.1, 91.2, 17.8, 43.9, -17.6,
     -32.5, 20.7, -9.7, -32.9),
    (154.8, 0.5, -21.8, 65.1, 18.3, -48.5, -25.2, -23.8, -97.4, -35.2, 48.3, -101.7, 84.9, 78.4, -134.9, -19.5, 49.8,
     104.0, 59.9, -44.1, 21.7),
]

# Geometry in disc radii.
CELL = 0.53  # one grid cell
GAP = 0.09
STROKE = 0.118
STEP = (CELL + GAP) / 2  # cell centre offset from the disc centre
PILL_W, PILL_H = 0.80 * CELL, 0.40 * CELL
KNOCKOUT = 0.05  # clear ring between the tab and the circle


def seg(px, py, ax, ay, bx, by):
    dx, dy = bx - ax, by - ay
    t = np.clip(((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy), 0, 1)
    return np.hypot(px - ax - t * dx, py - ay - t * dy)


def round_box(px, py, hx, hy, r):
    qx, qy = np.abs(px) - hx + r, np.abs(py) - hy + r
    return np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) + np.minimum(np.maximum(qx, qy), 0) - r


def cover(d, px_per_unit):
    return np.clip(0.5 - d * px_per_unit, 0, 1)


def pill_box():
    right = STEP + CELL / 2
    bottom = STEP + CELL / 2
    return right - PILL_W / 2, bottom - PILL_H / 2  # centre


def tv_text(size, scale, ox, oy):
    """Coverage of "TV" centred (by its ink) on the tab, at an output of `size` px with `scale` px per unit."""
    ss = 4
    big = size * ss
    font = ImageFont.truetype(str(FONT), round(PILL_H * 0.70 * scale * ss))
    img = Image.new("L", (big, big), 0)
    draw = ImageDraw.Draw(img)
    l, t, r, b = draw.textbbox((0, 0), "TV", font=font)
    cx, cy = pill_box()
    x = (ox + cx * scale) * ss - (l + r) / 2
    y = (oy + cy * scale) * ss - (t + b) / 2
    draw.text((x, y), "TV", font=font, fill=255)
    return np.asarray(img.resize((size, size), Image.LANCZOS), dtype=np.float64) / 255


def glyphs(size, scale, ox, oy):
    """Coverage (0..1) of the white mark at `size` px, `scale` px per disc radius, disc centre at (ox, oy)."""
    y, x = np.mgrid[0:size, 0:size] + 0.5
    u, v = (x - ox) / scale, (y - oy) / scale
    half = STROKE / 2
    # Square: a rounded box a little smaller than the cell, as a square looks bigger than a circle of its width.
    s = 0.90 * CELL / 2 - half
    d_sq = np.abs(round_box(u + STEP, v + STEP, s, s, 0.17 * CELL)) - half
    # Triangle: equilateral, round joins, a little wider than the cell and lifted so it does not sit low.
    side = 1.0 * CELL - STROKE
    h = side * np.sqrt(3) / 2
    tx, ty = STEP, -STEP - 0.02 * CELL
    pts = [(tx, ty - h / 2), (tx + side / 2, ty + h / 2), (tx - side / 2, ty + h / 2)]
    d_tri = np.minimum.reduce([seg(u, v, *pts[k], *pts[(k + 1) % 3]) for k in range(3)]) - half
    # X: two strokes with round caps.
    a = 0.86 * CELL / 2 - half
    d_x = np.minimum(seg(u, v, -STEP - a, STEP - a, -STEP + a, STEP + a),
                     seg(u, v, -STEP - a, STEP + a, -STEP + a, STEP - a)) - half
    # Circle: the full cell.
    d_o = np.abs(np.hypot(u - STEP, v - STEP) - (CELL / 2 - half)) - half
    # The tab, and the ring cleared round it.
    pcx, pcy = pill_box()
    d_pill = round_box(u - pcx, v - pcy, PILL_W / 2, PILL_H / 2, PILL_H / 2)
    d_o = np.maximum(d_o, KNOCKOUT - d_pill)
    shapes = np.maximum.reduce([cover(d, scale) for d in (d_sq, d_tri, d_x, d_o)])
    pill = cover(d_pill, scale) * (1 - tv_text(size, scale, ox, oy))
    return np.maximum(shapes, pill)


def aurora(size, scale, ox, oy):
    y, x = np.mgrid[0:size, 0:size] + 0.5
    u, v = (x - ox) / scale, (y - oy) / scale
    rgb = np.stack([sum(c * u ** i * v ** j for c, (i, j) in zip(ch, TERMS)) for ch in AURORA], -1)
    return np.clip(rgb, 0, 255), cover(np.hypot(u, v) - 1, scale)


def disc(size, radius_px, zoom=1.0, clip_px=None):
    """The whole logo: aurora disc and white mark, transparent outside. `zoom` scales the art inside the clip."""
    o = size / 2
    scale = radius_px * zoom
    rgb, inside = aurora(size, scale, o, o)
    if clip_px is not None:
        y, x = np.mgrid[0:size, 0:size] + 0.5
        inside = cover((np.hypot(x - o, y - o) - clip_px) / scale, scale)
    g = glyphs(size, scale, o, o)[..., None]
    out = rgb * (1 - g) + 255 * g
    return Image.fromarray(np.dstack([out, inside * 255]).round().astype(np.uint8), "RGBA")


def mono(size, radius_px):
    g = glyphs(size, radius_px, size / 2, size / 2)
    return Image.fromarray(np.dstack([np.full((size, size, 3), 255.0), g * 255]).round().astype(np.uint8), "RGBA")


def banner(w, h):
    k = w / 960  # laid out at 960 x 540 (xxhdpi)
    img = Image.new("RGBA", (w, h), NAVY + (255,))
    d = round(324 * k)
    img.alpha_composite(disc(d, d / 2 - 0.5), (round(228.5 * k - d / 2), round(269.5 * k - d / 2)))
    ss = 4
    font = ImageFont.truetype(str(FONT), round(78 * k * ss))
    layer = Image.new("L", (w * ss, h * ss), 0)
    draw = ImageDraw.Draw(layer)
    l, t, r, b = draw.textbbox((0, 0), "OrbisLink TV", font=font)
    draw.text((450 * k * ss - l, 269.5 * k * ss - (t + b) / 2), "OrbisLink TV", font=font, fill=255)
    text = Image.new("RGBA", (w, h), WORDMARK + (255,))
    text.putalpha(layer.resize((w, h), Image.LANCZOS))
    img.alpha_composite(text)
    return img.convert("RGB")


def save(img, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path, optimize=True)
    print(path)


def main():
    logo = disc(512, 234.5)
    save(logo, RES / "drawable-nodpi/orbislinktv_logo.png")
    save(logo, Path("docs/branding/orbislinktv-logo-512.png"))
    # The rail's logo: the art 10% bigger, clipped to the circle, so the shapes read at 32 dp.
    save(disc(256, 128, zoom=1.1, clip_px=128), RES / "drawable-nodpi/orbislinktv_rail_logo.png")
    for name, px in {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}.items():
        r = px * 0.342  # the disc just over the launcher's 72 dp mask (of the 108 dp layer)
        save(disc(px, r), RES / f"mipmap-{name}/ic_launcher_foreground.png")
        save(mono(px, r), RES / f"mipmap-{name}/ic_launcher_monochrome.png")
    for name, w in {"mdpi": 320, "hdpi": 480, "xhdpi": 640, "xxhdpi": 960}.items():
        save(banner(w, w * 9 // 16), RES / f"drawable-{name}/banner.png")


if __name__ == "__main__":
    main()
