package dev.marston.randomloot.loot.modifiers;

import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.ITEM;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.action;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.choosing;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.items;
import static dev.marston.randomloot.loot.modifiers.TraitEffectTypes.only;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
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

	static void register() {
		choosing("change_drops", WITH_DROPS, null, (f, trigger) -> {
			boolean smelted = f.flag("smelted", false);
			if (!smelted && !f.has("with") && !f.has("times")) {
				throw new JsonParseException(f.at("times") + ", with or smelted is missing");
			}
			if (smelted && f.has("with")) {
				throw new JsonParseException(f.at("with") + " and " + f.at("smelted") + " cannot go together");
			}
			Item with = f.decode("with", ITEM, null);
			LevelValue times = f.notNegative("times", f.optionalLevel("times", 1));
			var each = eachDrop(f);
			return fx -> fx.drops = each.apply((event, drop) -> {
				ItemStack into = smelted ? smelted(event.serverLevel(), drop) : with != null ? new ItemStack(with) : drop.copyWithCount(1);
				if (into.isEmpty()) {
					return null;
				}
				double count = (double) into.getCount() * drop.getCount() * fx.at(times);
				// What is left over is a chance of one more: 1.5 of one item is one or two.
				long whole = Mth.lfloor(count);
				if (event.level().getRandom().nextDouble() < count - whole) {
					whole++;
				}
				return whole == drop.getCount() && drop.is(into.getItem()) ? null : stacksOf(into, whole);
			});
		});
		action("drop", (f, trigger) -> {
			if (f.has("item") == f.has("loot_table")) {
				throw new JsonParseException(f.at("item") + " or " + f.at("loot_table") + " is needed, and not both");
			}
			ResourceKey<LootTable> table = f.has("loot_table") ? f.key("loot_table", Registries.LOOT_TABLE) : null;
			Item item = f.decode("item", ITEM, null);
			only(f, "count", item != null, "an item");
			LevelValue count = f.notNegative("count", f.level("count", 1));
			return fx -> fx.act = (event, subject) -> {
				Vec3 pos = event.at(subject).add(0, 0.5, 0);
				List<ItemStack> drops = item != null ? stacksOf(new ItemStack(item), fx.whole(count))
						: roll(event.serverLevel(), table, pos, event.holder()).stream().filter(drop -> !drop.isEmpty()).toList();
				drops.forEach(drop -> event.level().addFreshEntity(new ItemEntity(event.level(), pos.x, pos.y, pos.z, drop)));
				return !drops.isEmpty();
			};
		});
		action("pull_items", On.HOLD, null, 0, (f, trigger) -> {
			LevelValue radius = f.notNegative("radius", f.reach("radius"));
			Predicate<ItemStack> items = items(f, "items", true);
			boolean instant = f.flag("instant", false);
			only(f, "speed", !instant, "items that are not pulled in an instant");
			LevelValue speed = f.level("speed", 0.15f);
			return fx -> fx.act = (event, subject) -> {
				LivingEntity holder = event.holder();
				AABB around = (event.blockPos() != null && subject == holder ? AABB.ofSize(Vec3.atCenterOf(event.blockPos()), 0, 0, 0)
						: subject.getBoundingBox()).inflate(fx.at(radius));
				ServerLevel level = event.serverLevel();
				BooleanSupplier pull = () -> {
					List<ItemEntity> found = level.getEntities(EntityTypes.ITEM, around, entity -> items.test(entity.getItem()));
					for (ItemEntity item : found) {
						Vec3 way = holder.position().add(0, holder.getBbHeight() / 2.0, 0).subtract(item.position());
						if (instant) {
							item.setPos(holder.position());
						} else if (way.length() >= 1.0) { // closer than that, the holder picks it up
							item.setDeltaMovement(item.getDeltaMovement().scale(0.8).add(way.normalize().scale(fx.at(speed))));
						}
					}
					return !found.isEmpty();
				};
				if (!WITH_DROPS.contains(event.on())) {
					return pull.getAsBoolean();
				}
				// The drops need a moment to appear.
				CompletableFuture.delayedExecutor(100, TimeUnit.MILLISECONDS)
						.execute(() -> level.getServer().execute(() -> fx.afterwards(event, pull)));
				return false;
			};
		});
	}
}
