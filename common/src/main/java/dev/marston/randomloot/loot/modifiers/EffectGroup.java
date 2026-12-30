package dev.marston.randomloot.loot.modifiers;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Several actions behind one set of conditions, and so behind one roll of its chance. Each
 * keeps its own target, cost and conditions; the group says what they happen on.
 */
final class EffectGroup extends TraitAction {

	private final List<EffectDeclaration> declarations;
	private final List<TraitAction> actions = new ArrayList<>();
	private final LevelValue @Nullable [] weights;

	/** @param weights how likely each action is to be the one that happens, or null for all of them to */
	EffectGroup(Trigger trigger, List<EffectDeclaration> declarations, LevelValue @Nullable [] weights) {
		super(trigger);
		this.declarations = declarations;
		this.weights = weights;
		for (EffectDeclaration declaration : declarations) {
			TraitAction action = (TraitAction) declaration.factory().get();
			action.group = this;
			this.actions.add(action);
			// Saving and loading a trait looks no deeper than its own effects.
			this.stored.addAll(action.stored);
		}
	}

	@Override
	void bind(Trait trait, EffectDeclaration declaration) {
		super.bind(trait, declaration);
		for (int i = 0; i < this.actions.size(); i++) {
			this.actions.get(i).bind(trait, this.declarations.get(i));
		}
	}

	@Override
	List<? extends TraitEffect> children() {
		return this.actions;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (this.weights != null) {
			int[] weights = new int[this.weights.length];
			for (int i = 0; i < weights.length; i++) {
				weights[i] = whole(this.weights[i]);
			}
			int index = pick(weights, event.level().getRandom());
			if (index < 0) {
				return false;
			}
			TraitAction picked = this.actions.get(index);
			return picked.allows(event) && picked.perform(event);
		}
		boolean acted = false;
		for (TraitAction action : this.actions) {
			acted |= action.allows(event) && action.perform(event);
		}
		return acted;
	}

	/** The index of one of the weights, each as likely as its share of them all, or -1 if all are 0. */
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

	@Override
	protected void granted(RandomSource random) {
		this.actions.forEach(action -> action.granted(random));
	}

	@Override
	@Nullable
	public Component writeDetailsToLore(@Nullable Level level) {
		Component lines = null;
		for (TraitAction action : this.actions) {
			Component line = action.writeDetailsToLore(level);
			if (line != null) {
				lines = lines == null ? line : Component.empty().append(lines).append(", ").append(line);
			}
		}
		return lines;
	}
}
