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
| `wiki_groups` | | Used for the mod's own docs. Packs can leave it out. |

### Numbers that grow with the level

Wherever a table below marks a field with ↑, you can write:

- `5`: the same at every level
- `{ "base": 5, "per_level": 2 }`: 5, 7, 9, …
- `[5, 8, 20]`: one value for each level, the last one repeating

### Placeholders

`{seconds}` in a description shows the number from the trait's effects, at the gear's level. With several effects, the first one that sets the field is used; `{1.seconds}` asks the second effect, counting from 0.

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

Most effects can happen on any event. Say when with `on`, to whom with `target`, and add any conditions. The ones marked with a default event need no `on`: they do what the mod's own traits do unless you change it.

This one strikes everyone near the wearer with lightning when they are hurt at night:

```json
{
  "type": "lightning",
  "on": "hurt",
  "target": "nearby_entities",
  "radius": 6,
  "when": "night",
  "seconds": 5
}
```

### When it happens

| `on` | When |
|---|---|
| `hit` | A melee hit lands. |
| `kill` | The gear gets a kill. |
| `block_break` | The gear breaks a block. |
| `use` | Right-click, whatever it is aimed at. |
| `use_on_block` | Right-click on a block. |
| `hold` | Every tick while held or worn. Set `interval` for anything heavy. |
| `hurt` | The wearer is about to take damage (armor only). |

`on` can be a list. Gear answers a right-click once, so two traits that use right-clicks never share gear. A block's own right-click, such as opening a chest, comes first.

### Whom it happens to

| Field | What it is |
|---|---|
| `target` | `holder`, `target` (whoever was hit or killed, or hurt the wearer), `nearby_monsters`, `nearby_players` or `nearby_entities`. The nearby ones never include the holder. The default is `target` for hits and kills, and otherwise `holder`. |
| `radius` ↑ | How far a nearby target reaches, in blocks. An effect with a `radius` of its own uses the same number for both. |
| `nearby_type` | Entity ids or `#tags`: only nearby entities of these kinds. |
| `cost` ↑ | Durability the gear pays each time the effect does something. Default 0. |

### Conditions

Every effect takes these, except `stat_boost` and `unbreaking`. All of them have to hold.

| Field | What it is |
|---|---|
| `chance` ↑ | From 0 to 1. Default 1. |
| `cooldown` ↑ | Seconds before the effect can happen again for the same player, on any of their gear. It starts when the effect does something (for `pull_drops` and `smelt_drops`, with every block broken, so add a `block_type`), and a restart or `/reload` clears it. |
| `interval` ↑ | With `hold`: seconds between runs. |
| `when` | One of these, or a list that must all hold: `always`, `crouching`, `standing` (not crouching), `sprinting`, `airborne`, `on_fire`, `in_water`, `underwater`, `in_rain`, `day`, `night`. |
| `target_type` | With `hit`, `kill` and `hurt`: only when the other entity is one of these ids or `#tags`. |
| `block_type` | With `block_break` and `use_on_block`: only for these block ids or `#tags`. |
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

### Effects for any event

| Type | What it does | Its fields | `on` if left out |
|---|---|---|---|
| `apply_effect` | Gives a potion effect. | `effect`, `seconds` ↑, `amplifier` ↑ (0), `ambient` (false), `particles` (false), `only_if_absent` (false) | required |
| `remove_effect` | Takes a potion effect away. | `effect` | required |
| `ignite` | Sets on fire. | `seconds` ↑ | required |
| `bonus_damage` | Deals extra damage to anyone but the holder. | `share` ↑ of the weapon's damage (only on `hit` and `kill`), `amount` ↑, or both | required |
| `heal` | Restores health. | `share` ↑ of the weapon's damage (only on `hit` and `kill`), `amount` ↑, or both | required |
| `knockback` | Throws back. | `strength` ↑, `lift` ↑ (0.3) | required |
| `drain_food` | Uses up hunger. | `points` ↑ (1) | required |
| `damage_item` | Costs the gear durability. Always happens to the `holder`. | `points` ↑ (1) | required |
| `particles` | Shows particles. | `particle`, such as `{ "type": "minecraft:crit" }` | required |
| `play_sound` | Plays a sound. | `sound`, `volume` ↑ (1), `pitch` ↑ (1) | required |
| `summon` | Spawns a mob. | `entity` | required |
| `run_function` | Runs an `.mcfunction`, as and at the target. | `function` | required |
| `execute` | Kills anyone but the holder who is below a share of their health. | `below` ↑ | `hit` |
| `lightning` | Charges up, then strikes with lightning. | `seconds` (10) | `hit` |
| `slam` | Slams into the ground. | | `hit` |
| `block_experience` | Gives a player experience every few times it happens. Not with `hold`. | `blocks` (10), `experience` (3) | `block_break` |
| `explode` | Explodes at the block, or at the target. | `power` (4) | `block_break` |
| `find_loot` | Drops loot from a table. | `loot_table`, `blocks` (any) | `block_break` |
| `teleport` | Teleports in the direction of their look. | `distance` ↑, `cost` ↑ (10) | `use` |
| `throw_fireball` | Throws a fireball where the holder looks, or at the target. | `power` (1), `cost` (20, the same at every level) | `use` |
| `bone_meal` | Grows a nearby plant. | `radius` (5), `blocks` (`#randomloot:naturalist_targets`), `seconds` ↑ (10) between tries with `hold` | `hold` |
| `freeze_water` | Freezes water underfoot. | `radius` ↑ | `hold` |
| `highlight_blocks` | Makes blocks glow through walls. | `blocks`, `except` | `hold` |
| `pull_items` | Pulls in nearby items. | `radius` ↑ | `hold` |
| `self_repair` | Repairs the gear. | `points` ↑ (1), `whispers` (false) | `hold` |

`block_experience`, `teleport`, `bone_meal`, `freeze_water`, `highlight_blocks`, `pull_items` and `self_repair` happen to the holder unless you set a `target`, on every event.

### Effects with their own event

These change the hit, the block or the damage itself, so their event is fixed. They still take the [conditions](#conditions).

| Type | What it does | Its fields |
|---|---|---|
| **On a hit** | | |
| `combo` | Bonus damage for hits in quick succession. | `share` ↑, `seconds` (2) |
| `crowd_bonus` | Bonus damage for each nearby mob of the same kind. | `per_mob` ↑, `max` ↑ (0.5), `radius` (10) |
| `first_strike` | Bonus damage to targets at full health. | `share` ↑ |
| `fluctuating_damage` | Bonus damage that keeps changing. | `max` (0.5), `seconds` (5) |
| `low_health_bonus` | Bonus damage as the holder's health drops. | `scale` ↑ |
| `most_killed_bonus` | Bonus damage to the kind of mob the weapon has killed most. A kill only counts when the conditions hold. | `share` ↑ |
| `owner_bonus` | Damage and mining speed for the gear's first owner. Conditions only affect the damage. | `damage` ↑ (0), `speed` ↑ (0) |
| `wear_bonus` | Grows as durability drops. Conditions only affect the damage. | `damage` ↑ (0), `speed` ↑ (0) |
| **When a block breaks** | | |
| `fell_tree` | Breaks connected blocks. | `blocks` (`#minecraft:logs`), `max` (64) |
| `mine_area` | Mines a flat square. `when` is `crouching` if left out. | `radius` (1, which is 3x3) |
| `mine_vein` | Mines connected blocks of the same kind. `when` is `crouching` if left out. | `reach` (5) |
| `pull_drops` | Brings the drops to the player. | |
| `smelt_drops` | Smelts the drops. | |
| **On a right-click on a block** | | |
| `light_fire` | Lights a fire. `when` is `crouching` if left out. | `cost` (2) |
| `place_block` | Places a block. `when` is `crouching` if left out. | `block`, `wall_block`, `cost` (1) |
| **While held or worn** | | |
| `extend_effects` | Makes good potion effects last longer. | `multiplier` ↑ |
| `well_fed` | Better with a full hunger bar. Also acts on a hit. | `share` ↑ |
| **When the wearer is hurt** (armor) | | |
| `reduce_damage` | Takes a share off the damage. | `share` ↑, `damage_type` (a `#tag`), `sound` |
| `reflect_damage` | Sends a share back at the attacker. | `share` ↑ |
| **Always** (no conditions) | | |
| `stat_boost` | Raises mining speed, or armor's defense. | `share` ↑ |
| `unbreaking` | Has a chance to spend no durability. | `chance` ↑ |

A share is a fraction: `0.25` is 25%. A `cost` is in durability points. `blocks` and `except` take one block id or `#tag`, or a list of them.

A few special effects remember something on the gear, such as Combo's timer. Two that use the same storage cannot be in one trait, and the log says so.

## When something is wrong

A file with a mistake is skipped, and the server log names the file, the pack and the field, for example `effects[0].seconds is missing`. Everything else still loads. If the broken file replaces one of the mod's traits, the mod's own version stays in play.

Some mistakes only show in game:

- A `run_function` that names a missing function does nothing.
- `requirements` that ask about an entity other than `this` or `target_entity` never pass.
- An effect whose event the gear never sees does nothing, such as `hurt` on a sword.
