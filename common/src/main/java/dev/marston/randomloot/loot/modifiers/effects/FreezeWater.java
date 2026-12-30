package dev.marston.randomloot.loot.modifiers.effects;

import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

public class FreezeWater extends TraitAction {
	private final LevelValue radius;
	@Nullable
	private final BlockMatch blocks;
	private final Block into;

	/**
	 * @param blocks what it turns into {@code into}, or null for still water
	 */
	public FreezeWater(Trigger trigger, LevelValue radius, @Nullable BlockMatch blocks, Block into) {
		super(trigger);
		this.radius = radius;
		this.blocks = blocks;
		this.into = into;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		ServerLevel level = event.serverLevel();
		if (!(event.holder() instanceof Player player)) return false;

		// Check every 2 ticks for smoother ice generation
		if (event.on() == On.HOLD && level.getGameTime() % 2 != 0) return false;

		BlockPos centerPos = subject.blockPosition().below();

		boolean froze = false;
		int radius = Math.min(Math.round(at(this.radius)), BreakBlocks.MAX_AREA);

		// Create circular pattern of frosted ice (like Frost Walker but wider)
		for (int xOffset = -radius; xOffset <= radius; xOffset++) {
			for (int zOffset = -radius; zOffset <= radius; zOffset++) {
				if (xOffset * xOffset + zOffset * zOffset > radius * radius) {
					continue; // Skip blocks outside the circle
				}

				BlockPos pos = centerPos.offset(xOffset, 0, zOffset);
				BlockState below = level.getBlockState(pos);

				// Create frosted ice on water surface (mimic Frost Walker)
				if (this.blocks == null ? below.is(Blocks.WATER) && below.getValue(LiquidBlock.LEVEL) == 0
								&& level.mayInteract(player, pos)
						: this.blocks.matches(below) && ChangeBlocks.mayChange(event, pos, below, this.into)) {
					level.setBlockAndUpdate(pos, this.into.withPropertiesOf(below));
					froze = true;
				}
			}
		}

		return froze;
	}
}
