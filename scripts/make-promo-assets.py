#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Makes the assets of the Consoles billboard's tip about OrbisLink for PC (docs/design.md, "OrbisLink for PC").

- promo_pc_qr.png: the QR code of the PC app's releases page, one pixel per module, black modules on transparent
  with the 4-module quiet zone; the app draws it on a light tile, scaled up unfiltered. Byte mode, error correction
  M, version 4 (33 modules), all fixed (segno picks the mask the same way each run), so the output is the same on
  every run. segno (pip install --user segno) is a tool for this script only, never an app dependency; the QR is
  never made at run time.
- orbislink_pc_mark.png, the PC app's mark: branding/logo/orbislink-logo-512.png, copied unchanged (the logo's
  single source; never a resized copy, and never the PC checkout's own icon, which may be an older logo).
- With the path of an OrbisLink (PC) checkout: promo_pc_screenshot.webp, its docs/images/01-queue.png (made by its
  scripts/screenshots.sh with a fake console) as lossy WebP. Nothing is taken from its docs/images/real/.

Run from the repository root: python3 scripts/make-promo-assets.py [path/to/OrbisLink]
"""
import shutil
import sys

import segno
from PIL import Image

URL = "https://github.com/NosferatuZodd7/OrbisLink/releases"
VERSION = 4
QUIET = 4  # PromoAssetsTest checks the size: 4 * VERSION + 17 modules and the quiet zone on each side
OUT = "app/src/main/res/drawable-nodpi/"

qr = segno.make_qr(URL, error="m", version=VERSION, mode="byte", boost_error=False)
qr.save(OUT + "promo_pc_qr.png", kind="png", scale=1, border=QUIET, dark="#000000", light=None)
print(f"promo_pc_qr.png: version {qr.version}, {qr.error}, {qr.symbol_size(scale=1, border=QUIET)} px")

shutil.copyfile("branding/logo/orbislink-logo-512.png", OUT + "orbislink_pc_mark.png")  # PromoAssetsTest checks the copy
print("orbislink_pc_mark.png")

if len(sys.argv) > 1:
    pc = sys.argv[1].rstrip("/")
    Image.open(f"{pc}/docs/images/01-queue.png").convert("RGB").save(OUT + "promo_pc_screenshot.webp", "WEBP", quality=88, method=6)
    print("promo_pc_screenshot.webp")
