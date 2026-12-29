package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.DropsModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.Nullable;

/** Drops something on top of the rest: some of one item, or what a loot table gives. */
public class AddDrops extends TraitEffect implements DropsModifier {
	private final Set<On> on;
	@Nullable
	private final Item item;
	private final LevelValue count;
	@Nullable
	private final ResourceKey<LootTable> table;

	/** Takes an {@code item} and its {@code count}, or a {@code table}. */
	public AddDrops(Set<On> on, @Nullable Item item, LevelValue count, @Nullable ResourceKey<LootTable> table) {
		this.on = on;
		this.item = item;
		this.count = count;
		this.table = table;
	}

	@Override
	protected boolean wants(On event) {
		return this.on.contains(event);
	}

	@Override
	public List<ItemStack> changeDrops(TraitEvent event, List<ItemStack> drops) {
		List<ItemStack> extra = this.item != null
				? DropsModifier.stacksOf(new ItemStack(this.item), Math.round(at(this.count)))
				: FindLoot.roll(event.serverLevel(), this.table, event.pos(), event.holder());
		if (extra.isEmpty()) {
			return drops;
		}
		acted();
		List<ItemStack> all = new ArrayList<>(drops);
		all.addAll(extra);
		return all;
	}
}
