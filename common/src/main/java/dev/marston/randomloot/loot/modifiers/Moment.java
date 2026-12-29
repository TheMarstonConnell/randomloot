package dev.marston.randomloot.loot.modifiers;

/** An event as one trait sees it: everything a number or a condition can depend on. */
record Moment(Trait trait, TraitEvent event) {
}
