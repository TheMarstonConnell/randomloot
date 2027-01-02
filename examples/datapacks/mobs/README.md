# Mob Traits

An example datapack for Random Loot: 26 traits, each based on a vanilla mob. Copy whichever is closest to what you want to make. [Making Traits](../../../TRAITS.md) explains every field.

To try it, copy this `mobs` folder into `<world>/datapacks/` and run `/reload`. It is made for Minecraft 26.4. Then hold some gear and run, for example:

```
/randomloot give sword
/randomloot trait add mobs:creeper
```

Cases can roll these traits too. To craft one, use an Addition Template in a smithing table with the items below.

The explosions of `creeper` and the basalt of `strider` change the world.

| Trait | In game | Gear | Recipe | Events | Effects |
|---|---|---|---|---|---|
| [`armadillo`](data/mobs/randomloot/trait/armadillo.json) | Armadillo's Curl | chestplate, leggings | 4 armadillo scute | `hurt` | `change_damage` |
| [`bat`](data/mobs/randomloot/trait/bat.json) | Bat's Echo | helmet | 16 pointed dripstone | `sneak` | `run_all`, `apply_effect`, `play_sound` |
| [`breeze`](data/mobs/randomloot/trait/breeze.json) | Breezy | boots | 2 breeze rod | `sneak`, `hurt` | `run_all`, `launch`, `particles`, `play_sound`, `change_damage` |
| [`cat`](data/mobs/randomloot/trait/cat.json) | Cat's Hiss | armor | 16 cod | `hold` | `launch` |
| [`chicken`](data/mobs/randomloot/trait/chicken.json) | Chicken's Flutter | chestplate | 16 egg | `hold` | `apply_effect`, `run_all`, `drop`, `play_sound` |
| [`cow`](data/mobs/randomloot/trait/cow.json) | Cow's Comfort | helmet | 1 milk bucket | `eat` | `change_effects` |
| [`creeper`](data/mobs/randomloot/trait/creeper.json) | Creeper's Fuse | weapons | 16 gunpowder | `hold`, `hit` | `run_all`, `count`, `play_sound`, `explode` |
| [`dolphin`](data/mobs/randomloot/trait/dolphin.json) | Dolphin's Grace | leggings, boots | 2 nautilus shell | `hold` | `apply_effect` |
| [`ender_dragon`](data/mobs/randomloot/trait/ender_dragon.json) | Dragon's Breath | hand held | 4 dragon breath | `use` | `summon`, `play_sound` |
| [`enderman`](data/mobs/randomloot/trait/enderman.json) | Enderman's Dodge | armor | 8 popped chorus fruit | `hurt`, `low_health` | `change_damage`, `teleport` |
| [`evoker`](data/mobs/randomloot/trait/evoker.json) | Evoker's Totem | chestplate | 1 totem of undying | `death` | `run_all`, `give`, `apply_effect`, `particles`, `play_sound` |
| [`frog`](data/mobs/randomloot/trait/frog.json) | Frog's Tongue | hand held | 8 lily pad | `use` | `launch`, `play_sound` |
| [`goat`](data/mobs/randomloot/trait/goat.json) | Goat's Ram | weapons | 1 goat horn | `hit` | `run_all`, `bonus_damage`, `launch`, `play_sound` |
| [`horse`](data/mobs/randomloot/trait/horse.json) | Horse's Gallop | leggings, boots | 1 saddle | - | `attribute` |
| [`iron_golem`](data/mobs/randomloot/trait/iron_golem.json) | Golem's Swing | weapons | 8 poppy | `hit` | `run_all`, `launch`, `play_sound` |
| [`piglin`](data/mobs/randomloot/trait/piglin.json) | Piglin's Bargain | weapons | 4 gilded blackstone | `kill` | `run_all`, `drop`, `play_sound` |
| [`shulker`](data/mobs/randomloot/trait/shulker.json) | Shulker's Lift | weapons | 1 shulker shell | `hit` | `apply_effect` |
| [`skeleton`](data/mobs/randomloot/trait/skeleton.json) | Skeleton's Aim | weapons | 32 arrow | `use` | `summon`, `play_sound` |
| [`slime`](data/mobs/randomloot/trait/slime.json) | Slime's Bounce | boots | 8 slime ball | `land`, `hurt` | `run_all`, `launch`, `play_sound`, `change_damage` |
| [`sniffer`](data/mobs/randomloot/trait/sniffer.json) | Sniffer's Nose | shovel | 2 torchflower | `block_break` | `run_all`, `drop`, `play_sound` |
| [`spider`](data/mobs/randomloot/trait/spider.json) | Spider's Web | weapons | 4 cobweb | `hit` | `place_block` |
| [`strider`](data/mobs/randomloot/trait/strider.json) | Strider's Step | boots | 8 warped fungus | `hold` | `change_blocks` |
| [`warden`](data/mobs/randomloot/trait/warden.json) | Warden's Boom | weapons | 4 echo shard | `hit` | `run_all`, `bonus_damage`, `launch`, `particles`, `play_sound` |
| [`witch`](data/mobs/randomloot/trait/witch.json) | Witch's Brew | weapons | 4 fermented spider eye | `hit` | `pick_one`, `apply_effect` |
| [`wolf`](data/mobs/randomloot/trait/wolf.json) | Wolf Pack | weapons | 16 bone | `hit`, `kill` | `apply_effect`, `give` |
| [`zombie`](data/mobs/randomloot/trait/zombie.json) | Zombie's Hunger | helmet | 32 rotten flesh | `eat` | `change_effects`, `give` |
