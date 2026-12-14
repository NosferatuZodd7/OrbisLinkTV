#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""
Builds the contrast fixtures under app/src/test/resources/contrast/ (ContrastTest reads them): for each backdrop, the
brightest each screen cell can get, as a 240x135 PNG (one cell = 8x8 px at 1080p), with the baked scrims composited.

- Orbit (graphite.png, indigo.png): every frame of the video, laid out as OrbitBackground does (the picture 1.24 times
  the screen, from its left edge, centred vertically), per channel max over all frames and over each cell's
  neighbourhood. The veil is left out: the test applies the one the app uses.
- Aurora and Gradient (aurora.png, gradient.png): the ambientBackground formulas at High intensity, max over the accent
  presets.

Needs ffmpeg, numpy and Pillow. Run from anywhere: scripts/make-contrast-fixtures.py
"""
import os
import subprocess
import sys

import numpy as np
from PIL import Image

W, H = 240, 135
ZOOM = 1.24
SUB = 4  # samples per cell side for the formula backdrops
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
RES = os.path.join(ROOT, "app/src/main/res")
OUT = os.path.join(ROOT, "app/src/test/resources/contrast")

# Theme.kt: Accent(start, end); High intensity multiplies the alphas by 1.45.
ACCENTS = [
    (0xE5408F, 0x7B3FE4), (0x5B7CFF, 0x2FB5F5), (0x18C6B3, 0x2F6BFF), (0xF5A524, 0xF0445A), (0xDADDF0, 0x8E94B8),
]
HIGH = 1.45


def rgb(c):
    return np.array([(c >> 16) & 255, (c >> 8) & 255, c & 255], float)


def scrim_cover():
    """1 - the light the three baked scrims let through, per cell (Scrims.kt): left (to 75% of the width), bottom 45%, top 120 dp."""
    def alpha(name):
        return np.asarray(Image.open(os.path.join(RES, "drawable-nodpi", name)).convert("RGBA"))[..., 3].astype(float) / 255
    left_ramp, bottom_ramp, top_ramp = alpha("scrim_left.webp").mean(0), alpha("scrim_bottom.webp").mean(1), alpha("scrim_top.webp").mean(1)
    # The least scrim over each cell: sample its edges, not its centre.
    x = np.linspace(0, 1, W, endpoint=False)
    y = np.linspace(0, 1, H, endpoint=False)
    x_far, y_far = x + 1 / W, y + 1 / H
    left = np.minimum(np.interp(x, np.linspace(0, 1, left_ramp.size), left_ramp), np.interp(x_far, np.linspace(0, 1, left_ramp.size), left_ramp))
    left[x_far > 0.75] = np.minimum(left[x_far > 0.75], 0)
    bottom = np.zeros(H)
    m = y > 0.55
    bottom[m] = np.interp((y[m] - 0.55) / 0.45, np.linspace(0, 1, bottom_ramp.size), bottom_ramp)
    top = np.zeros(H)
    m = y_far < 120 / 540
    top[m] = np.interp(y_far[m] / (120 / 540), np.linspace(0, 1, top_ramp.size), top_ramp)
    return 1 - (1 - left[None, :]) * (1 - bottom[:, None]) * (1 - top[:, None])


def orbit(palette):
    video = os.path.join(RES, "raw", f"orbit_{palette}.mp4")
    raw = subprocess.run(
        ["ffmpeg", "-loglevel", "error", "-i", video, "-vf", f"scale={W}:{H}:flags=area", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"],
        check=True, capture_output=True,
    ).stdout
    frames = np.frombuffer(raw, np.uint8).reshape(-1, H, W, 3)
    brightest = frames.max(0).astype(float)
    # Each cell's neighbourhood in the video, so a rod between two samples is not missed.
    padded = np.pad(brightest, ((1, 1), (1, 1), (0, 0)), mode="edge")
    brightest = np.max([padded[1 + dy:1 + dy + H, 1 + dx:1 + dx + W] for dy in (-1, 0, 1) for dx in (-1, 0, 1)], axis=0)
    xs = np.clip(((np.arange(W) + 0.5) / W / ZOOM * W).astype(int), 0, W - 1)
    ys = np.clip(((((np.arange(H) + 0.5) / H) - 0.5) / ZOOM + 0.5) * H, 0, H - 1).astype(int)
    return brightest[ys][:, xs]


def formula(kind):
    sx = (np.arange(W * SUB) + 0.5) / (W * SUB)
    sy = (np.arange(H * SUB) + 0.5) / (H * SUB)
    px, py = np.meshgrid(sx * 1920, sy * 1080)
    best = np.zeros((H * SUB, W * SUB, 3))
    for start, end in ACCENTS:
        a, b = rgb(start), rgb(end)
        out = np.zeros((H * SUB, W * SUB, 3))  # over black, as drawRect(c.background) does

        def over(color, alpha):
            nonlocal out
            out = out * (1 - alpha[..., None]) + color * alpha[..., None]

        if kind == "aurora":
            for color, alpha, x, y, radius in [(a, 0.36, 0.95, -0.08, 0.48), (b, 0.34, 0.08, 1.08, 0.55), (b, 0.12, 0.62, 0.55, 0.36)]:
                d = np.hypot(px - 1920 * x, py - 1080 * y) / (1920 * radius)
                over(color, min(alpha * HIGH, 1) * np.clip(1 - d, 0, 1))
        else:
            # From the top-right corner to the bottom-left: stops 0 / 0.4 / 0.85, the last transparent.
            dx, dy = -1920.0, 1080.0
            t = np.clip(((px - 1920) * dx + py * dy) / (dx * dx + dy * dy), 0, 1)
            a0, a1 = min(0.22 * HIGH, 1), min(0.10 * HIGH, 1)
            first = t <= 0.4
            f = np.where(first, t / 0.4, np.clip((t - 0.4) / 0.45, 0, 1))
            color = np.where(first[..., None], a + (b - a) * f[..., None], b)
            alpha = np.where(first, a0 + (a1 - a0) * f, a1 * (1 - f))
            over(color, alpha)
        best = np.maximum(best, out)
    return best.reshape(H, SUB, W, SUB, 3).max(axis=(1, 3))


def main():
    os.makedirs(OUT, exist_ok=True)
    cover = scrim_cover()[..., None]
    sources = {"graphite": lambda: orbit("graphite"), "indigo": lambda: orbit("indigo"), "aurora": lambda: formula("aurora"), "gradient": lambda: formula("gradient")}
    for name, make in sources.items():
        cells = np.ceil(make() * (1 - cover)).clip(0, 255).astype(np.uint8)
        Image.fromarray(cells, "RGB").save(os.path.join(OUT, f"{name}.png"), optimize=True)
        print(name, "brightest cell", cells.max())


if __name__ == "__main__":
    sys.exit(main())
