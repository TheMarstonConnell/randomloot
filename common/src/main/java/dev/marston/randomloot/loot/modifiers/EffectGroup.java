package dev.marston.randomloot.loot.modifiers;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/** Several effects that share one event, one set of conditions and one cost: all of them happen, or one picked by weight. */
final class EffectGroup {
	private EffectGroup() {
	}

	/** @param weights one per effect to pick by, or null for all of them */
	static void setUp(TraitEffect group, List<EffectDeclaration> declarations, LevelValue @Nullable [] weights) {
		List<TraitEffect> effects = declarations.stream().map(each -> new TraitEffect(group.trait, each, group)).toList();
		group.children = effects;
		group.granted = random -> effects.forEach(effect -> effect.granted.accept(random));
		group.lore = level -> effects.stream().map(effect -> effect.writeDetailsToLore(level)).filter(line -> line != null)
				.reduce((lines, line) -> Component.empty().append(lines).append(", ").append(line)).orElse(null);
		group.act = (event, subject) -> {
			if (weights != null) {
				int[] odds = new int[weights.length];
				for (int i = 0; i < odds.length; i++) {
					odds[i] = group.whole(weights[i]);
				}
				int index = pick(odds, event.level().getRandom());
				return index >= 0 && effects.get(index).allows(event) && effects.get(index).perform(event);
			}
			boolean acted = false;
			for (TraitEffect effect : effects) {
				acted |= effect.allows(event) && effect.perform(event);
			}
			return acted;
		};
	}

	/** The index one roll picks, or -1 if no weight is above 0. */
	static int pick(int[] weights, RandomSource random) {
		// A long: a file can hold enough large weights to overflow an int.
		long total = 0;
		for (int weight : weights) {
			total += weight;
		}
		long roll = (long) (random.nextDouble() * total);
		for (int i = 0; i < weights.length; i++) {
			roll -= weights[i];
			if (roll < 0) {
				return i;
			}
		}
		return -1;
	}
}
