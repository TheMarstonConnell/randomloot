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
| **What** happens? | `type` | `"type": "ignite"` |
| **When** does it happen? | `on` | `"on": "hit"` |
| **Who** does it happen to? | `target` | `"target": "nearby_monsters"` |
| **Only if** what? | `chance`, `when` and others | `"chance": 0.5, "when": "night"` |

Together: half the time, a hit at night sets every monster near you on fire.

```json
{ "type": "ignite", "on": "hit", "target": "nearby_monsters", "radius": 5, "chance": 0.5, "when": "night", "seconds": 4 }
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
    { "type": "apply_effect", "on": "hit", "effect": "minecraft:poison", "seconds": 4 }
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
    { "type": "heal", "on": "hit", "target": "holder", "amount": 2, "when": "night",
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
    { "type": "count", "on": "kill", "counter": "power", "max": 5, "tooltip": "Power: {count}" },
    { "type": "bonus_damage", "on": "hit", "when": "airborne",
      "amount": { "from": "counter", "counter": "power", "times": 2 } },
    { "type": "count", "on": "hit", "when": "airborne", "counter": "power", "set": 0 }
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
    { "type": "apply_effect", "on": "hold", "interval": 1, "effect": "minecraft:speed", "seconds": 2,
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
| `death` | You are about to die. If you `heal` the `holder` now, you live. |
| `item_break` | The gear is about to break. If you `self_repair` it now, it does not. |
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
{ "type": "heal", "on": "custom", "custom_event": "mypack:blessing", "amount": 10 }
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

Some effects are choosy. `bonus_damage` and `execute` never happen to you, so on an event such as `jump` give them a nearby target. The other damage bonuses are the same. `count` and `damage_item` are always about you and your gear.

## Only if: conditions

Add any of these to an effect. All of them have to hold. `stat_boost` takes none, `unbreaking` only `when`, and `attribute` only `when` and `requirements`.

| Field | What it does | Example |
|---|---|---|
| `chance` | Happens only some of the time. | `"chance": 0.25` is 25% |
| `cooldown` | Waits this many seconds before it can happen again. | `"cooldown": 10` |
| `charge` | Charges up for this many seconds first, and again after each time. The gear shows how full it is. | `"charge": 10` |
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
| `first_of_set` | This is the first of your pieces with the trait. Use it so a set bonus comes once. |

`when` can also ask a question:

| Write | It holds when |
|---|---|
| `{ "from": "health", "below": 10 }` | A [number from the game](#numbers) is `below`, `above`, `at_least` or `at_most` something. |
| `{ "not": "in_water" }` | The thing inside does not hold. |
| `{ "any_of": ["crouching", "in_rain"] }` | At least one of the list holds. |
| `{ "all_of": ["crouching", "in_rain"] }` | All of the list hold. |
| `{ "has_trait": "veiny" }` | The same gear also has that trait. |
| `{ "chance": 0.5 }` | A roll succeeds. |
| `{ "target": "full_health" }` | The target is in that state, any of the ones above but `first_of_set`. For a hit, `full_health` is from before it landed. |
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
| `counter` | A number that `count` remembers. Name it with `counter`. |
| `trait_pieces` | How many of your pieces have the trait, or the one named by `trait`. |
| `trait_levels` | The trait's levels on all your pieces, added up. |

## What: effects

Almost every effect works on any event: add an `on`. An example without one does its usual thing. The ones that say "while you crouch" only need that on their usual event, until you add a `when`. Most effects also take a `cost`: the durability the gear pays each time.

Only a few are tied to something: `change_damage` and `reduce_damage` to `hit` and `hurt`, the three `_drops` effects that say so to `block_break` and `kill`, and `attribute`, `stat_boost` and `unbreaking` to the gear being in use.

"See it in" links to traits of the mod that use the block. Their files are good ones to copy from.

- [Damage](#damage)
- [Protection](#protection)
- [Health, food and potion effects](#health-food-and-potion-effects)
- [Doing things to a target](#doing-things-to-a-target)
- [Breaking blocks](#breaking-blocks)
- [Drops and experience](#drops-and-experience)
- [The world around you](#the-world-around-you)
- [Moving and shooting](#moving-and-shooting)
- [Stats and durability](#stats-and-durability)
- [Looks and sounds](#looks-and-sounds)
- [Combining and going further](#combining-and-going-further)

### Damage

**`bonus_damage`**: Deals extra damage: a share of the weapon's damage, a fixed amount, or both. See it in [Critical](common/src/main/resources/data/randomloot/randomloot/trait/critical.json), [Early Bird](common/src/main/resources/data/randomloot/randomloot/trait/early_bird.json), [Fragile](common/src/main/resources/data/randomloot/randomloot/trait/fragile.json), [Munchies](common/src/main/resources/data/randomloot/randomloot/trait/munchies.json), [Overgrown](common/src/main/resources/data/randomloot/randomloot/trait/overgrown.json).

```json
{ "type": "bonus_damage", "on": "hit", "share": 0.25 }
```

**`change_damage`**: Changes the hit itself. Use it to multiply, add to, limit or cancel damage. `hit` is what you deal, `hurt` is what you take.

```json
{ "type": "change_damage", "on": "hurt", "multiply": 0.5, "chance": 0.2 }
```

**`combo`**: More damage for attacks in quick succession. See it in [Dexterous](common/src/main/resources/data/randomloot/randomloot/trait/combo.json).

```json
{ "type": "combo", "share": 0.1, "seconds": 2 }
```

**`crowd_bonus`**: More damage for each nearby mob of the same kind. See it in [Crowd Pleaser](common/src/main/resources/data/randomloot/randomloot/trait/crowd_pleaser.json).

```json
{ "type": "crowd_bonus", "per_mob": 0.05, "max": 0.5 }
```

**`low_health_bonus`**: More damage the lower your health is. See it in [Bezerk](common/src/main/resources/data/randomloot/randomloot/trait/bezerk.json).

```json
{ "type": "low_health_bonus", "scale": 0.5 }
```

**`most_killed_bonus`**: More damage to the kind of mob the weapon has killed most. See it in [Nemesis](common/src/main/resources/data/randomloot/randomloot/trait/nemesis.json).

```json
{ "type": "most_killed_bonus", "share": 0.2 }
```

**`owner_bonus`**: More damage and mining speed for the gear's first owner. See it in [Soulbound](common/src/main/resources/data/randomloot/randomloot/trait/soulbound.json).

```json
{ "type": "owner_bonus", "damage": 0.2, "speed": 0.2 }
```

**`wear_bonus`**: More damage and mining speed as the gear wears down. See it in [Busted](common/src/main/resources/data/randomloot/randomloot/trait/busted.json), [Fierce](common/src/main/resources/data/randomloot/randomloot/trait/fierce.json).

```json
{ "type": "wear_bonus", "damage": 0.5, "speed": 0.5 }
```

**`execute`**: Kills the target. Say below what health with `when`. See it in [Executioner](common/src/main/resources/data/randomloot/randomloot/trait/executioner.json).

```json
{ "type": "execute", "on": "hit", "when": { "from": "target_health_share", "at_most": 0.1 } }
```

### Protection

**`reduce_damage`**: Takes a share off the damage you take, and can be limited to one kind of damage. With `hit`, off what you deal. See it in [Bulwark](common/src/main/resources/data/randomloot/randomloot/trait/bulwark.json), [Featherweight](common/src/main/resources/data/randomloot/randomloot/trait/featherweight.json).

```json
{ "type": "reduce_damage", "share": 0.2, "damage_type": "#minecraft:is_fire" }
```

**`reflect_damage`**: Sends a share of the damage back at the attacker. See it in [Thorny](common/src/main/resources/data/randomloot/randomloot/trait/thorny.json).

```json
{ "type": "reflect_damage", "share": 0.25 }
```

### Health, food and potion effects

**`heal`**: Restores health. See it in [Necrotic](common/src/main/resources/data/randomloot/randomloot/trait/necrotic.json).

```json
{ "type": "heal", "on": "kill", "target": "holder", "amount": 2 }
```

**`apply_effect`**: Gives any potion effect. See it in [Appley](common/src/main/resources/data/randomloot/randomloot/trait/absorption.json), [Adrenaline](common/src/main/resources/data/randomloot/randomloot/trait/adrenaline.json), [Aquatic](common/src/main/resources/data/randomloot/randomloot/trait/aquatic.json), [Blinding](common/src/main/resources/data/randomloot/randomloot/trait/blinding.json), [Clunky](common/src/main/resources/data/randomloot/randomloot/trait/clunky.json), [Filling](common/src/main/resources/data/randomloot/randomloot/trait/filling.json), [Heat Resistant](common/src/main/resources/data/randomloot/randomloot/trait/fire_resistance.json), [Frozen](common/src/main/resources/data/randomloot/randomloot/trait/frozen.json), [Hasty](common/src/main/resources/data/randomloot/randomloot/trait/hasty.json), [Hunter](common/src/main/resources/data/randomloot/randomloot/trait/hunter.json), [Overgrown](common/src/main/resources/data/randomloot/randomloot/trait/overgrown.json), [Poisonous](common/src/main/resources/data/randomloot/randomloot/trait/poison.json), [Rainy](common/src/main/resources/data/randomloot/randomloot/trait/rainy.json), [Healing](common/src/main/resources/data/randomloot/randomloot/trait/regeneration.json), [Resistant](common/src/main/resources/data/randomloot/randomloot/trait/resistance.json), [Scorched](common/src/main/resources/data/randomloot/randomloot/trait/scorched.json), [Stench](common/src/main/resources/data/randomloot/randomloot/trait/stench.json), [Withering](common/src/main/resources/data/randomloot/randomloot/trait/wither.json).

```json
{ "type": "apply_effect", "on": "hit", "effect": "minecraft:slowness", "seconds": 3 }
```

**`remove_effect`**: Takes a potion effect away. See it in [Overgrown](common/src/main/resources/data/randomloot/randomloot/trait/overgrown.json).

```json
{ "type": "remove_effect", "on": "eat", "effect": "minecraft:poison" }
```

**`extend_effects`**: Potion effects last longer: slowly while you hold the gear, or at once on any other event. See it in [Catalyst](common/src/main/resources/data/randomloot/randomloot/trait/catalyst.json).

```json
{ "type": "extend_effects", "multiplier": 1.5 }
```

**`drain_food`**: Uses up hunger. See it in [Munchies](common/src/main/resources/data/randomloot/randomloot/trait/munchies.json).

```json
{ "type": "drain_food", "on": "use", "points": 2 }
```

**`well_fed`**: Mine faster and hit harder while your hunger bar is at least half full. Below that you mine slower, unless `slow_when_hungry` is `false`. `hunger` moves the line. See it in [Feasting](common/src/main/resources/data/randomloot/randomloot/trait/feasting.json).

```json
{ "type": "well_fed", "share": 0.2 }
```

### Doing things to a target

**`ignite`**: Sets on fire. See it in [Flaming](common/src/main/resources/data/randomloot/randomloot/trait/flaming.json), [Scorched](common/src/main/resources/data/randomloot/randomloot/trait/scorched.json).

```json
{ "type": "ignite", "on": "hit", "seconds": 4 }
```

**`knockback`**: Throws back and up. See it in [Clunky](common/src/main/resources/data/randomloot/randomloot/trait/clunky.json).

```json
{ "type": "knockback", "on": "hit", "strength": 1.5, "lift": 0.5 }
```

**`slam`**: Slams into the ground. See it in [Pummeling](common/src/main/resources/data/randomloot/randomloot/trait/pummeling.json).

```json
{ "type": "slam", "on": "hit" }
```

**`explode`**: Makes an explosion. See it in [Explosive](common/src/main/resources/data/randomloot/randomloot/trait/explode.json).

```json
{ "type": "explode", "on": "kill", "power": 2 }
```

**`summon`**: Spawns any entity. A `minecraft:lightning_bolt` strikes the target, and nobody else. See it in [Charged](common/src/main/resources/data/randomloot/randomloot/trait/charged.json), [Hailey's Wrath](common/src/main/resources/data/randomloot/randomloot/trait/haileys_wrath.json).

```json
{ "type": "summon", "on": "kill", "chance": 0.1, "entity": "minecraft:bee" }
```

### Breaking blocks

**`break_blocks`**: Breaks more blocks at once in a [shape](#shapes-for-break_blocks).

```json
{ "type": "break_blocks", "on": "block_break", "shape": "area", "radius": 1 }
```

**`mine_vein`**: Breaks connected blocks of the same kind, while you crouch. See it in [Veiny](common/src/main/resources/data/randomloot/randomloot/trait/veiny.json).

```json
{ "type": "mine_vein", "reach": 5 }
```

**`mine_area`**: Breaks a flat square, while you crouch. `blocks` limits it to some blocks. See it in [Excavator](common/src/main/resources/data/randomloot/randomloot/trait/excavator.json).

```json
{ "type": "mine_area", "radius": 1 }
```

**`fell_tree`**: Breaks the connected logs, or any other `blocks`. See it in [Lumbering](common/src/main/resources/data/randomloot/randomloot/trait/lumbering.json).

```json
{ "type": "fell_tree", "max": 64 }
```

### Drops and experience

**`multiply_drops`**: Drops more, less or nothing. Works with `block_break` and `kill`. Careful: blocks that players placed count too.

```json
{ "type": "multiply_drops", "on": "kill", "times": 2 }
```

**`replace_drops`**: Drops another item instead. Works with `block_break` and `kill`.

```json
{ "type": "replace_drops", "on": "kill", "items": "minecraft:rotten_flesh", "with": "minecraft:leather" }
```

**`add_drops`**: Drops something extra. Works with `block_break` and `kill`.

```json
{ "type": "add_drops", "on": "kill", "chance": 0.05, "item": "minecraft:emerald" }
```

**`smelt_drops`**: Smelts what drops, or only some `items`. See it in [Melting](common/src/main/resources/data/randomloot/randomloot/trait/melting.json).

```json
{ "type": "smelt_drops", "items": "#minecraft:logs" }
```

**`pull_drops`**: Brings what drops to you, or only some `items`. See it in [Magnetic](common/src/main/resources/data/randomloot/randomloot/trait/attracting.json).

```json
{ "type": "pull_drops" }
```

**`find_loot`**: Drops loot from any loot table. See it in [Prospector](common/src/main/resources/data/randomloot/randomloot/trait/prospector.json).

```json
{ "type": "find_loot", "on": "block_break", "chance": 0.01, "loot_table": "minecraft:chests/simple_dungeon" }
```

**`block_experience`**: Gives experience every few times it happens. Works with everything but `hold`. See it in [Learning](common/src/main/resources/data/randomloot/randomloot/trait/learning.json).

```json
{ "type": "block_experience", "on": "block_break", "blocks": 10, "experience": 3 }
```

**`pull_items`**: Pulls in items lying nearby. `speed` is how hard. See it in [Magnetized](common/src/main/resources/data/randomloot/randomloot/trait/magnetized.json).

```json
{ "type": "pull_items", "on": "hold", "radius": 5, "speed": 0.15 }
```

### The world around you

**`change_blocks`**: Turns blocks into other blocks: the one you click or break, or the one somebody stands on, and those around it.

```json
{ "type": "change_blocks", "on": "use_on_block", "blocks": "minecraft:stone", "into": "minecraft:gold_block", "radius": 1, "max": 5 }
```

**`place_block`**: Places a block where you right-click, while you crouch. See it in [Forger's Grace](common/src/main/resources/data/randomloot/randomloot/trait/dirt_place.json), [Spelunking](common/src/main/resources/data/randomloot/randomloot/trait/torch_place.json).

```json
{ "type": "place_block", "block": "minecraft:torch", "wall_block": "minecraft:wall_torch" }
```

**`light_fire`**: Lights a fire where you right-click, while you crouch. `block` picks another fire. See it in [Fire Starter](common/src/main/resources/data/randomloot/randomloot/trait/fire_place.json).

```json
{ "type": "light_fire", "cost": 2, "block": "minecraft:soul_fire" }
```

**`bone_meal`**: Grows a nearby plant. See it in [Naturalist](common/src/main/resources/data/randomloot/randomloot/trait/naturalist.json).

```json
{ "type": "bone_meal", "on": "hold", "radius": 5, "seconds": 10 }
```

**`freeze_water`**: Freezes the water under you, or turns other `blocks` `into` something. This one makes lava safe to walk on. See it in [Frozen](common/src/main/resources/data/randomloot/randomloot/trait/frozen.json).

```json
{ "type": "freeze_water", "on": "hold", "radius": 2, "blocks": "minecraft:lava", "into": "minecraft:obsidian" }
```

**`highlight_blocks`**: Makes blocks glow through walls. See it in [Detecting](common/src/main/resources/data/randomloot/randomloot/trait/detecting.json), [Tomb Raider](common/src/main/resources/data/randomloot/randomloot/trait/spawner.json).

```json
{ "type": "highlight_blocks", "on": "hold", "blocks": "minecraft:diamond_ore", "radius": 10, "seconds": 5 }
```

### Moving and shooting

**`teleport`**: Teleports the way you look. See it in [Void-Touched](common/src/main/resources/data/randomloot/randomloot/trait/void_touched.json).

```json
{ "type": "teleport", "on": "use", "distance": 8, "cost": 10 }
```

**`throw_fireball`**: Throws a fireball. See it in [Flame Thrower](common/src/main/resources/data/randomloot/randomloot/trait/flame_thrower.json).

```json
{ "type": "throw_fireball", "on": "use", "power": 1, "cost": 20 }
```

### Stats and durability

**`attribute`**: Changes any attribute while the gear is in use, such as reach, speed, step height or maximum health. With `fluctuates`, the bonus changes every so many seconds. See it in [Chaotic](common/src/main/resources/data/randomloot/randomloot/trait/chaotic.json).

```json
{ "type": "attribute", "attribute": "minecraft:max_health", "amount": 4 }
```

**`stat_boost`**: Raises a tool's mining speed or armor's defense, always. See it in [Fragile](common/src/main/resources/data/randomloot/randomloot/trait/fragile.json), [Munchies](common/src/main/resources/data/randomloot/randomloot/trait/munchies.json).

```json
{ "type": "stat_boost", "share": 0.2 }
```

**`unbreaking`**: A chance to lose no durability. Add a `when` to limit it. See it in [Unbreaking](common/src/main/resources/data/randomloot/randomloot/trait/unbreaking.json).

```json
{ "type": "unbreaking", "chance": 0.3 }
```

**`self_repair`**: Repairs the gear. See it in [Living](common/src/main/resources/data/randomloot/randomloot/trait/living.json).

```json
{ "type": "self_repair", "on": "hold", "interval": 60, "points": 1 }
```

**`damage_item`**: Costs the gear durability. See it in [Fragile](common/src/main/resources/data/randomloot/randomloot/trait/fragile.json).

```json
{ "type": "damage_item", "on": "hit", "points": 2 }
```

### Looks and sounds

**`particles`**: Shows particles. See it in [Critical](common/src/main/resources/data/randomloot/randomloot/trait/critical.json).

```json
{ "type": "particles", "on": "hit", "particle": { "type": "minecraft:crit" } }
```

**`play_sound`**: Plays a sound.

```json
{ "type": "play_sound", "on": "kill", "sound": "minecraft:entity.player.levelup" }
```

### Combining and going further

**`run_all`**: Does several effects together, behind one roll of the chance.

```json
{ "type": "run_all", "on": "hit", "chance": 0.2, "effects": [{ "type": "ignite", "seconds": 4 }, { "type": "slam" }] }
```

**`pick_one`**: Does one of several effects at random. A higher `weight` makes one more likely.

```json
{ "type": "pick_one", "on": "hit", "effects": [{ "type": "ignite", "seconds": 4, "weight": 3 }, { "type": "summon", "entity": "minecraft:lightning_bolt" }] }
```

**`count`**: Remembers a number on the gear, for other effects of the trait to use.

```json
{ "type": "count", "on": "kill", "counter": "kills", "max": 10, "tooltip": "Kills: {count}" }
```

**`run_function`**: Runs your own `.mcfunction`, for anything there is no block for.

```json
{ "type": "run_function", "on": "hit", "function": "mypack:my_function" }
```

### Shapes for `break_blocks`

| What it breaks | Write |
|---|---|
| Connected blocks of the same kind. | `"shape": "vein", "reach": 5` |
| Connected logs, upwards. | `"shape": "tree", "reach": 32` |
| A square in front of you, here 3x3 and 2 deep. | `"shape": "area", "radius": 1, "depth": 2` |
| A straight tunnel. | `"shape": "line", "length": 5` |
