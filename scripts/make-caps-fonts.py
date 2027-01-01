#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""The capitals of the theme Tactical: Barlow Condensed SemiBold and Bold whose small letters are drawn as capitals.

The text itself stays as it is written, for a screen reader, a translation and the tests. In a copy of each font the
character map takes a small letter to its capital, and the outlines nothing uses any more are emptied.
Run: python3 scripts/make-caps-fonts.py (Python's own library only)
"""
import struct
from pathlib import Path

FONTS = Path(__file__).parent.parent / "app/src/main/res/font"


def read_cmap(table):
    """Character -> glyph, from the Windows Unicode map (3, 1), format 4."""
    for i in range(struct.unpack(">H", table[2:4])[0]):
        platform, encoding, at = struct.unpack(">HHI", table[4 + 8 * i:12 + 8 * i])
        if (platform, encoding) == (3, 1):
            break
    assert struct.unpack(">H", table[at:at + 2])[0] == 4
    n = struct.unpack(">H", table[at + 6:at + 8])[0] // 2
    words = lambda start, kind: struct.unpack(f">{n}{kind}", table[start:start + 2 * n])
    ends, starts = words(at + 14, "H"), words(at + 16 + 2 * n, "H")
    deltas, offsets_at = words(at + 16 + 4 * n, "h"), at + 16 + 6 * n
    found = {}
    for i, offset in enumerate(words(offsets_at, "H")):
        for char in range(starts[i], min(ends[i], 0xFFFE) + 1):
            glyph = char
            if offset:
                where = offsets_at + 2 * i + offset + 2 * (char - starts[i])
                glyph = struct.unpack(">H", table[where:where + 2])[0]
            if glyph or not offset:
                found[char] = (glyph + deltas[i]) & 0xFFFF
    return {char: glyph for char, glyph in found.items() if glyph}


def write_cmap(mapping):
    """One format 4 map: a segment for each run of characters whose glyphs run too."""
    runs = []
    for char, glyph in sorted(mapping.items()):
        if runs and char == runs[-1][1] + 1 and glyph - char == runs[-1][2]:
            runs[-1][1] = char
        else:
            runs.append([char, char, glyph - char])
    runs.append([0xFFFF, 0xFFFF, 1])
    n = len(runs)
    power = 1 << (n.bit_length() - 1)
    words = lambda values: struct.pack(f">{n}H", *(v & 0xFFFF for v in values))
    body = (struct.pack(">HHHH", 2 * n, 2 * power, power.bit_length() - 1, 2 * (n - power))
            + words(r[1] for r in runs) + b"\0\0" + words(r[0] for r in runs) + words(r[2] for r in runs) + words([0] * n))
    return struct.pack(">HHHHIHHI", 0, 2, 0, 3, 20, 3, 1, 20) + struct.pack(">HHH", 4, len(body) + 6, 0) + body


def parts(outline):
    """The glyphs a composite one is made of."""
    if not outline or struct.unpack(">h", outline[:2])[0] >= 0:
        return []
    found, at, more = [], 10, True
    while more:
        flags, glyph = struct.unpack(">HH", outline[at:at + 4])
        found.append(glyph)
        at += 4 + (4 if flags & 1 else 2) + (2 if flags & 8 else 4 if flags & 0x40 else 8 if flags & 0x80 else 0)
        more = flags & 0x20
    return found


def capitals(font):
    tables = {}
    for i in range(struct.unpack(">H", font[4:6])[0]):
        tag, _, at, size = struct.unpack(">4sIII", font[12 + 16 * i:28 + 16 * i])
        tables[tag] = font[at:at + size]
    was = read_cmap(tables[b"cmap"])
    capital = lambda char: ord(chr(char).upper()) if len(chr(char).upper()) == 1 else char
    now = {char: was.get(capital(char), glyph) for char, glyph in was.items()}
    tables[b"cmap"] = write_cmap(now)

    long = struct.unpack(">h", tables[b"head"][50:52])[0]
    count = len(tables[b"loca"]) // (4 if long else 2)
    loca = struct.unpack(f">{count}{'I' if long else 'H'}", tables[b"loca"])
    loca = loca if long else [2 * at for at in loca]
    outlines = [tables[b"glyf"][a:b] for a, b in zip(loca, loca[1:])]
    gone, seen = set(was.values()) - set(now.values()), set()
    kept = set(range(len(outlines))) - gone
    while kept - seen:
        glyph = (kept - seen).pop()
        seen.add(glyph)
        kept.update(parts(outlines[glyph]))
    outlines = [outline if i in kept else b"" for i, outline in enumerate(outlines)]
    at, places = 0, []
    for outline in outlines + [b""]:
        places.append(at)
        at += len(outline)
    tables[b"glyf"] = b"".join(outlines)
    tables[b"loca"] = struct.pack(f">{count}{'I' if long else 'H'}", *(places if long else [p // 2 for p in places]))

    total = lambda data: sum(struct.unpack(f">{(len(data) + 3) // 4}I", data + b"\0" * (-len(data) % 4))) & 0xFFFFFFFF
    tables[b"head"] = tables[b"head"][:8] + b"\0\0\0\0" + tables[b"head"][12:]
    out, at, body = font[:12], 12 + 16 * len(tables), b""
    for tag, data in sorted(tables.items()):
        out += struct.pack(">4sIII", tag, total(data), at + len(body), len(data))
        body += data + b"\0" * (-len(data) % 4)
    whole = out + body
    head = whole.index(tables[b"head"])
    return whole[:head + 8] + struct.pack(">I", (0xB1B0AFBA - total(whole)) & 0xFFFFFFFF) + whole[head + 12:], was, now


for weight in ("semibold", "bold"):
    made, was, now = capitals((FONTS / f"barlow_condensed_{weight}.ttf").read_bytes())
    assert now[ord("ç")] == was[ord("Ç")] and now[ord("1")] == was[ord("1")]
    (FONTS / f"barlow_condensed_{weight}_caps.ttf").write_bytes(made)
    print(weight, len(made), "bytes")
