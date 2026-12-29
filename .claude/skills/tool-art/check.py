#!/usr/bin/env python3
"""Measure tool sprites for the faults that are easy to miss by eye, and draw a preview.

  python3 .claude/skills/tool-art/check.py pickaxe27 axe23 shovel17 sword58
  python3 .claude/skills/tool-art/check.py --preview out.png pickaxe27 axe23 ...

Needs Pillow. Read-only apart from the preview. Exits 1 on a FAIL; a "look" is for you to judge.
"""
import argparse
import json
import re
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[3]
ASSETS = ROOT / "common/src/main/resources/assets/randomloot"
LOOT_UTILS = ROOT / "common/src/main/java/dev/marston/randomloot/loot/LootUtils.java"
# Rows where only the handle can be the leftmost thing: below the head, above any grip.
HANDLE_ROWS = {"pickaxe": range(9, 12), "axe": range(10, 13), "shovel": range(8, 11)}


# Marks something to judge by eye: an upright head such as shovel14's face trips it on purpose.
LOOK = "look:"


def pieces(px):
    """Groups of touching pixels, diagonals included."""
    left, found = set(px), 0
    while left:
        found += 1
        todo = [left.pop()]
        while todo:
            x, y = todo.pop()
            for near in [(x + a, y + b) for a in (-1, 0, 1) for b in (-1, 0, 1)]:
                if near in left:
                    left.remove(near)
                    todo.append(near)
    return found


def lopsided(px, axis):
    """Pixels with no partner when mirrored across the diagonal x + y = axis."""
    return sorted(p for p in px if (axis - p[1], axis - p[0]) not in px)


def check(name):
    kind, number = re.fullmatch(r"(pickaxe|axe|shovel|sword)(\d+)", name).groups()
    image = Image.open(ASSETS / f"textures/item/{name}.png").convert("RGBA")
    if image.size != (16, 16):
        return [f"is {image.size[0]}x{image.size[1]}, not 16x16"]
    alpha = {(x, y): image.getpixel((x, y))[3] for x in range(16) for y in range(16)}
    px = {p for p, a in alpha.items() if a}
    bad = []
    if set(alpha.values()) - {0, 255}:
        bad.append("has half-transparent pixels")
    if pieces(px) > 1:
        bad.append("has loose pixels, or a gap between the handle and head")

    if kind == "sword":
        # Swords sit on x + y = 15, so the guard and blade must mirror across it.
        odd = lopsided(px, 15)
        if len(odd) > 2:
            bad.append(f"is lopsided across the blade at {odd}")
    else:
        # The handle's left edge moves exactly one pixel per row.
        edges = {y: min((x for x in range(16) if (x, y) in px), default=None) for y in HANDLE_ROWS[kind]}
        if None in edges.values() or len({x + y for y, x in edges.items()}) > 1:
            bad.append(f"handle is crooked: left edge by row is {edges}")
        else:
            row = HANDLE_ROWS[kind][-1]
            left = right = edges[row]
            while (right + 1, row) in px:
                right += 1
            axis = (left + right) // 2 + row
            across = lambda u: [x + y - axis for x, y in px if x - y == u]
            if kind == "shovel":
                head = {p for p in px if p[0] - p[1] >= 2}
                odd = lopsided(head, axis)
                if len(odd) > 5:
                    bad.append(f"{LOOK} head does not mirror across the handle at {odd}")
                # Only what touches the handle's line: a note's flag beside the shaft is not the shaft.
                beside, shaft = set(map(abs, across(-3) + across(-4))), 0
                while shaft + 1 in beside:
                    shaft += 1
                grip = max(map(abs, sum((across(u) for u in range(-15, -8)), [])))
                if grip <= shaft:
                    bad.append("handle has no flared grip at the bottom")

    entries = json.loads((ASSETS / "items/tool.json").read_text())["model"]["entries"]
    model = f"randomloot:item/tools/{kind}/{number}"
    if not (ASSETS / f"models/item/tools/{kind}/{number}.json").exists():
        bad.append("has no item model")
    if model not in {e["model"]["model"] for e in entries}:
        bad.append("is not in items/tool.json: run gen.py")
    count = int(re.search(rf"case {kind.upper()} -> (\d+);", LOOT_UTILS.read_text()).group(1))
    if int(number) > count:
        bad.append(f"is past LootUtils.textureCount ({count}), so it can never appear")
    return bad


def preview(names, out):
    """Large sprites above the same sprites near inventory size."""
    big, small = 14, 3
    sheet = Image.new("RGB", (18 * big * len(names), 18 * (big + small)), (139, 139, 139))
    for i, name in enumerate(names):
        sprite = Image.open(ASSETS / f"textures/item/{name}.png").convert("RGBA")
        for scale, top in ((big, 0), (small, 18 * big)):
            scaled = sprite.resize((16 * scale, 16 * scale), Image.Resampling.NEAREST)
            sheet.paste(scaled, (18 * big * i + scale, top + scale), scaled)
    sheet.save(out)


parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
parser.add_argument("names", nargs="+", help="sprites such as axe23")
parser.add_argument("--preview", help="write a PNG of the sprites here")
args = parser.parse_args()
if args.preview:
    preview(args.names, args.preview)
failed = False
for sprite_name in args.names:
    faults = check(sprite_name)
    failing = any(not fault.startswith(LOOK) for fault in faults)
    failed |= failing
    print(f"{'FAIL' if failing else 'look' if faults else 'ok  '} {sprite_name}")
    for fault in faults:
        print(f"       {fault}")
sys.exit(failed)
