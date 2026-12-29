package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.BlockBreakModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.Stored;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class FindLoot extends TraitEffect implements BlockBreakModifier {
	private static final String TOTAL_FINDS = "totalFinds";

	private final LevelValue chance;
	private final BlockMatch blocks;
	private final ResourceKey<LootTable> lootTable;
	private final Stored<Integer> totalFinds = stored(TOTAL_FINDS, 0);

	public FindLoot(LevelValue chance, BlockMatch blocks, ResourceKey<LootTable> lootTable) {
		this.chance = chance;
		this.blocks = blocks;
		this.lootTable = lootTable;
	}

	private List<ItemStack> getDropsFromLootTable(ServerLevel serverLevel, BlockPos pos) {
		LootTable table = serverLevel.getServer().reloadableRegistries().getLootTable(this.lootTable);

		LootParams params = new LootParams.Builder(serverLevel)
				.withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
				.create(LootContextParamSets.EMPTY);

		return table.getRandomItems(params);
	}

	@Override
	public void startBreak(ItemStack itemstack, BlockState broken, BlockPos pos, LivingEntity entity) {
		Level level = entity.level();

		if (!this.blocks.matches(broken)) {
			return;
		}

		if (level.getRandom().nextFloat() > at(this.chance)) {
			return;
		}

		ServerLevel serverLevel = (ServerLevel) level;
		List<ItemStack> drops = getDropsFromLootTable(serverLevel, pos);

		for (ItemStack drop : drops) {
			if (!drop.isEmpty()) {
				ItemEntity itemEntity = new ItemEntity(level,
						pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, drop);
				level.addFreshEntity(itemEntity);
			}
		}

		if (!drops.isEmpty()) {
			level.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.5f, 1.2f);
			this.totalFinds.set(this.totalFinds.get() + 1);
		}
	}

	@Override
	public Component writeDetailsToLore(Level level) {
		if (totalFinds.get() == 0) {
			return Modifier.makeComp("No minerals found yet", ChatFormatting.GRAY);
		}
		return Modifier.makeComp(totalFinds.get() + " minerals found", ChatFormatting.GRAY);
	}

}
