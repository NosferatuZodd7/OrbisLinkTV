#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Bakes the backdrop's black scrims (docs/design.md, "Backdrop") as dithered lossless WebP tiles.

Each tile varies along one axis only and repeats along the other, so it is drawn 1:1 across it. The alpha is
dithered (a fixed seed, so the output is the same each run) to keep the dark ramps from banding on a TV.
Run from the repository root: python3 scripts/make-scrims.py
"""
import numpy as np
from PIL import Image

OUT = "app/src/main/res/drawable-nodpi/"
REPEAT = 32  # the tile's size along the axis it repeats on
rng = np.random.default_rng(7)


def smooth(t):
    t = np.clip(t, 0.0, 1.0)
    return t * t * (3 - 2 * t)


def save(name, alpha, horizontal):
    """alpha: the ramp (0..1) along the varying axis; horizontal: whether it varies along x."""
    n = alpha.size
    shape = (REPEAT, n) if horizontal else (n, REPEAT)
    ramp = alpha[None, :] if horizontal else alpha[:, None]
    a = np.floor(np.broadcast_to(ramp, shape) * 255 + rng.random(shape))
    rgba = np.zeros(shape + (4,), np.uint8)
    rgba[..., 3] = np.clip(a, 0, 255).astype(np.uint8)
    Image.fromarray(rgba, "RGBA").save(OUT + name, "WEBP", lossless=True, quality=100, method=6, exact=True)


# Hero, from the left: 92% black to 40% of the width, easing to nothing at 75% (1920 px wide, scaled to the screen).
x = (np.arange(1920) + 0.5) / 1920
save("scrim_left.webp", 0.92 * (1 - smooth((x - 0.40) / 0.35)), horizontal=True)
# From the bottom: black, easing to nothing over 45% of the height (a 1080 px screen's 486 px, top to bottom).
y = (np.arange(486) + 0.5) / 486
save("scrim_bottom.webp", smooth(y), horizontal=False)
# Under the top bar: 70% black easing to nothing over 120 dp (240 px at xhdpi), top to bottom.
y = (np.arange(240) + 0.5) / 240
save("scrim_top.webp", 0.70 * (1 - smooth(y)), horizontal=False)
