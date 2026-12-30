package dev.marston.randomloot.loot.modifiers;

import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.ITEM;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.action;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.blocks;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.choosing;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.items;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Effects that change what blocks and mobs drop. */
final class DropEffects {
	/** The most stacks one drop can become. */
	static final int MAX_STACKS = 64;
	private static final Set<On> WITH_DROPS = Set.of(On.BLOCK_BREAK, On.KILL);

	private DropEffects() {
	}

	private static List<ItemStack> stacksOf(ItemStack item, long count) {
		int size = item.getMaxStackSize();
		List<ItemStack> stacks = new ArrayList<>();
		for (long left = Math.min(count, (long) MAX_STACKS * size); left > 0; left -= size) {
			stacks.add(item.copyWithCount((int) Math.min(left, size)));
		}
		return stacks;
	}

	/** What the item smelts into, or empty. */
	private static ItemStack smelted(ServerLevel level, ItemStack stack) {
		SingleRecipeInput input = new SingleRecipeInput(stack);
		return level.recipeAccess().getRecipeFor(RecipeType.SMELTING, input, level)
				.map(holder -> holder.value().assemble(input)).orElse(ItemStack.EMPTY);
	}

	private static List<ItemStack> roll(ServerLevel level, ResourceKey<LootTable> table, Vec3 pos, LivingEntity holder) {
		return level.getServer().reloadableRegistries().getLootTable(table).getRandomItems(new LootParams.Builder(level)
				.withParameter(LootContextParams.ORIGIN, pos).withParameter(LootContextParams.THIS_ENTITY, holder)
				.create(LootContextParamSets.CHEST));
	}

	/**
	 * Each drop that {@code items} and {@code except} let through becomes what {@code change}
	 * makes of it, or stays for null. Items with data of their own, such as a full shulker
	 * box, always stay: a changed one would lose it, or copy it.
	 */
	private static Function<BiFunction<TraitEvent, ItemStack, @Nullable List<ItemStack>>, TraitEffect.Change<List<ItemStack>>> eachDrop(
			JsonFields f) {
		Predicate<ItemStack> items = items(f, "items", true);
		Predicate<ItemStack> except = items(f, "except", false);
		return change -> (event, drops) -> drops.stream().flatMap(drop -> {
			List<ItemStack> instead = !drop.isEmpty() && drop.getComponentsPatch().isEmpty() && items.test(drop)
					&& !except.test(drop) ? change.apply(event, drop) : null;
			return instead == null ? Stream.of(drop) : instead.stream();
		}).toList();
	}

	/** Runs {@code action} on the items around the broken block, or the subject, once they have had {@code delayMs} to appear. */
	private static boolean onItems(TraitEvent event, LivingEntity subject, long delayMs, Predicate<ItemStack> items,
			Consumer<ItemEntity> action) {
		BlockPos pos = event.blockPos() != null && subject == event.holder() ? event.blockPos() : subject.blockPosition();
		AABB box = new AABB(Vec3.atCenterOf(pos.east().south().below()), Vec3.atCenterOf(pos.west().north().above()));
		ServerLevel level = event.serverLevel();
		CompletableFuture.delayedExecutor(delayMs, TimeUnit.MILLISECONDS).execute(() -> level.getServer().execute(
				() -> level.getEntities(EntityTypes.ITEM, box, entity -> items.test(entity.getItem())).forEach(action)));
		return true;
	}

	static void register() {
		choosing("multiply_drops", WITH_DROPS, null, (f, trigger) -> {
			LevelValue times = f.notNegative("times", f.level("times"));
			var each = eachDrop(f);
			return fx -> fx.drops = each.apply((event, drop) -> {
				double count = (double) drop.getCount() * fx.at(times);
				// What is left over is a chance of one more: 1.5 of one item is one or two.
				long whole = Mth.lfloor(count);
				if (event.level().getRandom().nextDouble() < count - whole) {
					whole++;
				}
				return whole == drop.getCount() ? null : stacksOf(drop, whole);
			});
		});
		choosing("replace_drops", WITH_DROPS, null, (f, trigger) -> {
			if (f.flag("smelted", false) == f.has("with")) {
				throw new JsonParseException(f.at("with") + " or " + f.at("smelted") + " is needed, and not both");
			}
			Item with = f.decode("with", ITEM, null);
			var change = eachDrop(f).apply((event, drop) -> {
				ItemStack into = with == null ? smelted(event.serverLevel(), drop) : new ItemStack(with);
				return into.isEmpty() || with != null && drop.is(with) ? null
						: stacksOf(into, (long) into.getCount() * drop.getCount());
			});
			return fx -> fx.drops = change;
		});
		choosing("add_drops", WITH_DROPS, null, (f, trigger) -> {
			if (f.has("item") == f.has("loot_table")) {
				throw new JsonParseException(f.at("item") + " or " + f.at("loot_table") + " is needed, and not both");
			}
			ResourceKey<LootTable> table = f.has("loot_table") ? f.key("loot_table", Registries.LOOT_TABLE) : null;
			Item item = f.decode("item", ITEM, null);
			LevelValue count = item == null ? null : f.notNegative("count", f.level("count", 1));
			return fx -> fx.drops = (event, drops) -> Stream.concat(drops.stream(), (item != null
					? stacksOf(new ItemStack(item), fx.whole(count))
					: roll(event.serverLevel(), table, event.pos(), event.holder())).stream()).toList();
		});
		action("find_loot", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			Predicate<BlockState> blocks = blocks(f, "blocks");
			ResourceKey<LootTable> table = f.key("loot_table", Registries.LOOT_TABLE);
			return fx -> {
				Stored<Integer> finds = fx.stored("totalFinds", 0);
				fx.lore = level -> Modifier.makeComp(finds.get() == 0 ? "No minerals found yet" : finds.get() + " minerals found",
						ChatFormatting.GRAY);
				fx.act = (event, subject) -> {
					if (blocks != null && (event.block() == null || !blocks.test(event.block()))) {
						return false;
					}
					Vec3 pos = event.at(subject).add(0, 0.5, 0);
					List<ItemStack> drops = roll(event.serverLevel(), table, pos, event.holder());
					if (drops.isEmpty()) {
						return false;
					}
					for (ItemStack drop : drops) {
						if (!drop.isEmpty()) {
							event.level().addFreshEntity(new ItemEntity(event.level(), pos.x, pos.y, pos.z, drop));
						}
					}
					event.level().playSound(null, pos.x, pos.y, pos.z, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.5f,
							1.2f);
					// Not while held: writing to held gear resets the block its holder is mining.
					if (event.on() != On.HOLD) {
						finds.set(finds.get() + 1);
					}
					return true;
				};
			};
		});
		action("pull_drops", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			Predicate<ItemStack> items = items(f, "items", true);
			return fx -> fx.act = (event, subject) -> onItems(event, subject, 100, items,
					item -> item.setPos(event.holder().position()));
		});
		action("smelt_drops", On.BLOCK_BREAK, null, 0, (f, trigger) -> {
			Predicate<ItemStack> items = items(f, "items", true);
			return fx -> fx.act = (event, subject) -> onItems(event, subject, 50, items, item -> {
				ItemStack result = smelted(event.serverLevel(), item.getItem());
				// Only what has just dropped.
				if (item.getAge() > 10 || result.isEmpty()) {
					return;
				}
				item.discard();
				for (int left = result.getCount() * item.getItem().getCount(); left > 0; left -= result.getMaxStackSize()) {
					ItemEntity smelted = new ItemEntity(event.level(), item.getX(), item.getY(), item.getZ(),
							result.copyWithCount(Math.min(left, result.getMaxStackSize())));
					event.level().addFreshEntity(smelted);
					smelted.setDeltaMovement(item.getDeltaMovement());
				}
			});
		});
	}
}
