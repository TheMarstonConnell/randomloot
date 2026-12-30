---
name: armor-art
description: Draw or change armor textures (the worn humanoid and humanoid_leggings sheets, and the helmet, chestplate, leggings and boots icons) and add new armor sets. Use whenever a task creates, recolors, fixes or reviews an armor texture, even for a one-pixel change or a change made through a gen_armor script. Holds the required 3D check with armor-viewer and what to show the user.
---

# Armor art

A flat armor sheet hides its faults: seams, holes and misplaced details only show once it is wrapped around a body. So **always check armor on the 3D model with [armor-viewer](https://github.com/TheMarstonConnell/armor-viewer), and always show the user those renders alongside the actual textures.**

## Set up the viewer

Clone it outside this repo, such as in the scratchpad. It needs Node.js 20 or later.

```bash
git clone --depth 1 https://github.com/TheMarstonConnell/armor-viewer.git <scratchpad>/armor-viewer
npm install --prefix <scratchpad>/armor-viewer
```

The first render downloads about 43 MB from `piston-data.mojang.com`.

## Check your work

1. After every change, draw the preview for each set you touched. Add the closest existing set to compare against.

   ```bash
   python3 .claude/skills/armor-art/preview.py --viewer <scratchpad>/armor-viewer --out <scratchpad>/armor.png 18 19
   ```

   Each row is one set: worn from four angles, then the two raw sheets, then the four icons.

2. **Open the preview and look at it.** Check for:
   - holes or stray pixels, where Steve's skin or clothes show through by accident
   - patterns that break at a seam, or don't line up between front, side and back
   - details that land in the wrong place, or are stretched or upside down
   - leggings that don't meet the boots or chestplate
   - icons that don't match the worn armor in color or design
3. For a closer look, run the viewer directly. Its README lists the poses, views and `--zoom`.

   ```bash
   node <scratchpad>/armor-viewer/dist/src/cli.js --top <humanoid sheet> --bottom <humanoid_leggings sheet> --view top --zoom 2 --output <scratchpad>/close.png
   ```

4. Fix what you find and draw the preview again.

## Show the user

- **Show the preview image itself**, every time you present armor art, including after each round of changes. Describing it or giving only a file path is not enough.
- Never show only the renders or only the raw textures. The user compares the two to find bad pixels.
- If the viewer won't run, say so and why, and show the raw textures. Don't call the armor checked.
