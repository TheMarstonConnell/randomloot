#!/usr/bin/env python3
"""Draw armor sets worn by Steve beside their raw textures, one row per set.

  python3 .claude/skills/armor-art/preview.py --viewer <armor-viewer folder> --out preview.png 18 19

Needs Pillow, Node.js 20+ and a built https://github.com/TheMarstonConnell/armor-viewer.
"""
import argparse
import subprocess
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[3]
TEXTURES = ROOT / "common/src/main/resources/assets/randomloot/textures"
# Front and back, then mid-stride from each side to show the inner legs and arms.
SHOTS = [("stand", "front-left"), ("stand", "back-right"), ("walk", "front-right"), ("walk", "back-left")]
PIECES = ["helmet", "chestplate", "leggings", "boots"]
SHOT = (384, 512)
SHEET = (512, 256)
ICON = 128
GAP = 16
LABEL = 20
BACKDROP = (150, 150, 150, 255)


def textured(path, size):
    """The texture enlarged without smoothing, on a mid gray that shows transparent holes."""
    art = Image.open(path).convert("RGBA").resize(size, Image.Resampling.NEAREST)
    return Image.alpha_composite(Image.new("RGBA", size, BACKDROP), art)


def draw_set(number, cli, temp):
    top = TEXTURES / f"entity/equipment/humanoid/set{number}.png"
    bottom = TEXTURES / f"entity/equipment/humanoid_leggings/set{number}.png"
    width = len(SHOTS) * (SHOT[0] + GAP) + SHEET[0] + GAP + ICON
    row = Image.new("RGBA", (width, LABEL + 2 * SHEET[1] + GAP), "white")
    draw = ImageDraw.Draw(row)

    x = 0
    for pose, view in SHOTS:
        shot = Path(temp) / f"{number}-{pose}-{view}.png"
        subprocess.run(
            ["node", cli, "--top", top, "--bottom", bottom, "--pose", pose, "--view", view,
             "--background", "blue", "--size", f"{SHOT[0]}x{SHOT[1]}", "--output", shot],
            check=True, stdout=subprocess.DEVNULL)
        draw.text((x, 4), f"set {number}: {pose}, {view}", fill="black")
        row.paste(Image.open(shot).convert("RGBA"), (x, LABEL))
        x += SHOT[0] + GAP

    draw.text((x, 4), "humanoid (top), humanoid_leggings (bottom)", fill="black")
    row.paste(textured(top, SHEET), (x, LABEL))
    row.paste(textured(bottom, SHEET), (x, LABEL + SHEET[1] + GAP))
    x += SHEET[0] + GAP

    draw.text((x, 4), "icons", fill="black")
    for i, piece in enumerate(PIECES):
        icon = textured(TEXTURES / f"item/{piece}{number}.png", (ICON, ICON))
        row.paste(icon, (x, LABEL + i * (ICON + 4)))
    return row


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--viewer", type=Path, required=True, help="the armor-viewer folder")
    parser.add_argument("--out", type=Path, required=True, help="PNG to write")
    parser.add_argument("sets", type=int, nargs="+", help="set numbers, such as 18 19")
    args = parser.parse_args()

    cli = args.viewer / "dist/src/cli.js"
    if not cli.exists():
        parser.error(f"{cli} is missing: run npm install in the armor-viewer folder")
    with tempfile.TemporaryDirectory() as temp:
        rows = [draw_set(number, cli, temp) for number in args.sets]
    sheet = Image.new("RGBA", (rows[0].width, sum(r.height + GAP for r in rows) - GAP), "white")
    y = 0
    for row in rows:
        sheet.paste(row, (0, y))
        y += row.height + GAP
    sheet.save(args.out)


if __name__ == "__main__":
    main()
