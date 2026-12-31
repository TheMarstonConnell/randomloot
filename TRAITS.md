# Making Traits

Every trait is a JSON file, the mod's own included. A datapack can add traits, change or remove the mod's, and set how often each one rolls. `/reload` picks up changes, and the server sends its traits to every player.

New to this? [Trait Building Blocks](TRAIT_BLOCKS.md) lists everything a trait can do in plain words, with an example of each.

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
      "target": "target",
      "chance": { "base": 0.25, "per_level": 0.25, "operation": "add_value" },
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

Players and servers can also switch traits off with `disabledTraits` in the config file, yours included: `disabledTraits = ["explode", "mypack:frostbite"]`.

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

`per_level` adds unless you give it an `operation`, the same three that Minecraft's attributes have. With a `base` of 4 and a `per_level` of 0.5:

| `operation` | What each level does | Levels 1 to 4 |
|---|---|---|
| `add_value` | Adds the number. | 4, 4.5, 5, 5.5 |
| `add_multiplied_base` | Adds that share of the base. | 4, 6, 8, 10 |
| `add_multiplied_total` | Multiplies what the last level had by 1 plus the number. | 4, 6, 9, 13.5 |

A negative number makes it shrink: `-0.5` with `add_multiplied_total` halves it each level. `min` and `max` keep it in bounds.

For several at once, make `per_level` a list of up to 16. As with attributes, the order in the list does not matter: first everything that adds, then the shares of that sum, then the multiplying. This gives 4, 7.5, 12, and stops at 20:

```json
"amount": {
  "base": 4,
  "per_level": [
    { "amount": 1 },
    { "amount": 0.5, "operation": "add_multiplied_base" }
  ],
  "max": 20
}
```

### Numbers that follow the game

A field marked ↑ can also follow something in the game while it is played. This adds a point of damage for every 2 missing hearts, up to 5:

```json
"amount": { "from": "missing_health", "times": 0.25, "max": 5 }
```

| Field | What it is |
|---|---|
| `from` | What to follow, from the table below. |
| `power` ↑ | What to raise it to first. Default 1; `-1` is one divided by it. |
| `times` ↑ | What to multiply it by. Default 1. |
| `plus` ↑ | What to add after that. Default 0. |
| `min` ↑, `max` ↑ | The least and the most it can become. |

These four take only the forms of the section above, not another `from`.

| `from` | What it follows |
|---|---|
| `health`, `max_health`, `missing_health` | The holder's health, in half hearts. |
| `health_share` | The holder's health from 0 to 1. |
| `hunger` | The holder's food, from 0 to 20. |
| `armor`, `experience_level` | The holder's armor points or levels. |
| `height`, `light` | The height the holder is at, or the light there (0 to 15). |
| `fall_distance` | How far the holder is falling, or with `land`, how far they fell. |
| `durability`, `durability_used` | The points the gear has left, or the share it has used, from 0 to 1. |
| `trait_level` | The trait's level, counting from 1. With `trait`, the level of another trait on the same gear, or 0 without it. |
| `trait_pieces` | How many pieces the holder has in use, held and worn, with this trait, or with the one named by `trait`. |
| `trait_levels` | The levels of that trait on all those pieces, added up. |
| `random` | A new number from 0 to 1 each time. |
| `target_crowd` | How many more of the target's kind are within `radius` (8, at most 64) of it. |
| `nearby_monsters`, `nearby_players`, `nearby_entities` | How many are within `radius` (8, at most 64) of the holder, who does not count. |
| `counter` | One of the trait's [counters](#counters), named by `counter`. One that counts `per_type` needs `per_type` here too, and gives the number for the target's kind. |
| `damage` | With `hit`, `critical_hit`, `hurt` and `shield_block`: the damage dealt, about to be taken, or blocked. |
| `amount` | How much of the event there was: the damage, the blocks fallen with `land`, the items of a `pickup`, `trade` or `fish`, the experience of an orb, the new level with `level_up`, the share of health left with `low_health`, or the number given to a `custom` event. Otherwise 0. |
| `gear_level` | The level of the gear itself. |
| `target_health`, `target_max_health`, `target_missing_health`, `target_health_share`, `target_armor`, `target_distance` | The same for the other entity, or how far away it is. With the events that [have one](#whom-it-happens-to). |

A number stops at 0 where a negative one makes no sense, a chance stays from 0 to 1, and a radius or distance stops at 64 blocks, or 16 where the effect looks at every block in it. `stat_boost` can follow the game on tools only, and then changes the mining speed of whoever holds it; use `attribute` for armor. The `interval` of a `count` on `hold` and the bounds in the table above cannot.

Some settings stay on gear as they were when it was made, such as `break_blocks` with `keep_size`, which Veiny uses. That is only so for a plain number: one that grows or follows the game always comes from the file.

### Placeholders

`{seconds}` in a description shows the number from the trait's effects, at the gear's level. With several effects, the first one that sets the field is used; `{1.seconds}` asks the second effect, counting from 0.

| Write | To show |
|---|---|
| `{share}` | `0.25` |
| `{share:percent}` | `25` (add your own %) |
| `{chance:percent.1}` | `0.5`, a percentage with one decimal |
| `{distance:.1}` | `8.0`, always one decimal |
| `{tier:roman}` | `II` |
| `{amount_max}` | the `max` of an `amount` that follows the game; also `_times`, `_plus` and `_min` |
| `{0.1.seconds}` | the field of the second effect inside a [group](#groups) that comes first |

`apply_effect` and `change_effects` also offer `{effect}`, the potion effect's name, and `apply_effect` offers `{tier}`, its strength starting at 1.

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

Most effects can happen on any event. Say when with `on`, to whom with `target`, and add any conditions. The ones with a usual event need no `on`: they do what the mod's own traits do unless you change it. The mod's own traits and the examples here write `on` and `target` out anyway, so you can see what there is to change.

This one strikes everyone near the wearer with lightning when they are hurt at night:

```json
{
  "type": "summon",
  "entity": "minecraft:lightning_bolt",
  "on": "hurt",
  "target": "nearby_entities",
  "radius": 6,
  "when": "night",
  "charge": 5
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
| `shield_block` | The holder's shield stops damage. |
| `jump` | The holder jumps. |
| `land` | The holder touches the ground again, after any fall damage. |
| `sneak`, `unsneak` | The holder starts or stops sneaking. |
| `eat` | The holder finishes eating or drinking. |
| `equip` | The holder takes the gear in hand or puts it on. Not on joining the world. |
| `critical_hit` | A melee hit was a critical one. Comes after `hit`. |
| `low_health` | The holder's health drops below `health_below` (0.3 ↑, a share from 0 to 1). Once each time it drops past the line. |
| `death` | The holder is about to die, after any totem. If the effects leave them with health, for example with `give`, they live. `/kill` and the void still kill. |
| `item_break` | The gear is about to break. If the effects repair it, for example with `give`, it does not. Players only. |
| `level_up` | The gear gains a level. |
| `pickup` | The holder picks up an item. |
| `pickup_experience` | The holder picks up an experience orb. |
| `enter_biome`, `enter_dimension` | The holder comes into another one. Not on joining the world. |
| `sleep` | The holder gets up after a full sleep. |
| `fish` | The holder reels in a catch. |
| `breed` | The holder breeds two animals. |
| `trade` | The holder trades with a villager or wandering trader. |
| `custom` | Somebody runs `/randomloot trigger`. See [custom events](#custom-events). |

`on` can be a list. Gear answers a right-click once, so two traits that use right-clicks never share gear. A block's own right-click, such as opening a chest, comes first.

#### Custom events

`/randomloot trigger <players> <name> [amount]` sets off every effect with `"on": "custom"` and that name as its `custom_event`, on the gear those players hold and wear. Anything that can run a command can do it: a function, a command block, an advancement's reward or a quest mod. The command needs the same permission as `/give`. This one heals by the number given:

```json
{
  "type": "give",
  "what": "health",
  "on": "custom",
  "target": "holder",
  "custom_event": "mypack:blessing",
  "amount": { "from": "amount" }
}
```

### Whom it happens to

| Field | What it is |
|---|---|
| `target` | `holder`, `target` (whoever was hit or killed, hurt or killed the holder, struck the shield, traded with them, or the child of a `breed`, or its parent if there is an egg), `nearby_monsters`, `nearby_players` or `nearby_entities`. The nearby ones never include the holder. The default is `target` for `hit`, `critical_hit` and `kill`, and otherwise `holder`. `target` works with `hit`, `critical_hit`, `kill`, `hurt`, `shield_block`, `death`, `breed` and `trade`. |
| `radius` ↑ | How far a nearby target reaches, in blocks. An effect with a `radius` of its own uses the same number for both, unless you call this one `target_radius`. |
| `nearby_type` | Entity ids or `#tags`: only nearby entities of these kinds. |
| `cost` ↑ | Durability the gear pays each time the effect does something. Default 0. |
| `charge` ↑ | Whole seconds the gear needs to charge up before the effect can happen again. Unlike a `cooldown`, it is saved on this one piece of gear, which shows how full it is, unless the number follows the game. One effect of a trait can have it, and a group counts as one. |
| `within` ↑ | The effect only happens if its event did so in the last so many whole seconds too, which makes a combo. The gear remembers when, and shows whether it is ready. Not together with `charge`, and also for one effect of a trait. |

### Conditions

Every effect takes these, with a few exceptions: `change_durability` takes only `chance`, `when` and `requirements`, `stat_boost` only a `when` that the player's own game can check, such as `crouching` or `owner`, and only in a trait for tools, and `attribute` only `when` and `requirements`. All of them have to hold.

| Field | What it is |
|---|---|
| `chance` ↑ | From 0 to 1. Default 1. |
| `cooldown` ↑ | Seconds before the effect can happen again for the same player, on any of their gear. It starts when the effect does something, and a restart or `/reload` clears it. |
| `interval` ↑ | With `hold`: seconds between runs. |
| `every` ↑ | Only every so many times that all the other conditions hold: `10` is every 10th hit. Counted on the gear. Not with `hold`. `every_tooltip` adds a line to the gear, where `{count}` is how many times it has been, and `{percent}` how far along that is. |
| `when` | A state, a [question](#asking-more-with-when), or a list that must all hold. The states are `always`, `crouching`, `standing` (not crouching), `sprinting`, `airborne`, `full_health`, `owner` (the first to get the gear), `on_fire`, `in_water`, `underwater`, `in_rain`, `day`, `night`, `clear`, `raining`, `thundering` and [`first_of_set`](#sets-of-gear). |
| `target_type` | With an event that has a `target`: only when the other entity is one of these ids or `#tags`. |
| `block_type` | Only for these block ids or `#tags`: the block broken or clicked, and for other events the one the holder stands on. |
| `requirements` | Any vanilla [loot condition](https://minecraft.wiki/w/Predicate). `this` is the holder and `target_entity` is the other entity. |

`requirements` uses the same format as a loot table's `condition`. This one only lets skeletons through:

```json
"requirements": {
  "type": "minecraft:entity_properties",
  "entity": "target_entity",
  "predicate": { "minecraft:entity_type": "#minecraft:skeletons" }
}
```

#### Asking more with `when`

Wherever `when` takes a state, it also takes an object with one of these:

| Write | Holds when |
|---|---|
| `{ "from": "hunger", "at_least": 10 }` | A [number of the game](#numbers-that-follow-the-game) is in bounds. The bounds are `at_least`, `at_most`, `above` and `below`, one or more of them, and can grow with the level. |
| `{ "not": … }` | What is inside does not hold. |
| `{ "any_of": [ … ] }` | At least one of the list holds. |
| `{ "all_of": [ … ] }` | All of the list hold. |
| `{ "chance": 0.5 }` | A roll succeeds. |
| `{ "has_trait": "veiny" }` | The same piece of gear also has that trait. |
| `{ "most_counted": "kills" }` | With an event that has a `target`: it is of the kind that a [counter](#counters) with `per_type` is highest for. |
| `{ "biome": "#minecraft:is_ocean" }` | The holder is in one of these biome ids or `#tags`. |
| `{ "dimension": "minecraft:the_nether" }` | The holder is in one of these dimensions. |
| `{ "item_type": "minecraft:cod" }` | With `eat`, `pickup`, `fish` and `trade`: the item is one of these ids or `#tags`. Of several caught at once, the first. |
| `{ "target": "full_health" }` | With an event that has a `target`: the other entity is in one of the states above, except `owner` and `first_of_set`. After a hit, `full_health` is about before it landed. |
| `{ "holder": "full_health" }` | The holder is. The same as the state by itself. |
| `{ "target_type": … }`, `{ "block_type": … }`, `{ "requirements": … }` | The condition of that name holds. |

This one needs the holder to be sneaking or below half health, and not in water:

```json
"when": [
  { "any_of": ["crouching", { "from": "health_share", "below": 0.5 }] },
  { "not": "in_water" }
]
```

This one kills a target with a fifth of its health left, and a little more each level. A description can show the number as `{when_at_most:percent}`, or as `{when_0_at_most:percent}` if it is the first of a list. `above` leaves out a target that the hit itself killed:

```json
{
  "type": "bonus_damage",
  "on": "hit",
  "target": "target",
  "amount": 1000000,
  "when": { "from": "target_health_share", "above": 0, "at_most": { "base": 0.2, "per_level": 0.05, "operation": "add_value" } }
}
```

With a nearby `target`, `when` still asks about the one the event is about, not about each one nearby.

#### Sets of gear

`trait_pieces` counts the gear in use with a trait, which makes a bonus for a set. Every piece with the trait answers an event such as `jump` or `hurt`, so three pieces would give the bonus three times. `first_of_set` lets only one of them do it:

```json
{
  "type": "apply_effect",
  "on": "hold",
  "target": "holder",
  "interval": 1,
  "when": ["first_of_set", { "from": "trait_pieces", "at_least": 3 }],
  "effect": "minecraft:resistance",
  "seconds": 2
}
```

Traits that are switched off do not count. If a trait asks about one that no pack has, the server log says so.

An effect never sets itself off again. If armor hurts an attacker whose armor does the same, each strikes once.

### Effects for any event

These work with any `on`, except where it says so. One with a usual event needs none.

| Type | What it does | Its fields | Usual `on` |
|---|---|---|---|
| **To anyone** | | | |
| `apply_effect` | Gives a potion effect. | `effect`, `seconds` ↑, `amplifier` ↑ (0), `ambient` (false), `particles` (false), `only_if_absent` (false) | |
| `change_effects` | [Changes the potion effects](#changing-potion-effects) they have. | `effect` or `kind` (all of them), `multiply` ↑ (1), `add_seconds` ↑ (0), `add_levels` ↑ (0), `max` ↑ (600 seconds) | |
| `give` | [Gives](#giving-and-taking) health, food, experience, fire or durability, or takes food, experience or durability. | `what`, `amount` ↑, `share` ↑ of the weapon's damage, `keep_amount` (false: gear keeps the amount it was made with) | |
| `launch` | Throws in a [direction](#directions). | `direction` (`away`), `strength` ↑, `lift` ↑ (0.3 for `away`, else 0) | |
| `teleport` | Teleports in a [direction](#directions), to ground with room to stand. | `direction` (`look`), `distance` ↑, `into_blocks` (false), `cost` ↑ (10) | `use` |
| `particles` | Shows particles. | `particle`, such as `{ "type": "minecraft:crit" }` | |
| `play_sound` | Plays a sound. | `sound`, `volume` ↑ (1), `pitch` ↑ (1) | |
| `summon` | Spawns any entity, or throws it in a [direction](#directions). A `minecraft:lightning_bolt` strikes the target, and nobody else. | `entity`, `direction`, `strength` ↑ (1), `power` ↑ of a `minecraft:fireball` (1, at most 64), `keep_cost` (false: gear keeps the cost it was made with) | |
| `message` | Says something to a player. | `text` (a string, a [text component](https://minecraft.wiki/w/Text_component_format), or a list to pick one of), `whisper` (false) | |
| `run_function` | Runs an `.mcfunction`, as and at the target. | `function` | |
| `explode` | Explodes at the block, or at the target. | `power` ↑ (4, at most 128) | `block_break` |
| **Damage to anyone but the holder** | | | |
| `bonus_damage` | Deals extra damage. With `hurt` or `shield_block` it is thorns damage. | `share` ↑ of the weapon's damage, `amount` ↑, or both | |
| **Blocks** | | | |
| `break_blocks` | Breaks more blocks in a [shape](#shapes-of-blocks). | `shape`, its size, `blocks`, `except`, `max` ↑ (64), `keep_size` (false: gear keeps the size it was made with) | `block_break` |
| `change_blocks` | Turns blocks [into another](#changing-blocks). | `into`, and which blocks in a [shape](#shapes-of-blocks) (any but air) | |
| `place_block` | Places a block. A `minecraft:fire` or `minecraft:soul_fire` is lit, and lights campfires and candles too. | `block`, `wall_block`, `cost` ↑ (1) | `use_on_block`, crouching |
| `bone_meal` | Grows one plant out of a [shape](#shapes-of-blocks). With `hold` it needs an `interval` of at least 0.5 seconds. | `radius` ↑ (5), `blocks` (`#randomloot:naturalist_targets`) | `hold` |
| `highlight_blocks` | Makes blocks in a [shape](#shapes-of-blocks) glow through walls. | `blocks`, `radius` ↑ (10), `seconds` ↑ (5) | `hold` |
| **Items** | | | |
| `drop` | Drops something at the block, or at the target. | `item` and `count` ↑ (1), or `loot_table` | |
| `pull_items` | Pulls items to the holder, from around the block, or the target. Those of a broken block or a kill get a moment to drop. | `radius` ↑, `items` (any), `speed` ↑ (0.15), or `instant` (false) | `hold` |
| **The holder and their gear** | | | |
| `count` | Changes a [counter](#counters). Always happens to the `holder`. | `counter`, `add` ↑ (1) or `set` ↑, `max` ↑, `expires_after` ↑ (never), `per_type` (false), `tooltip`, `tooltip_zero` | |
| **Several at once** | | | |
| `run_all` | Does all of the [effects inside it](#groups). Has no `target`. | `effects` | |
| `pick_one` | Does one of the [effects inside it](#groups). Has no `target`. | `effects` | |

- **Crouching:** the ones marked so have `when` set to `crouching` on their usual event. Set `when` to change that. On any other event they start out without it.
- **Which block:** the one broken or clicked. For another event, or another target, it is the one that they stand on, and `place_block` then puts its own on top.
- **To the holder:** `teleport`, `break_blocks`, `bone_meal` and `highlight_blocks` happen to the holder unless you set a `target`, on every event. The holder is still the one who breaks and places blocks.
- **Weapon damage:** a `share` is of the gear's own damage, or for armor, of whatever the holder has in hand.

- **Limits:** a distance or radius is at most 64 blocks, and the radius of `break_blocks`, `change_blocks`, `bone_meal` and `highlight_blocks` at most 16. One run changes at most 4,096 blocks. A trait that asks for more is refused.
- **Protection:** these effects never break, place or change blocks where the player may not, such as in spawn protection or outside the world border, and do nothing for a mob that has the gear. Mining effects do break blocks with contents, such as chests, and the contents drop as usual. Explosions, fireballs and functions follow their own rules.

#### Giving and taking

`give` changes the `what` of whomever it happens to:

| `what` | `amount` |
|---|---|
| `health` | Half hearts to heal. Or a `share` of the weapon's damage, or both. To hurt somebody, use `bonus_damage`. |
| `food` | Points of food, from 0 to 20 in all. Less than 0 takes some away. Players only. |
| `experience` | Points of experience, which can also be less than 0. Players only. |
| `fire` | Seconds to burn. 0 puts the fire out. |
| `durability` | Points to repair the gear by. Less than 0 wears it down. The `target` has to be `holder`. |

A description can show how much faster a trait with a negative `durability` wears the gear as `{rate:.1}`: 1.5 for a chance of half to lose one more point.

A `message` with `whisper` is gray, and a player gets no more of them a minute than the server's config allows Living.

#### Changing potion effects

`change_effects` is about one `effect`, all of a `kind` (`beneficial`, `harmful` or `neutral`), or without either, every potion effect they have.

- `multiply` changes the time that is left. 0 ends the effect. With `hold` and no `interval`, the effect runs down slower or faster instead: at 2 it lasts twice as long.
- `add_seconds` and `add_levels` can be less than 0. An effect that has no time or level left ends. With `hold` they need an `interval` of at least 0.5 seconds.
- `max` is how long making it longer can get it, in seconds. What is already longer stays.
- One without an end keeps going, but can change its level or be ended.

This makes what a player eats cure half of every harmful effect:

```json
{ "type": "change_effects", "on": "eat", "target": "holder", "kind": "harmful", "multiply": 0.5 }
```

#### Directions

`launch`, `teleport` and `summon` take a `direction`:

- `look` is where the one it happens to looks.
- `away` is from the holder to the target, so the holder cannot be the one it happens to. `launch` only takes the sideways part, and `lift` adds the rest.
- `up` and `down` are what they say.

A negative `strength` pulls instead. A `summon` with a direction starts just in front of the holder, who counts as the one who threw it. This throws a snowball at whoever hits you:

```json
{
  "type": "summon",
  "on": "hurt",
  "target": "target",
  "entity": "minecraft:snowball",
  "direction": "away",
  "strength": 1.5
}
```

A `minecraft:fireball` always needs a direction.

`teleport` `down` can take `into_blocks`. It then does not look for ground: it stops all movement and sinks in partly, or all the way through a floor with room under it.

#### Changing blocks

`change_blocks` takes the block of the event, and with a `radius` those around it. Any other [shape](#shapes-of-blocks) works too: Frozen turns a `disc` of water `below` you into frosted ice. This one turns stone to gold where you click:

```json
{
  "type": "change_blocks",
  "on": "use_on_block",
  "target": "holder",
  "blocks": "minecraft:stone",
  "into": "minecraft:gold_block",
  "radius": 1,
  "max": 5,
  "cost": 10
}
```

It never touches a block with contents such as a chest, one that cannot be broken such as bedrock, or a place where the player may not build. With `block_break`, the broken block still drops, and what it changes into appears where it was.

#### Counters

A counter is a whole number that a trait remembers on the gear. `count` changes it, and the trait's other effects read it with `"from": "counter"`. It never goes below 0 or above `max`. With `expires_after`, it goes back to 0 that many seconds after the last count. `tooltip` adds a line to the gear, where `{count}` is the number and [placeholders](#placeholders) work too. `tooltip_zero` replaces it at 0.

This trait builds up a charge by sneaking, up to 5, and spends it on the next hit:

```json
"effects": [
  { "type": "count", "on": "hold", "target": "holder", "when": "crouching", "interval": 1,
    "counter": "charge", "max": 5, "tooltip": "Charge: {count}" },
  { "type": "bonus_damage", "on": "hit", "target": "target", "amount": { "from": "counter", "counter": "charge", "times": 2 } },
  { "type": "count", "on": "hit", "target": "holder", "counter": "charge", "set": 0 }
]
```

Effects run in the order they are listed, so the hit deals its damage before the charge is reset. With `hold`, `count` and anything with `within` need an `interval` of at least 0.5 seconds. Each count interrupts the block the player is mining, so add a condition such as `crouching`.

With `per_type`, it counts each kind of entity apart. `{most}` in the tooltip is then the kind with the highest number, which is also what `{count}` shows. This is Nemesis, with more damage to what the weapon has killed most:

```json
"effects": [
  { "type": "bonus_damage", "on": "hit", "target": "target", "share": 0.05, "when": { "most_counted": "kills" } },
  { "type": "count", "on": "kill", "target": "holder", "counter": "kills", "per_type": true,
    "tooltip": "{most} +{share:percent}%", "tooltip_zero": "No nemesis yet" }
]
```

#### Groups

`run_all` does all its effects behind one set of conditions, so they share one roll of the chance. `pick_one` does one of them at random; give each a `weight` ↑ (default 1) to make some more likely. At least one has to be above 0.

```json
{
  "type": "pick_one",
  "on": "hit",
  "chance": 0.2,
  "effects": [
    { "type": "give", "what": "fire", "target": "target", "amount": 4, "weight": 3 },
    { "type": "summon", "target": "target", "entity": "minecraft:lightning_bolt" },
    { "type": "give", "what": "health", "target": "holder", "amount": 2 }
  ]
}
```

The effects inside take no `on` of their own, but do take a `target`, a `cost` and conditions. An effect that `pick_one` picks does nothing if its own conditions do not hold. Groups can hold groups and every other effect of the table above.

#### Shapes of blocks

`break_blocks`, `change_blocks`, `bone_meal` and `highlight_blocks` all choose their blocks the same way:

- `shape` is one from the table. Only `break_blocks` needs it; the others use `box`.
- `center` is where it starts: `block` (the one the event is about, or else the one somebody stands on), `feet`, or `below` (under the feet, also in the air). `bone_meal` and `highlight_blocks` start at `feet`, the others at `block`.
- `blocks` and `except` are ids or `#tag`s.
- `max` ↑ is the most blocks at once, nearest first: 64 for `break_blocks` and `change_blocks`, and at most 4096.
- `keep_size` lets gear keep the size it was made with.

| `shape` | Which blocks | Its size |
|---|---|---|
| `vein` | Connected blocks, of the same kind unless you set `blocks`. | `reach` ↑ (5), in steps |
| `tree` | Connected blocks, up and sideways only. `blocks` is `#minecraft:logs` if left out. | `reach` ↑ (32), in steps |
| `area` | A square in front of the player. | `radius` ↑ (1, which is 3x3, at most 16) and `depth` ↑ (1) in layers |
| `line` | Straight ahead, past the first block. | `length` ↑ (5) |
| `box` | All around. | `radius` ↑ (0 for `change_blocks`, 1 for `break_blocks`, 5 for `bone_meal`, 10 for `highlight_blocks`, at most 16) |
| `disc` | A flat, round layer. | `radius` ↑, the same |

Without `blocks`, `break_blocks` takes whatever the tool is right for. Each block it breaks costs a point of durability. Blocks that cannot be broken, such as bedrock, stay, and so do flowing water and lava with `change_blocks`. Unless the event is `block_break`, the first block breaks too. Add `"when": "crouching"` to let players choose, as Veiny and Excavator do.

### Changing the hit and the drops

These change the damage or the drops themselves. They need an `on`, take the [conditions](#conditions), and cannot be in a group.

| Type | `on` | What it does | Its fields |
|---|---|---|---|
| `change_damage` | `hit`, `hurt` | Changes the damage of the hit: less the share `reduce`, times `multiply`, plus `add`, and then no more than `max`. | `reduce` ↑ (0), `multiply` ↑ (1), `add` ↑ (0), `max` ↑, `sound`, and with only `hurt`, `damage_type` (a `#tag`) |
| `change_drops` | `block_break`, `kill` | Changes each item that drops: into another one, or what it `smelted` into, and how many. | `with` or `smelted`, `times` ↑ (1: `1.5` of one item is one or two, 0 is nothing), `items`, `except` |

`items` and `except` take an item id or `#tag`, or a list of them. This one gives a chance of double drops from ores, which grows with the level:

```json
{
  "type": "change_drops",
  "on": "block_break",
  "block_type": "#c:ores",
  "chance": { "base": 0.1, "per_level": 0.1, "operation": "add_value" },
  "times": 2,
  "except": "#c:ores"
}
```

- **Damage** is what is left after armor and enchantments. With `hit` it only covers melee hits with the gear, each mob of a sweep on its own, and not the bonus damage of other effects. With `hurt`, `/kill` and the void always get through.
- **Order:** drops go through the effects one after another. What a `drop` adds is not one of them.
- **Placed blocks count too.** Multiplying a block that drops itself lets players copy it, which is why the example leaves out the ore that Silk Touch drops.
- **Left alone:** items with data of their own, such as a full shulker box or an enchanted bow, and whatever a mob or player wore or carried.
- **Limit:** one effect makes at most 64 stacks of one drop. All of the gear's effects together make at most 64 for each stack the block or mob dropped, plus 64 more, and one that would go over that changes nothing.

### Effects tied to something

| Type | What it does | Its fields | When |
|---|---|---|---|
| `attribute` | Changes an attribute of the holder, such as reach or speed. | `attribute`, `amount` ↑, `operation` (`add_value`), `fluctuates` ↑ | In use, while its `when` holds |
| `change_durability` | Changes the durability the gear is about to lose. | `reduce` ↑, `multiply` ↑, `add` ↑ and `max` ↑, as for [`change_damage`](#changing-the-hit-and-the-drops) | In use, while its `when` holds |
| `stat_boost` | Raises mining speed, or armor's defense. | `share` ↑ | Always, or on tools while its `when` holds |

None of them can be in a group.

`change_durability` is about every cost, whether from mining, hitting, taking damage or an effect's own `cost`. Part of a point is the chance of a whole one, so `"reduce": 0.2` saves one point in five. `"reduce": 1` makes the gear unbreakable.

`attribute` takes the id of any attribute, also one another mod adds, such as `minecraft:block_interaction_range`, `minecraft:step_height` or `minecraft:max_health`. `operation` is `add_value`, `add_multiplied_base` or `add_multiplied_total`, as in vanilla. It lasts while the gear is in use and its `when` and `requirements` hold, so it takes no `chance`, `interval`, `cooldown` or `every`. Worn pieces add up. With `fluctuates`, the bonus keeps changing: every so many seconds it is another part of `amount`, or nothing, and the gear shows how much.

A share is a fraction: `0.25` is 25%. A `cost` is in durability points. `blocks` and `except` take one block id or `#tag`, or a list of them.

A few special effects remember something on the gear, such as Combo's timer. Two that use the same storage cannot be in one trait, and the log says so.

## When something is wrong

A file with a mistake is skipped, and the server log names the file, the pack and the field, for example `effects[0].seconds is missing`. Everything else still loads. If the broken file replaces one of the mod's traits, the mod's own version stays in play.

Some mistakes only show in game:

- A `run_function` that names a missing function does nothing, and costs nothing.
- `requirements` that ask about an entity other than `this` or `target_entity` never pass.
- An effect whose event the gear never sees does nothing, such as `hurt` on a sword.
