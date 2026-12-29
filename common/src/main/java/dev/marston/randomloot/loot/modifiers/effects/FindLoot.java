package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.Stored;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class FindLoot extends TraitAction {
	private static final String TOTAL_FINDS = "totalFinds";

	@Nullable
	private final BlockMatch blocks;
	private final ResourceKey<LootTable> lootTable;
	private final Stored<Integer> totalFinds = stored(TOTAL_FINDS, 0);

	/** @param blocks what the event's block has to be, or null for an event with any block or none */
	public FindLoot(Trigger trigger, @Nullable BlockMatch blocks, ResourceKey<LootTable> lootTable) {
		super(trigger);
		this.blocks = blocks;
		this.lootTable = lootTable;
	}

	/** What a loot table gives {@code holder} at {@code pos}. Nothing for one that does not exist. */
	static List<ItemStack> roll(ServerLevel serverLevel, ResourceKey<LootTable> key, Vec3 pos, LivingEntity holder) {
		LootTable table = serverLevel.getServer().reloadableRegistries().getLootTable(key);

		LootParams params = new LootParams.Builder(serverLevel)
				.withParameter(LootContextParams.ORIGIN, pos)
				.withParameter(LootContextParams.THIS_ENTITY, holder)
				.create(LootContextParamSets.CHEST);

		return table.getRandomItems(params);
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		if (this.blocks != null && (event.block() == null || !this.blocks.matches(event.block()))) {
			return false;
		}

		ServerLevel level = event.serverLevel();
		Vec3 pos = event.at(subject).add(0, 0.5, 0);
		List<ItemStack> drops = roll(level, this.lootTable, pos, event.holder());
		for (ItemStack drop : drops) {
			if (!drop.isEmpty()) {
				level.addFreshEntity(new ItemEntity(level, pos.x, pos.y, pos.z, drop));
			}
		}
		if (drops.isEmpty()) {
			return false;
		}
		level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.5f, 1.2f);
		// Not while held: writing to held gear resets the block its holder is mining.
		if (event.on() != On.HOLD) {
			this.totalFinds.set(this.totalFinds.get() + 1);
		}
		return true;
	}

	@Override
	public Component writeDetailsToLore(Level level) {
		if (totalFinds.get() == 0) {
			return Modifier.makeComp("No minerals found yet", ChatFormatting.GRAY);
		}
		return Modifier.makeComp(totalFinds.get() + " minerals found", ChatFormatting.GRAY);
	}

}
