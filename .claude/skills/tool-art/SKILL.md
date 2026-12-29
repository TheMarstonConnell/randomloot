---
name: tool-art
description: Draw or change the 16x16 tool sprites (pickaxe, axe, shovel, sword) and add new tool looks or themed sets. Use whenever a task creates, recolors, fixes or reviews a tool texture in textures/item/, even for a one-pixel change. Holds the art rules, a checker for crooked handles and lopsided shapes, and the steps before showing a sprite.
---

# Tool art

Every rule here comes from a sprite that was sent back. Get them right before showing anything.

## Before you draw

1. **Look at the existing sprites first.** Preview the closest originals, enlarged, with `check.py --preview`.
2. **Start from an existing sprite and edit it.** Never invent a silhouette: it looks wonky next to the hand-drawn ones.

   | Tool | Vanilla shapes | Thick, outlined handles |
   |---|---|---|
   | Pickaxe | `pickaxe19`, `pickaxe9` | `pickaxe24`, `pickaxe27` |
   | Axe | `axe15`, `axe2` | `axe20`, `axe23` |
   | Shovel | `shovel10` | `shovel14`, `shovel17` |
   | Sword | `sword3` | `sword55` |

3. **Decide what each tool is, in a few words**, such as "ribbon bow axe" or "poker chip shovel". If the theme name could mean several things, ask the user which before drawing.

## Shape

- **Tool first, theme second.** It must read as its tool at inventory size. Reshape the theme into the working part (a heart as the shovel blade, a bow as a double axe head); don't stick a symbol on top of a normal tool.
- **Keep a symbol's real anatomy.** A club's lobes meet at its stem, so the stem is the handle. A spade's tail widens to a flat foot. A stretched or warped symbol stops being recognizable.
- **One idea per tool.** A blade, a face and a star on one sword is confusing. Leave out faces unless the face is the whole head.
- **Clean silhouette.** One dark outline all the way round, in a dark shade of the theme's color. No thick gold borders, no stray pixels, no bits poking out behind the head.
- **Same roundness and thickness throughout.** Matching parts match: three lobes are three equal lobes. Tapers run in one smooth line, never fat then suddenly thin.
- **Round soft shapes, keep working points.** Soften square corners, but leave shovel tips and blade points sharp.

## Handles

- **One straight diagonal, one width, from end to end.** The left edge moves exactly one pixel per row. A sideways jump, or a head covering half the width, looks crooked.
- **Touch the head with no gap.** By default the handle stops under the head. If it shows through instead, it runs in front at full width, all the way to the top.
- **Shade along the length:** lighter on the upper left, darker on the lower right. Thin handles are dark, light, darkest across. No checkering on smooth handles.
- **One handle style per set:** same thickness, material and finish, with colors that suit the theme.

## Each tool

- **Pickaxe:** two matching arms that meet at the handle. No drooping ends.
- **Axe:** the head sits at the **top** of the handle, never at its middle, with a long bare handle below. After any change to the head, check this again.
- **Shovel:** the head is centered on the handle's line, and the handle **ends in a flared grip** like `shovel10`. On thick handles the grip widens about one pixel each side into a blunt end like `shovel17`, with no hooks or points. `shovel18` is the one exception: it is an eighth note, and the user picked its flag as the grip.
- **Sword:** both guard arms are the same length and thickness. Outline the guard as well as the blade. The grip is long and thick enough to see, not squeezed between guard and pommel.

## Color and texture

- **Recolor shade for shade.** Map every shade of the original to its own new shade, in the same light-to-dark order. Merging shades makes it patchy; swapping them flips the light.
- **Keep the outline when you recolor**, and give one to any part of the base that lacks it (`sword6`'s guard has none).
- **Light comes from the top left.**
- **Texture is subtle:** two or three close shades. No loud stripes or noise.
- **Patterns run straight.** Piano keys drawn across a diagonal blade came back as "confusing". Run them along the blade, or keep them square to the pixel grid as on `axe24`.
- **Things obey gravity.** Snow rests on upper surfaces, with at most one small drip. It does not cling to sides or undersides.

## Changing a sprite

- **Change only what was asked.** Keep every part the user said they like exactly as it is.
- **Fix the same fault everywhere.** If one handle is crooked, check every tool in the set, and the other new sets.
- **When fixing one thing, look for what it moved.** Raising a head can hide the handle; thickening a handle can cover the head.
- **If an idea is rejected twice, stop redrawing it.** Ask what the user pictures, with two to four different directions.
- **Work in the scratchpad** and copy finished sprites in. After running a drawing script, use `git status` to confirm only the sprites you meant to change did.

## Before you show it

1. Run the checker with a preview, putting the closest original beside the new sprites:

   ```bash
   python3 .claude/skills/tool-art/check.py --preview <scratchpad>/preview.png shovel10 shovel17
   ```

2. Fix every `FAIL` on a sprite you made. A `look` is for you to judge: an upright face trips it on purpose, a head that is one pixel off is a real fault. `shovel1` is an old original without a grip, so leave it.
3. **Open the preview and look at both sizes.** Name each tool from its shape alone, then go through the sections above. The checker can't see shading, gravity, roundness, axe head height or whether the idea reads.
4. If anything looks off, fix it now. Don't show it with a note saying which part is weak.
5. Show the user the preview, large and at inventory size, with the whole set together.

For a new look, the wiring steps are in `claude.md` under "Adding a tool look".
