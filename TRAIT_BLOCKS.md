# Trait Building Blocks

Everything you can build a trait from, with an example of each to copy. You need no code, only a datapack.

This page keeps it short. [TRAITS.md](TRAITS.md) has the details: how to set up the pack, every field, and what to do when something is wrong.

- [How a trait works](#how-a-trait-works)
- [Whole traits to start from](#whole-traits-to-start-from)
- [When: events](#when-events)
- [Who: targets](#who-targets)
- [Only if: conditions](#only-if-conditions)
- [Numbers](#numbers)
- [What: effects](#what-effects)

## How a trait works

A trait is a list of effects. Each effect answers four questions:

| Question | Field | Example |
|---|---|---|
| **What** happens? | `type` | `"type": "give", "what": "fire"` |
| **When** does it happen? | `on` | `"on": "hit"` |
| **Who** does it happen to? | `target` | `"target": "nearby_monsters"` |
| **Only if** what? | `chance`, `when` and others | `"chance": 0.5, "when": "night"` |

Together: half the time, a hit at night sets every monster near you on fire.

```json
{ "type": "give", "what": "fire", "amount": 4, "on": "hit", "target": "nearby_monsters", "radius": 5, "chance": 0.5, "when": "night" }
```

An effect goes inside the `effects` list of a trait, like the ones below.

## Whole traits to start from

Save one as `data/mypack/randomloot/trait/mytrait.json` in a datapack and run `/reload`. Then `/randomloot trait add mypack:mytrait` puts it on the gear in your hand.

`fits` says which gear can have the trait: `pickaxe`, `axe`, `shovel`, `sword`, `helmet`, `chestplate`, `leggings`, `boots`, or a group: `#weapons`, `#mining_tools`, `#hand_held`, `#armor`, `#any`.

The simplest kind: one event, one effect.

```json
{
  "name": "Toxic",
  "color": "green",
  "description": "Poisons the target for {seconds} seconds.",
  "fits": ["#weapons"],
  "effects": [
    { "type": "apply_effect", "on": "hit", "target": "target", "effect": "minecraft:poison", "seconds": 4 }
  ]
}
```

With levels, a chance and a condition. It only works at night, and the chance doubles each level: 10%, 20%, 40%. The `operation` says how a level changes the number, and without one it adds. See [numbers](#numbers).

```json
{
  "name": "Moonlit",
  "color": "blue",
  "description": "{chance:percent}% chance at night to heal when you hit.",
  "fits": ["#weapons"],
  "levels": { "max": 3 },
  "effects": [
    { "type": "give", "what": "health", "on": "hit", "target": "holder", "amount": 2, "when": "night",
      "chance": { "base": 0.1, "per_level": 1, "operation": "add_multiplied_total" } }
  ]
}
```

Two effects that work together. Kills build up a charge, and your next hit after a jump spends it.

```json
{
  "name": "Pent Up",
  "color": "gold",
  "description": "Each kill stores power. Hit in the air to release it.",
  "fits": ["sword"],
  "effects": [
    { "type": "count", "on": "kill", "target": "holder", "counter": "power", "max": 5, "tooltip": "Power: {count}" },
    { "type": "bonus_damage", "on": "hit", "target": "target", "when": "airborne",
      "amount": { "from": "counter", "counter": "power", "times": 2 } },
    { "type": "count", "on": "hit", "target": "holder", "when": "airborne", "counter": "power", "set": 0 }
  ]
}
```

A set bonus: speed while you wear three pieces with this trait.

```json
{
  "name": "Pack Runner",
  "color": "aqua",
  "description": "Wear three pieces to run faster.",
  "fits": ["#armor"],
  "effects": [
    { "type": "apply_effect", "on": "hold", "target": "holder", "interval": 1, "effect": "minecraft:speed", "seconds": 2,
      "when": ["first_of_set", { "from": "trait_pieces", "at_least": 3 }] }
  ]
}
```

## When: events

Use these for `on`. A list, such as `["hit", "kill"]`, means any of them.

| `on` | When it happens |
|---|---|
| `hit` | You hit something. |
| `kill` | You kill something. |
| `block_break` | You break a block. |
| `hold` | All the time while you hold or wear the gear. Add an `interval` in seconds. |
| `hurt` | You are about to take damage. Armor only. |
| `use` | You right-click. |
| `use_on_block` | You right-click a block. |
| `jump` | You jump. |
| `land` | You land. |
| `sneak` | You start to sneak. |
| `unsneak` | You stop sneaking. |
| `eat` | You finish eating or drinking. |
| `equip` | You take the gear in hand or put it on. |
| `shield_block` | Your shield stops damage. |
| `critical_hit` | You land a critical hit. |
| `low_health` | Your health drops below 30%. Set another line with `health_below`. |
| `death` | You are about to die. If you `give` the `holder` `health` now, you live. |
| `item_break` | The gear is about to break. If you `give` it `durability` now, it does not. |
| `level_up` | The gear gains a level. |
| `pickup` | You pick up an item. |
| `pickup_experience` | You pick up an experience orb. |
| `enter_biome` | You come into another biome. |
| `enter_dimension` | You come into another dimension. |
| `sleep` | You get up after a full night's sleep. |
| `fish` | You catch something with a fishing rod. |
| `breed` | You breed two animals. |
| `trade` | You trade with a villager. |
| `custom` | Somebody runs `/randomloot trigger <players> <name>`. Name it with `custom_event`. |

`custom` lets anything that can run a command set off a trait: a function, a command block, an advancement or a quest. This one answers `/randomloot trigger @a mypack:blessing`:

```json
{ "type": "give", "what": "health", "on": "custom", "target": "holder", "custom_event": "mypack:blessing", "amount": 10 }
```

## Who: targets

Use these for `target`. Left out, it is whoever you hit or killed, and otherwise you. The nearby ones need a `radius` in blocks.

| `target` | Who it is |
|---|---|
| `holder` | You. |
| `target` | Whoever you hit or killed, who hurt you, whom you traded with, or the baby you bred. |
| `nearby_monsters` | Every monster near you. |
| `nearby_players` | Every other player near you. |
| `nearby_entities` | Every other living thing near you. |

Some effects are choosy. `bonus_damage` never happens to you, so on an event such as `jump` give it a nearby target. `count`, and `give` with `durability`, are always about you and your gear, so on a hit set `target` to `holder`.

## Only if: conditions

Add any of these to an effect. All of them have to hold. `change_durability` takes only `chance`, `when` and `requirements`, `stat_boost` only `when` and only in a trait for tools, and `attribute` only `when` and `requirements`.

| Field | What it does | Example |
|---|---|---|
| `chance` | Happens only some of the time. | `"chance": 0.25` is 25% |
| `cooldown` | Waits this many seconds before it can happen again. | `"cooldown": 10` |
| `charge` | Charges up for this many seconds first, and again after each time. The gear shows how full it is. | `"charge": 10` |
| `within` | Only if the same event also happened in the last so many seconds. Use it for combos. | `"within": 2` |
| `interval` | With `hold`: happens once in this many seconds. | `"interval": 5` |
| `every` | Happens every so many times. | `"every": 10` is every 10th hit |
| `target_type` | Only for these mobs. | `"target_type": "minecraft:zombie"` |
| `block_type` | Only for these blocks: the one you broke or clicked, or else the one you stand on. | `"block_type": "#minecraft:logs"` |
| `when` | Only in one of the states below. | `"when": "crouching"` |
| `requirements` | Any vanilla [loot condition](https://minecraft.wiki/w/Predicate). | `"requirements": { "type": "minecraft:weather_check", "thundering": true }` |

| `when` | It holds when |
|---|---|
| `always` | Always. |
| `crouching` | You crouch. |
| `standing` | You do not crouch. |
| `sprinting` | You sprint. |
| `airborne` | You are in the air. |
| `full_health` | Your health is full. |
| `on_fire` | You are on fire. |
| `in_water` | You are in water. |
| `underwater` | Your head is under water. |
| `in_rain` | Rain falls on you. |
| `day` | It is day. |
| `night` | It is night. |
| `clear` | The weather is clear. |
| `raining` | It rains or snows somewhere in the world. |
| `thundering` | There is a thunderstorm. |
| `owner` | You are the first owner of the gear. |
| `first_of_set` | This is the first of your pieces with the trait. Use it so a set bonus comes once. |

`when` can also ask a question:

| Write | It holds when |
|---|---|
| `{ "from": "health", "below": 10 }` | A [number from the game](#numbers) is `below`, `above`, `at_least` or `at_most` something. |
| `{ "not": "in_water" }` | The thing inside does not hold. |
| `{ "any_of": ["crouching", "in_rain"] }` | At least one of the list holds. |
| `{ "all_of": ["crouching", "in_rain"] }` | All of the list hold. |
| `{ "has_trait": "veiny" }` | The same gear also has that trait. |
| `{ "most_counted": "x" }` | The target is of the kind that a `count` with `per_type` has counted most. |
| `{ "chance": 0.5 }` | A roll succeeds. |
| `{ "target": "full_health" }` | The target is in that state, any of the ones above but `owner` and `first_of_set`. For a hit, `full_health` is from before it landed. |
| `{ "holder": "full_health" }` | You are in that state. The same as writing just the state. |
| `{ "target_type": "minecraft:zombie" }` | The mob is of that kind. |
| `{ "block_type": "minecraft:stone" }` | The block is of that kind. |
| `{ "biome": "#minecraft:is_ocean" }` | You are in one of these biomes. |
| `{ "dimension": "minecraft:the_nether" }` | You are in one of these dimensions. |
| `{ "item_type": "minecraft:cod" }` | The item is of that kind. For `eat`, `pickup`, `fish` and `trade`. |
| `{ "requirements": { "type": "minecraft:weather_check", "thundering": true } }` | The loot condition passes. This one needs a thunderstorm. |

## Numbers

Almost every number can be written in any of these ways:

| Write | What you get |
|---|---|
| `5` | Always 5. |
| `{ "base": 5, "per_level": 2 }` | Each level adds 2: 5, 7, 9. The same as `"operation": "add_value"`. |
| `{ "base": 4, "per_level": 0.5, "operation": "add_multiplied_base" }` | Each level adds half of the base: 4, 6, 8. |
| `{ "base": 4, "per_level": 0.5, "operation": "add_multiplied_total", "max": 20 }` | Each level is half more than the last: 4, 6, 9, 13.5, and never above 20. |
| `{ "base": 4, "per_level": [{ "amount": 1 }, { "amount": 0.5, "operation": "add_multiplied_base" }] }` | Both at once: add 1, then half more: 4, 7.5, 12. |
| `[5, 8, 20]` | One number for each level. |
| `{ "from": "missing_health", "times": 0.5, "max": 5 }` | Follows the game: here, more the more you are hurt, up to 5. |
| `{ "from": "nearby_monsters", "radius": 10 }` | Counts what is near you. |
| `{ "from": "trait_level", "trait": "veiny" }` | Reads another trait on the same gear. Without `trait`, it is this one. |

The `operation` says what each level does with `per_level`. They are the ones Minecraft's attributes use. The numbers here are for a `base` of 4 and a `per_level` of 0.5:

| `operation` | What each level does |
|---|---|
| `add_value` | Adds the number: 4, 4.5, 5, 5.5. This is what you get without an `operation`. |
| `add_multiplied_base` | Adds that share of the `base`, so always the same step: 4, 6, 8, 10. |
| `add_multiplied_total` | Multiplies what the last level had by 1 plus the number, so the steps keep growing: 4, 6, 9, 13.5. |

These are the numbers `from` can follow. The `target_` ones and `damage` need another entity, as with `hit`.

| `from` | What it is |
|---|---|
| `health` | Your health. A heart is 2. |
| `max_health` | Your health when full. |
| `missing_health` | How much health you have lost. |
| `health_share` | Your health from 0 to 1. |
| `hunger` | Your food, from 0 to 20. |
| `armor` | Your armor points. |
| `experience_level` | Your experience level. |
| `height` | How high up you are. |
| `light` | How bright it is, from 0 to 15. |
| `fall_distance` | How far you have fallen. |
| `durability` | The durability the gear has left. |
| `durability_used` | How worn the gear is, from 0 to 1. |
| `trait_level` | The trait's level, or that of another one named by `trait`. |
| `random` | A random number from 0 to 1. |
| `damage` | The damage of the hit. |
| `amount` | How much of the event there was: the damage, blocks fallen, items or experience picked up, the gear's new level, or the number of a `custom` event. |
| `gear_level` | The level of the gear itself. |
| `target_health` | The target's health. |
| `target_max_health` | The target's health when full. |
| `target_missing_health` | How much health the target has lost. |
| `target_health_share` | The target's health from 0 to 1. |
| `target_armor` | The target's armor points. |
| `target_distance` | How far away the target is. |
| `nearby_monsters` | How many monsters are near you. Add a `radius`. |
| `nearby_players` | How many other players are near you. Add a `radius`. |
| `nearby_entities` | How many living things are near you. Add a `radius`. |
| `target_crowd` | How many more of the target's kind are near it. Add a `radius`. |
| `counter` | A number that `count` remembers. Name it with `counter`. |
| `trait_pieces` | How many of your pieces have the trait, or the one named by `trait`. |
| `trait_levels` | The trait's levels on all your pieces, added up. |

## What: effects

Almost every effect works on any event: add an `on`. An example without one does its usual thing. The ones that say "while you crouch" only need that on their usual event, until you add a `when`. Most effects also take a `cost`: the durability the gear pays each time.

Only a few are tied to something: `change_damage` to `hit` and `hurt`, `change_drops` to `block_break` and `kill`, and `attribute`, `stat_boost` and `change_durability` to the gear being in use.

"See it in" links to traits of the mod that use the block. Their files are good ones to copy from.

- [Damage](#damage)
- [Giving, taking and potion effects](#giving-taking-and-potion-effects)
- [Doing things to a target](#doing-things-to-a-target)
- [Breaking blocks](#breaking-blocks)
- [Drops and experience](#drops-and-experience)
- [The world around you](#the-world-around-you)
- [Moving and shooting](#moving-and-shooting)
- [Stats and durability](#stats-and-durability)
- [Looks and sounds](#looks-and-sounds)
- [Combining and going further](#combining-and-going-further)

### Damage

**`bonus_damage`**: Deals extra damage: a share of the weapon's damage, a fixed amount, or both. This one grows as the gear wears down. See it in [Bezerk](common/src/main/resources/data/randomloot/randomloot/trait/bezerk.json), [Dexterous](common/src/main/resources/data/randomloot/randomloot/trait/combo.json), [Critical](common/src/main/resources/data/randomloot/randomloot/trait/critical.json), [Crowd Pleaser](common/src/main/resources/data/randomloot/randomloot/trait/crowd_pleaser.json), [Early Bird](common/src/main/resources/data/randomloot/randomloot/trait/early_bird.json), [Executioner](common/src/main/resources/data/randomloot/randomloot/trait/executioner.json), [Feasting](common/src/main/resources/data/randomloot/randomloot/trait/feasting.json), [Fierce](common/src/main/resources/data/randomloot/randomloot/trait/fierce.json), [Fragile](common/src/main/resources/data/randomloot/randomloot/trait/fragile.json), [Munchies](common/src/main/resources/data/randomloot/randomloot/trait/munchies.json), [Nemesis](common/src/main/resources/data/randomloot/randomloot/trait/nemesis.json), [Overgrown](common/src/main/resources/data/randomloot/randomloot/trait/overgrown.json), [Soulbound](common/src/main/resources/data/randomloot/randomloot/trait/soulbound.json), [Thorny](common/src/main/resources/data/randomloot/randomloot/trait/thorny.json).

```json
{ "type": "bonus_damage", "on": "hit", "target": "target", "share": { "from": "durability_used", "times": 0.5 } }
```

**`change_damage`**: Changes the hit itself. Use it to reduce, multiply, add to, limit or cancel damage. `hit` is what you deal, `hurt` is what you take. See it in [Bulwark](common/src/main/resources/data/randomloot/randomloot/trait/bulwark.json), [Featherweight](common/src/main/resources/data/randomloot/randomloot/trait/featherweight.json).

```json
{ "type": "change_damage", "on": "hurt", "reduce": 0.5, "chance": 0.2 }
```

### Giving, taking and potion effects

**`give`**: Gives `health`, `food`, `experience`, `fire` (seconds to burn) or `durability`. A negative `amount` takes food, experience or durability away. See it in [Flaming](common/src/main/resources/data/randomloot/randomloot/trait/flaming.json), [Fragile](common/src/main/resources/data/randomloot/randomloot/trait/fragile.json), [Learning](common/src/main/resources/data/randomloot/randomloot/trait/learning.json), [Living](common/src/main/resources/data/randomloot/randomloot/trait/living.json), [Munchies](common/src/main/resources/data/randomloot/randomloot/trait/munchies.json), [Necrotic](common/src/main/resources/data/randomloot/randomloot/trait/necrotic.json), [Scorched](common/src/main/resources/data/randomloot/randomloot/trait/scorched.json).

```json
{ "type": "give", "what": "health", "on": "kill", "target": "holder", "amount": 2 }
```

**`apply_effect`**: Gives any potion effect. See it in [Appley](common/src/main/resources/data/randomloot/randomloot/trait/absorption.json), [Adrenaline](common/src/main/resources/data/randomloot/randomloot/trait/adrenaline.json), [Aquatic](common/src/main/resources/data/randomloot/randomloot/trait/aquatic.json), [Blinding](common/src/main/resources/data/randomloot/randomloot/trait/blinding.json), [Clunky](common/src/main/resources/data/randomloot/randomloot/trait/clunky.json), [Feasting](common/src/main/resources/data/randomloot/randomloot/trait/feasting.json), [Filling](common/src/main/resources/data/randomloot/randomloot/trait/filling.json), [Heat Resistant](common/src/main/resources/data/randomloot/randomloot/trait/fire_resistance.json), [Frozen](common/src/main/resources/data/randomloot/randomloot/trait/frozen.json), [Hasty](common/src/main/resources/data/randomloot/randomloot/trait/hasty.json), [Hunter](common/src/main/resources/data/randomloot/randomloot/trait/hunter.json), [Overgrown](common/src/main/resources/data/randomloot/randomloot/trait/overgrown.json), [Poisonous](common/src/main/resources/data/randomloot/randomloot/trait/poison.json), [Rainy](common/src/main/resources/data/randomloot/randomloot/trait/rainy.json), [Healing](common/src/main/resources/data/randomloot/randomloot/trait/regeneration.json), [Resistant](common/src/main/resources/data/randomloot/randomloot/trait/resistance.json), [Scorched](common/src/main/resources/data/randomloot/randomloot/trait/scorched.json), [Stench](common/src/main/resources/data/randomloot/randomloot/trait/stench.json), [Stonewall](common/src/main/resources/data/randomloot/randomloot/trait/stonewall.json), [Withering](common/src/main/resources/data/randomloot/randomloot/trait/wither.json).

```json
{ "type": "apply_effect", "on": "hit", "target": "target", "effect": "minecraft:slowness", "seconds": 3 }
```

**`change_effects`**: Changes potion effects somebody has: one `effect`, one `kind` (`beneficial`, `harmful` or `neutral`), or all. `multiply` their time (0 ends them), `add_seconds` or `add_levels`. See it in [Catalyst](common/src/main/resources/data/randomloot/randomloot/trait/catalyst.json), [Overgrown](common/src/main/resources/data/randomloot/randomloot/trait/overgrown.json).

```json
{ "type": "change_effects", "on": "eat", "target": "holder", "kind": "harmful", "multiply": 0.5 }
```

### Doing things to a target

**`explode`**: Makes an explosion. See it in [Explosive](common/src/main/resources/data/randomloot/randomloot/trait/explode.json).

```json
{ "type": "explode", "on": "kill", "target": "target", "power": 2 }
```

**`summon`**: Spawns any entity: a bee, a lightning bolt, anything. With a `direction` you throw it, such as this fireball. See it in [Charged](common/src/main/resources/data/randomloot/randomloot/trait/charged.json), [Flame Thrower](common/src/main/resources/data/randomloot/randomloot/trait/flame_thrower.json), [Hailey's Wrath](common/src/main/resources/data/randomloot/randomloot/trait/haileys_wrath.json).

```json
{ "type": "summon", "on": "use", "target": "holder", "entity": "minecraft:fireball", "direction": "look", "power": 1, "cost": 20 }
```

### Breaking blocks

**`break_blocks`**: Breaks more blocks at once in a [shape](#shapes-of-blocks). See it in [Excavator](common/src/main/resources/data/randomloot/randomloot/trait/excavator.json), [Lumbering](common/src/main/resources/data/randomloot/randomloot/trait/lumbering.json), [Veiny](common/src/main/resources/data/randomloot/randomloot/trait/veiny.json).

```json
{ "type": "break_blocks", "on": "block_break", "target": "holder", "when": "crouching", "center": "block", "shape": "vein", "reach": 5 }
```

### Drops and experience

**`change_drops`**: Changes what a block or mob drops: `times` for more, less or nothing, `with` for another item, or `smelted`. Works with `block_break` and `kill`. Careful: blocks that players placed count too. See it in [Melting](common/src/main/resources/data/randomloot/randomloot/trait/melting.json).

```json
{ "type": "change_drops", "on": "kill", "items": "minecraft:rotten_flesh", "with": "minecraft:leather", "times": 2 }
```

**`drop`**: Drops something extra: an `item`, or loot from any `loot_table`. See it in [Prospector](common/src/main/resources/data/randomloot/randomloot/trait/prospector.json).

```json
{ "type": "drop", "on": "kill", "target": "target", "chance": 0.05, "item": "minecraft:emerald" }
```

**`pull_items`**: Pulls items to you from around you, or from around what you broke or killed. `instant` brings them at once. See it in [Magnetic](common/src/main/resources/data/randomloot/randomloot/trait/attracting.json), [Magnetized](common/src/main/resources/data/randomloot/randomloot/trait/magnetized.json).

```json
{ "type": "pull_items", "on": "block_break", "target": "holder", "radius": 1, "instant": true }
```

### The world around you

**`change_blocks`**: Turns blocks into other blocks: the one you click or break, or the one somebody stands on, and those around it or in a [shape](#shapes-of-blocks). This one lets you walk on lava. See it in [Frozen](common/src/main/resources/data/randomloot/randomloot/trait/frozen.json), [Midas Touch](common/src/main/resources/data/randomloot/randomloot/trait/midas_touch.json).

```json
{ "type": "change_blocks", "on": "hold", "target": "holder", "center": "below", "shape": "disc", "radius": 2, "blocks": "minecraft:lava", "into": "minecraft:obsidian" }
```

**`place_block`**: Places a block where you right-click, while you crouch. A `minecraft:fire` is lit, as with flint and steel. See it in [Forger's Grace](common/src/main/resources/data/randomloot/randomloot/trait/dirt_place.json), [Fire Starter](common/src/main/resources/data/randomloot/randomloot/trait/fire_place.json), [Spelunking](common/src/main/resources/data/randomloot/randomloot/trait/torch_place.json).

```json
{ "type": "place_block", "on": "use_on_block", "target": "holder", "when": "crouching", "block": "minecraft:torch", "wall_block": "minecraft:wall_torch" }
```

**`bone_meal`**: Grows a nearby plant. See it in [Naturalist](common/src/main/resources/data/randomloot/randomloot/trait/naturalist.json).

```json
{ "type": "bone_meal", "on": "hold", "target": "holder", "interval": 10, "center": "feet", "shape": "box", "radius": 5 }
```

**`highlight_blocks`**: Makes blocks glow through walls. See it in [Detecting](common/src/main/resources/data/randomloot/randomloot/trait/detecting.json), [Tomb Raider](common/src/main/resources/data/randomloot/randomloot/trait/spawner.json).

```json
{ "type": "highlight_blocks", "on": "hold", "target": "holder", "blocks": "minecraft:diamond_ore", "center": "feet", "shape": "box", "radius": 10, "seconds": 5 }
```

### Moving and shooting

**`launch`**: Throws somebody `away` from you, or in another `direction`: `look`, `up` or `down`. See it in [Clunky](common/src/main/resources/data/randomloot/randomloot/trait/clunky.json).

```json
{ "type": "launch", "on": "hit", "target": "target", "direction": "away", "strength": 1.5, "lift": 0.5 }
```

**`teleport`**: Teleports the way you look, or in another `direction`. With `down`, `into_blocks` sinks into the ground. See it in [Pummeling](common/src/main/resources/data/randomloot/randomloot/trait/pummeling.json), [Void-Touched](common/src/main/resources/data/randomloot/randomloot/trait/void_touched.json).

```json
{ "type": "teleport", "on": "use", "target": "holder", "direction": "look", "distance": 8, "cost": 10 }
```

### Stats and durability

**`attribute`**: Changes any attribute while the gear is in use, such as reach, speed, step height or maximum health. With `fluctuates`, the bonus changes every so many seconds. See it in [Chaotic](common/src/main/resources/data/randomloot/randomloot/trait/chaotic.json), [Stonewall](common/src/main/resources/data/randomloot/randomloot/trait/stonewall.json).

```json
{ "type": "attribute", "attribute": "minecraft:max_health", "amount": 4 }
```

**`stat_boost`**: Raises a tool's mining speed or armor's defense. A trait only for tools can add a `when`, such as `owner`. See it in [Busted](common/src/main/resources/data/randomloot/randomloot/trait/busted.json), [Fierce](common/src/main/resources/data/randomloot/randomloot/trait/fierce.json), [Fragile](common/src/main/resources/data/randomloot/randomloot/trait/fragile.json), [Munchies](common/src/main/resources/data/randomloot/randomloot/trait/munchies.json), [Soulbound](common/src/main/resources/data/randomloot/randomloot/trait/soulbound.json).

```json
{ "type": "stat_boost", "share": 0.2 }
```

**`change_durability`**: Changes how fast the gear wears, with the same fields as `change_damage`. With `"reduce": 1` it never does. See it in [Unbreaking](common/src/main/resources/data/randomloot/randomloot/trait/unbreaking.json).

```json
{ "type": "change_durability", "multiply": 2, "when": "raining" }
```

### Looks and sounds

**`particles`**: Shows particles. See it in [Dexterous](common/src/main/resources/data/randomloot/randomloot/trait/combo.json), [Critical](common/src/main/resources/data/randomloot/randomloot/trait/critical.json), [Executioner](common/src/main/resources/data/randomloot/randomloot/trait/executioner.json).

```json
{ "type": "particles", "on": "hit", "target": "target", "particle": { "type": "minecraft:crit" } }
```

**`message`**: Says something to a player, or one of a list. As a `whisper`, it is small and does not come often. See it in [Living](common/src/main/resources/data/randomloot/randomloot/trait/living.json).

```json
{ "type": "message", "on": "level_up", "target": "holder", "text": ["Nice!", "Stronger..."] }
```

**`play_sound`**: Plays a sound. See it in [Executioner](common/src/main/resources/data/randomloot/randomloot/trait/executioner.json), [Prospector](common/src/main/resources/data/randomloot/randomloot/trait/prospector.json).

```json
{ "type": "play_sound", "on": "kill", "target": "target", "sound": "minecraft:entity.player.levelup" }
```

### Combining and going further

**`run_all`**: Does several effects together, behind one roll of the chance. See it in [Dexterous](common/src/main/resources/data/randomloot/randomloot/trait/combo.json), [Executioner](common/src/main/resources/data/randomloot/randomloot/trait/executioner.json), [Living](common/src/main/resources/data/randomloot/randomloot/trait/living.json), [Prospector](common/src/main/resources/data/randomloot/randomloot/trait/prospector.json), [Stonewall](common/src/main/resources/data/randomloot/randomloot/trait/stonewall.json).

```json
{ "type": "run_all", "on": "hit", "chance": 0.2, "effects": [{ "type": "give", "what": "fire", "target": "target", "amount": 4 }, { "type": "launch", "target": "target", "strength": 1 }] }
```

**`pick_one`**: Does one of several effects at random. A higher `weight` makes one more likely.

```json
{ "type": "pick_one", "on": "hit", "effects": [{ "type": "give", "what": "fire", "target": "target", "amount": 4, "weight": 3 }, { "type": "summon", "target": "target", "entity": "minecraft:lightning_bolt" }] }
```

**`count`**: Remembers a number on the gear, for other effects of the trait to use. With `per_type`, it counts each kind of mob apart. See it in [Nemesis](common/src/main/resources/data/randomloot/randomloot/trait/nemesis.json), [Prospector](common/src/main/resources/data/randomloot/randomloot/trait/prospector.json).

```json
{ "type": "count", "on": "kill", "target": "holder", "counter": "kills", "max": 10, "tooltip": "Kills: {count}" }
```

**`run_function`**: Runs your own `.mcfunction`, for anything there is no block for.

```json
{ "type": "run_function", "on": "hit", "target": "target", "function": "mypack:my_function" }
```

### Shapes of blocks

`break_blocks`, `change_blocks`, `bone_meal` and `highlight_blocks` can all use these. `center` says where the shape starts: `block` for the block you hit or stand on, `feet`, or `below` your feet. Limit it with `blocks`, `except` and `max`.

| Which blocks | Write |
|---|---|
| Connected blocks of the same kind. | `"shape": "vein", "reach": 5` |
| Connected logs, upwards. | `"shape": "tree", "reach": 32` |
| A square in front of you, here 3x3 and 2 deep. | `"shape": "area", "radius": 1, "depth": 2` |
| A straight tunnel. | `"shape": "line", "length": 5` |
| Everything around, here 3x3x3. | `"shape": "box", "radius": 1` |
| A flat circle. | `"shape": "disc", "radius": 3` |
