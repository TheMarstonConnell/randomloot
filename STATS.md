# Statistics

Random Loot keeps these numbers for every player. They are on the game's own Statistics screen (pause menu > Statistics > General), listed together under "Random Loot".

Each one is also a scoreboard criterion, `minecraft.custom:randomloot.<id>`. For example, this shows everyone's opened cases in the sidebar:

```
/scoreboard objectives add cases minecraft.custom:randomloot.cases_opened
/scoreboard objectives setdisplay sidebar cases
```

A scoreboard starts at 0 when it is created and counts from there. It holds whole numbers, so goodness reads 100 times and damage 10 times what the Statistics screen shows.

| Stat | id | What it tracks |
|------|----|----------------|
| Random Loot: Cases Opened | `cases_opened` | Loot Cases you have opened by hand. |
| Random Loot: Next Case Goodness | `next_goodness` | The goodness your next case will roll. It rises with every case you open. |
| Random Loot: Best Gear Goodness | `best_goodness` | The highest goodness of any gear you have pulled from a case or leveled up. |
| Random Loot: Pickaxes Found | `pickaxes_found` | Pickaxes pulled from your cases. |
| Random Loot: Axes Found | `axes_found` | Axes pulled from your cases. |
| Random Loot: Shovels Found | `shovels_found` | Shovels pulled from your cases. |
| Random Loot: Swords Found | `swords_found` | Swords pulled from your cases. |
| Random Loot: Helmets Found | `helmets_found` | Helmets pulled from your cases. |
| Random Loot: Chestplates Found | `chestplates_found` | Chestplates pulled from your cases. |
| Random Loot: Leggings Found | `leggings_found` | Leggings pulled from your cases. |
| Random Loot: Boots Found | `boots_found` | Boots pulled from your cases. |
| Random Loot: Traits Found | `traits_found` | Traits that were already on the gear you pulled from cases. |
| Random Loot: Gear XP Earned | `gear_xp` | XP your gear has earned while you used it. |
| Random Loot: Gear Levels Gained | `gear_levels` | Levels your gear has gained, all pieces together. |
| Random Loot: Highest Gear Level | `highest_level` | The highest level any of your gear has reached. |
| Random Loot: Traits Learned | `traits_learned` | Bonus traits, or trait levels, your gear rolled by leveling up. |
| Random Loot: Traits Added | `traits_added` | Traits, or trait levels, you added with an Addition Template. |
| Random Loot: Traits Removed | `traits_removed` | Traits you took off with a Subtraction Template. |
| Random Loot: Blocks Mined | `blocks_mined` | Blocks you mined with a Random Tool. |
| Random Loot: Extra Blocks Broken | `extra_blocks` | Further blocks that traits such as Veiny and Excavator broke for you. |
| Random Loot: Blocks Placed by Traits | `blocks_placed` | Blocks you placed, or fires you lit, with a trait. |
| Random Loot: Prospector Finds | `minerals_found` | Times Prospector turned up bonus minerals. |
| Random Loot: Hits Landed | `hits_landed` | Melee hits you landed with a Random Tool. |
| Random Loot: Kills | `kills` | Mobs and players you killed with a Random Tool in hand. |
| Random Loot: Damage Dealt | `damage_dealt` | Melee damage you dealt with a Random Tool in hand. |
| Random Loot: Damage Taken in Armor | `damage_taken` | Damage you took while wearing Random Armor. |
| Random Loot: Damage Prevented | `damage_prevented` | Damage that armor traits such as Bulwark and Featherweight spared you. |
| Random Loot: Durability Saved | `durability_saved` | Durability that traits such as Unbreaking kept your gear from losing. |
| Random Loot: Durability Mended | `durability_mended` | Durability that traits such as Living gave back to your gear. |
| Random Loot: Executions | `executions` | Finishing blows Executioner dealt for you. |
| Random Loot: Lightning Strikes | `lightning_strikes` | Lightning bolts that traits such as Charged called down. |
| Random Loot: Fireballs Thrown | `fireballs_thrown` | Fireballs you threw with a trait such as Flame Thrower. |
| Random Loot: Void Teleports | `teleports` | Teleports you made with a trait such as Void-Touched. |
| Random Loot: Bees Released | `bees_released` | Bees that traits such as Hailey's Wrath sent out. |

Cases opened and next case goodness count every case you have ever opened. The rest start counting from the version of the mod that added them.

