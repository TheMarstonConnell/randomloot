# Making Traits

Every trait is a JSON file, the mod's own included. A datapack can add traits, change or remove the mod's, and set how often each one rolls. `/reload` picks up changes, and the server sends its traits to every player.

The mod's own files are the best examples: [`data/randomloot/randomloot/trait/`](common/src/main/resources/data/randomloot/randomloot/trait).

- [A first trait](#a-first-trait)
- [Changing the mod's traits](#changing-the-mods-traits)
- [Weights](#weights)
- [The definition](#the-definition)
- [Effects](#effects)
- [When something is wrong](#when-something-is-wrong)

## A first trait

`data/mypack/randomloot/trait/frostbite.json`:

```json
{
  "name": "Frostbite",
  "color": "aqua",
  "description": "{chance:percent}% chance to slow the target for {seconds} seconds.",
  "fits": ["#weapons"],
  "levels": { "max": 3 },
  "effects": [
    {
      "type": "apply_effect",
      "on": "hit",
      "chance": { "base": 0.25, "per_level": 0.25 },
      "effect": "minecraft:slowness",
      "seconds": 3,
      "amplifier": 1
    }
  ]
}
```

The trait is called `mypack:frostbite`. Cases can roll it straight away, and `/randomloot trait add mypack:frostbite` puts it on the gear in your hand.

To let players craft it, add a smithing recipe at `data/mypack/recipe/trait_frostbite.json`:

```json
{
  "type": "randomloot:trait_change",
  "item": { "id": "minecraft:blue_ice", "count": 4 },
  "trait": "mypack:frostbite"
}
```

## Changing the mod's traits

Put a file at `data/randomloot/randomloot/trait/<trait>.json` in your pack. It replaces the mod's file completely, so start from a copy of it. The file names are in the mod's folder linked above. Some differ from the name in game: Healing is `regeneration`, for example.

Gear that already has the trait follows the new definition and keeps its level.

If you change a built-in trait's name or description, players see your text instead of the mod's translation. Traits from other namespaces can be translated with the keys `modifier.<namespace>.<trait>.name` and `.description`.

To remove a trait, hide its file with a filter in your `pack.mcmeta`:

```json
"filter": { "block": [{ "namespace": "randomloot", "path": "randomloot/trait/explode.json" }] }
```

The config file's `<trait>_enabled` toggles still work, for the mod's own traits only.

## Weights

Gear picks a random trait from those that fit it. Each is as likely as its weight compared with the others, and the default weight is 10. A trait of weight 0 never rolls but can still be crafted.

Set the weight in a trait's own file with `"weight"`, or for any number of traits at once in `data/randomloot/randomloot/trait_weights.json`:

```json
{
  "veiny": 2,
  "explode": 0,
  "mypack:frostbite": 30
}
```

If several packs have this file, their entries are combined. Where two name the same trait, the higher pack wins.

## The definition

| Field | Required | What it is |
|---|---|---|
| `name` | yes | The name shown on gear. Levels add a numeral: Frostbite, Frostbite II. |
| `description` | yes | The text shown with Control held. See [placeholders](#placeholders). |
| `fits` | yes | A list of gear: `pickaxe`, `axe`, `shovel`, `sword`, `helmet`, `chestplate`, `leggings`, `boots`, or a group: `#weapons` (sword, axe), `#mining_tools` (pickaxe, axe, shovel), `#hand_held`, `#armor`, `#any`. |
| `effects` | yes | What the trait does. See [effects](#effects). |
| `color` | | A chat colour, such as `dark_red`. Default `white`. |
| `levels` | | `{ "min": 1, "max": 3 }`. `min` is 1 if left out. `max` can be up to 1000. Without `levels`, the trait has one level. |
| `maxed_name` | | A name used only at the top level. |
| `excludes` | | Traits that cannot share gear with this one. It works both ways. |
| `found_in` | | Where gear has to come from to take the trait. See below. |
| `weight` | | How likely the trait is to roll. Default 10. |
| `named_after_forger` | | `true` puts the name of the world's forger in front. |
| `wiki_groups` | | Used for the mod's own docs. Packs can leave it out, except that two traits in the `users` group never share gear. |

### Numbers that grow with the level

Wherever a table below marks a field with ↑, you can write:

- `5`: the same at every level
- `{ "base": 5, "per_level": 2 }`: 5, 7, 9, …
- `[5, 8, 20]`: one value for each level, the last one repeating

### Placeholders

`{seconds}` in a description shows the number from the trait's effects, at the gear's level. With several effects, the first one that has the field is used; `{1.seconds}` asks the second effect, counting from 0.

| Write | To show |
|---|---|
| `{share}` | `0.25` |
| `{share:percent}` | `25` (add your own %) |
| `{chance:percent.1}` | `0.5`, a percentage with one decimal |
| `{distance:.1}` | `8.0`, always one decimal |
| `{tier:roman}` | `II` |

`apply_effect` and `remove_effect` also offer `{effect}`, the potion effect's name, and `apply_effect` offers `{tier}`, its strength starting at 1.

### `found_in`

```json
"found_in": {
  "description": "Hot biomes or the Nether",
  "any_of": [
    { "min_temperature": 1.0 },
    { "dimension": "minecraft:the_nether" }
  ]
}
```

One entry of `any_of` has to match, and an entry matches when all its fields do: `biome_contains` (part of the biome's id), `min_temperature`, `max_temperature` and `dimension`.

## Effects

A trait can have any number of effects. Each has a `type`, and types are written without a namespace.

### General effects

These answer whichever event you choose, and all take the fields in the second table.

| Type | What it does | Its fields |
|---|---|---|
| `apply_effect` | Gives a potion effect. | `effect`, `seconds` ↑, `amplifier` ↑ (0), `ambient` (false), `particles` (false), `only_if_absent` (false) |
| `remove_effect` | Takes a potion effect away. | `effect` |
| `ignite` | Sets on fire. | `seconds` ↑ |
| `bonus_damage` | Deals extra damage to the target or nearby monsters. | `share` ↑ of the weapon's damage (only on `hit` and `kill`), `amount` ↑, or both |
| `heal` | Restores health. | `share` ↑ of the weapon's damage (only on `hit` and `kill`), `amount` ↑, or both |
| `knockback` | Throws back. | `strength` ↑, `lift` ↑ (0.3) |
| `drain_food` | Uses up hunger. | `points` ↑ (1) |
| `damage_item` | Costs the gear durability. On `hit` and `kill` it needs `"target": "holder"`. | `points` ↑ (1) |
| `particles` | Shows particles. | `particle`, such as `{ "type": "minecraft:crit" }` |
| `play_sound` | Plays a sound. | `sound`, `volume` ↑ (1), `pitch` ↑ (1) |
| `summon` | Spawns a mob. | `entity` |
| `run_function` | Runs an `.mcfunction`, as and at the target. | `function` |

| Field | What it is |
|---|---|
| `on` | Required. When it happens: `hit`, `kill`, `block_break`, `hold` (every tick while held or worn), `hurt` (armor only, when the wearer takes damage). Can be a list. |
| `target` | Whom it happens to: `holder`, `target` (whoever was hit or killed, or hurt the wearer) or `nearby_monsters`. The default is `target` for hits and kills, and otherwise `holder`. |
| `radius` ↑ | How far `nearby_monsters` reaches, in blocks. |
| `chance` ↑ | From 0 to 1. Default 1. |
| `interval` ↑ | With `hold`: seconds between runs. The default is every tick, so set this for anything heavy. |
| `when` | `always`, `in_rain` or `underwater`. |
| `target_type` | Entity ids or `#tags`: only when the other entity is one of these. |
| `requirements` | Any vanilla [loot condition](https://minecraft.wiki/w/Predicate). `this` is the holder and `target_entity` is the other entity. |

`requirements` uses the same format as a loot table's `condition`. This one only lets skeletons through:

```json
"requirements": {
  "type": "minecraft:entity_properties",
  "entity": "target_entity",
  "predicate": { "minecraft:entity_type": "#minecraft:skeletons" }
}
```

An effect never sets itself off again. If armor hurts an attacker whose armor does the same, each strikes once.

### Special effects

These come with their own event.

| Type | What it does | Its fields |
|---|---|---|
| **On a hit** | | |
| `combo` | Bonus damage for hits in quick succession. | `share` ↑, `seconds` (2) |
| `crowd_bonus` | Bonus damage for each nearby mob of the same kind. | `per_mob` ↑, `max` ↑ (0.5), `radius` (10) |
| `execute` | Kills mobs below a share of their health. | `below` ↑ |
| `first_strike` | Bonus damage to targets at full health. | `share` ↑ |
| `fluctuating_damage` | Bonus damage that keeps changing. | `max` (0.5), `seconds` (5) |
| `lightning` | Charges up, then strikes with lightning. | `seconds` (10) |
| `low_health_bonus` | Bonus damage as the holder's health drops. | `scale` ↑ |
| `most_killed_bonus` | Bonus damage to the kind of mob the weapon has killed most. | `share` ↑ |
| `owner_bonus` | Damage and mining speed for the gear's first owner. | `damage` ↑ (0), `speed` ↑ (0) |
| `slam` | Slams the target into the ground. | |
| **When a block breaks** | | |
| `block_experience` | Gives experience every few blocks. | `blocks` (10), `experience` (3) |
| `explode` | Explodes where the block was. | `power` (4) |
| `fell_tree` | Breaks connected blocks. | `blocks` (`#minecraft:logs`), `max` (64) |
| `find_loot` | Has a chance to drop loot from a table. | `chance` ↑, `blocks`, `loot_table` |
| `mine_area` | Mines a flat square while crouching. | `radius` (1, which is 3x3) |
| `mine_vein` | Mines connected blocks of the same kind while crouching. | `reach` (5) |
| `pull_drops` | Brings the drops to the player. | |
| `smelt_drops` | Smelts the drops. | |
| **On a right-click** | | |
| `light_fire` | Lights a fire while crouching. | `cost` (2) |
| `place_block` | Places a block while crouching. | `block`, `wall_block`, `cost` (1) |
| `teleport` | Teleports where the player looks. | `distance` ↑, `cost` (10) |
| `throw_fireball` | Throws a fireball. | `power` (1), `cost` (20) |
| **While held or worn** | | |
| `bone_meal` | Grows nearby plants. | `seconds` ↑, `radius` (5), `blocks` (`#randomloot:naturalist_targets`) |
| `extend_effects` | Makes good potion effects last longer. | `multiplier` ↑ |
| `freeze_water` | Freezes water underfoot. | `radius` ↑ |
| `highlight_blocks` | Makes blocks glow through walls. | `blocks`, `except` |
| `pull_items` | Pulls in nearby items. | `radius` ↑ |
| `self_repair` | Has a chance each tick to repair the gear. | `chance` ↑, `whispers` (false) |
| `well_fed` | Better with a full hunger bar. | `share` ↑ |
| **When the wearer is hurt** (armor) | | |
| `reduce_damage` | Takes a share off the damage. | `share` ↑, `chance` ↑ (1), `damage_type` (a `#tag`), `sound` |
| `reflect_damage` | Sends a share back at the attacker. | `share` ↑ |
| **Always** | | |
| `stat_boost` | Raises mining speed. | `share` ↑ |
| `unbreaking` | Has a chance to spend no durability. | `chance` ↑ |
| `wear_bonus` | Grows as durability drops. | `damage` ↑ (0), `speed` ↑ (0) |

A share is a fraction: `0.25` is 25%. A `cost` is in durability points. `blocks` and `except` take one block id or `#tag`, or a list of them.

A few special effects remember something on the gear, such as Combo's timer. Two that use the same storage cannot be in one trait, and the log says so.

## When something is wrong

A file with a mistake is skipped, and the server log names the file, the pack and the field, for example `effects[0].seconds is missing`. Everything else still loads. If the broken file replaces one of the mod's traits, the mod's own version stays in play.

Some mistakes only show in game:

- A `run_function` that names a missing function does nothing.
- `requirements` that ask about an entity other than `this` or `target_entity` never pass.
- An effect whose event the gear never sees does nothing, such as `hurt` on a sword.
