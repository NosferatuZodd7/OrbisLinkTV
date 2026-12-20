#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Makes the QR codes of the known payloads' official pages, for the Payloads page's "View on phone".

- One drawable-nodpi/payload_qr_<owner>_<repo>.png per non-empty source in PayloadLayout.kt's list of known payloads
  (named-only entries, such as jailbreaks, have none and get no QR). A source must be a project page,
  https://github.com/<owner>/<repo>, never a download or a file: anything else stops the script.
- As the PC tip's QR (make-promo-assets.py): byte mode, error correction M, version 4 (33 modules) for all, so every QR
  shows at the same module size; one pixel per module, drawn unfiltered by the app. Unlike it, the 4-module quiet zone
  is opaque white in the image, so the light ground never depends on the theme. Same output on every run.
- segno (pip install --user segno) is a tool for this script only; the QRs are never made at run time.
  PayloadQrTest decodes every PNG and checks it is its page.

Run from the repository root: python3 scripts/make-payload-qrs.py
"""
import re

import segno

LAYOUT = "remoteplay/src/main/java/io/github/nosferatuzodd7/orbislinktv/remoteplay/payloads/PayloadLayout.kt"
OUT = "app/src/main/res/drawable-nodpi/"
PAGE = re.compile(r"https://github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)")

sources = sorted(set(re.findall(r'"(https?://[^"]*)"', open(LAYOUT).read().split("val KNOWN = listOf(")[1])))
for url in sources:
    page = PAGE.fullmatch(url)
    assert page, f"not a project page: {url}"
    name = "payload_qr_" + re.sub(r"[^a-z0-9]", "_", f"{page[1]}_{page[2]}".lower())
    qr = segno.make_qr(url, error="m", version=4, mode="byte", boost_error=False)
    qr.save(OUT + name + ".png", kind="png", scale=1, border=4, dark="#000000", light="#ffffff")
    print(f"{name}.png: {url}")
