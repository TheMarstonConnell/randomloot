package dev.marston.randomloot.loot.modifiers.effects;

import org.jetbrains.annotations.Nullable;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;


public class MineArea extends TraitAction {
	private final LevelValue radius;
	@Nullable
	private final BlockMatch blocks;

	public MineArea(Trigger trigger, LevelValue radius, @Nullable BlockMatch blocks) {
		super(trigger);
		this.radius = radius;
		this.blocks = blocks;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		return event.holder() instanceof ServerPlayer player && BreakBlocks.around(event, subject,
				BlockShapes.area(event.blockAt(subject), player, Math.min(whole(this.radius), BreakBlocks.MAX_AREA), 1), player,
				state -> event.gear().isCorrectToolForDrops(state) && (this.blocks == null || this.blocks.matches(state)));
	}
}
