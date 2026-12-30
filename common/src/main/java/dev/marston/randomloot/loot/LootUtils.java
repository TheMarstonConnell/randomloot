package dev.marston.randomloot.loot;

import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import com.mojang.serialization.MapCodec;
import dev.marston.randomloot.Config;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.advancements.TraitObtainedTrigger;
import dev.marston.randomloot.component.ModDataComponents;
import dev.marston.randomloot.component.ToolModifier;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.ModifierRegistry;
import dev.marston.randomloot.platform.Services;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class LootUtils {

	public record TextureProperty() implements RangeSelectItemModelProperty {
		public static final MapCodec<TextureProperty> MAP_CODEC = MapCodec.unit(new TextureProperty());

		@Override
		public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
			if (level != null && LootUtils.isRolling(stack)) {
				long ticksLeft = LootUtils.getRollEnd(stack) - level.getGameTime();
				if (ticksLeft > 0) {
					return LootUtils.rollingTexture(stack, ticksLeft, seed);
				}
			}
			return LootUtils.getTexture(stack);
		}

		@Override
		public MapCodec<? extends RangeSelectItemModelProperty> type() {
			return MAP_CODEC;
		}
	}

	/** Number of armor texture sets; each set is one helmet/chestplate/leggings/boots look. */
	public static final int ARMOR_SET_COUNT = 19;

	/* ---- Case-opening roll ----
	 * Freshly opened gear starts "rolling": the name, traits, stats and the worn-armor
	 * component are withheld while the client spins the item's texture through every
	 * variant, slot-machine style. The final item is fully decided at open time - the
	 * roll only delays the reveal. State lives in the ROLLING tag: the reveal game-time
	 * plus the stashed display name.
	 */

	/** How long a freshly opened item rolls before revealing itself. */
	public static final int ROLL_TICKS = 60;
	// Steps remaining with t ticks left = t^2 / ROLL_CURVE: one texture per tick at the
	// start of a 60-tick roll, decelerating to ~8 ticks on the final step.
	private static final long ROLL_CURVE = 60;

	/** Every rollable type in wheel order; rolling items spin through all of them. */
	private static final ToolType[] ROLL_WHEEL = { ToolType.PICKAXE, ToolType.SHOVEL, ToolType.AXE, ToolType.SWORD,
			ToolType.HELMET, ToolType.CHESTPLATE, ToolType.LEGGINGS, ToolType.BOOTS };

	/** Puts finished gear into the rolling state until {@code revealTime} (game time). */
	public static void startRoll(ItemStack stack, long revealTime) {
		CompoundTag tag = new CompoundTag();
		tag.putLong("endTime", revealTime);

		Component name = stack.get(DataComponents.CUSTOM_NAME);
		if (name != null) {
			tag.putString("name", name.getString());
			TextColor color = name.getStyle().getColor();
			tag.putString("nameColor", color != null ? color.serialize() : "#FFFFFF");
			stack.remove(DataComponents.CUSTOM_NAME);
		}

		GearTags.write(stack, GearTags.ROLLING, tag);
		// No identity yet: without EQUIPPABLE, rolling armor can't be worn either.
		stack.remove(DataComponents.EQUIPPABLE);
		// Rolling gear shows no attributes until the reveal.
		refreshDerivedComponents(stack);
	}

	public static boolean isRolling(ItemStack stack) {
		return GearTags.has(stack, GearTags.ROLLING);
	}

	/** True for the mod's gear items (tools and armor). */
	public static boolean isLootGear(ItemStack stack) {
		return stack.getItem() instanceof LootGearItem;
	}

	/**
	 * The mod's per-type/per-piece enchant gate for either gear item, or null when
	 * the stack isn't loot gear / the enchant isn't in a randomloot group tag -
	 * callers fall back to the loader's default check. Single dispatch point for
	 * Fabric's ALLOW_ENCHANTING event and NeoForge's supportsEnchantment overrides.
	 */
	@Nullable
	public static Boolean gearEnchantGate(ItemStack stack, Holder<Enchantment> enchantment) {
		if (stack.getItem() instanceof LootGearItem gear) {
			// Gear in its reveal roll takes no enchantment.
			return isRolling(stack) ? Boolean.FALSE : gear.supportsEnchantmentCommon(stack, enchantment);
		}
		return null;
	}

	/** Game time at which a rolling item settles; 0 when not rolling. */
	public static long getRollEnd(ItemStack stack) {
		return GearTags.read(stack, GearTags.ROLLING).getLongOr("endTime", 0L);
	}

	/** Reveals the finished item: restores the stashed name and the worn-armor component. */
	public static void finishRoll(ItemStack stack) {
		CompoundTag tag = GearTags.read(stack, GearTags.ROLLING);
		GearTags.clear(stack, GearTags.ROLLING);

		if (tag.contains("name")) {
			setItemName(stack, tag.getStringOr("name", ""), tag.getStringOr("nameColor", "#FFFFFF"));
		}
		updateEquippable(stack);
		refreshDerivedComponents(stack);
	}

	/**
	 * Rebuilds the stack's derived vanilla components - attributes
	 * (attack/armor) and max damage - from its stats, type and traits. Called
	 * from every mutator that changes one of those inputs. Both loaders read
	 * the plain components, replacing NeoForge's dynamic item-method
	 * extensions.
	 */
	public static void refreshDerivedComponents(ItemStack stack) {
		if (stack.getItem() instanceof LootGearItem gear) {
			// No attributes while rolling: hides the tooltip lines and keeps the undecided
			// gear from working as a weapon or armor until the reveal.
			stack.set(DataComponents.ATTRIBUTE_MODIFIERS,
					isRolling(stack) ? ItemAttributeModifiers.EMPTY : gear.buildAttributeModifiers(stack));
			stack.set(DataComponents.MAX_DAMAGE, LootGearItem.computeMaxDamage(stack));
		}
	}

	/**
	 * One-time migration for stacks from before attributes/durability lived in
	 * data components: if the stack has never had the components stamped on
	 * (no patch entry), derive them now. Called from inventoryTick.
	 */
	public static void migrateDerivedComponents(ItemStack stack) {
		// Runs from inventoryTick for every loot item, every tick. 26.3 dropped
		// DataComponentPatch.entrySet(); query the patch directly instead (a stamped
		// stack always sets ATTRIBUTE_MODIFIERS, so a non-null patch value means done).
		if (stack.getComponentsPatch().get(DataComponentMap.EMPTY, DataComponents.ATTRIBUTE_MODIFIERS) != null) {
			return;
		}
		refreshDerivedComponents(stack);
	}

	/**
	 * Refreshes the derived components of gear whose traits now work out differently: a
	 * datapack or the config changed a trait that feeds its stats, perhaps while the gear
	 * was away in a chest. Gear that is up to date is not written to.
	 */
	public static void restampDerivedComponents(ItemStack stack) {
		if (stack.getItem() instanceof LootGearItem gear && !isRolling(stack)
				&& !gear.buildAttributeModifiers(stack).equals(stack.get(DataComponents.ATTRIBUTE_MODIFIERS))) {
			refreshDerivedComponents(stack);
		}
	}

	/**
	 * Server-side driver for rolling items, called from inventoryTick. Returns true
	 * while the roll is running (callers skip their normal tick), revealing the item
	 * with a sound once its time is up.
	 */
	public static boolean tickRoll(ItemStack stack, ServerLevel level, Entity holder) {
		if (!isRolling(stack)) {
			return false;
		}

		long ticksLeft = getRollEnd(stack) - level.getGameTime();
		if (ticksLeft <= 0) {
			finishRoll(stack);
			level.playSound(null, holder.getX(), holder.getY(), holder.getZ(), SoundEvents.PLAYER_LEVELUP,
					SoundSource.PLAYERS, 0.8f, 1.3f);
			return true;
		}

		// Click exactly when the client-side wheel advances a step (same curve).
		if (rollSteps(ticksLeft) != rollSteps(ticksLeft + 1)) {
			float pitch = 1.6f - 0.8f * ((float) ticksLeft / ROLL_TICKS);
			level.playSound(null, holder.getX(), holder.getY(), holder.getZ(), SoundEvents.ITEM_PICKUP,
					SoundSource.PLAYERS, 0.3f, pitch);
		}
		return true;
	}

	private static long rollSteps(long ticksLeft) {
		return (ticksLeft * ticksLeft) / ROLL_CURVE;
	}

	/**
	 * The texture shown while rolling: each step is a hash-scrambled jump across
	 * every variant of every type (tools flash armor looks and vice versa, which is
	 * why items/tool.json and items/armor.json carry identical entries), decelerating
	 * via {@link #rollSteps} and settling on the real texture for the final steps.
	 * A sequential walk would telegraph the outcome - the wheel would park on the
	 * final texture's same-type neighbors right before the reveal.
	 */
	public static float rollingTexture(ItemStack stack, long ticksLeft, int seed) {
		long step = rollSteps(ticksLeft);
		if (step <= 0) {
			return getTexture(stack);
		}

		int total = 0;
		for (ToolType t : ROLL_WHEEL) {
			total += textureCount(t);
		}

		// SplitMix64-style mix of the step and the stack's display seed, so the
		// sequence looks random but is stable within a tick and differs per stack.
		long h = step * 0x9E3779B97F4A7C15L + seed * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 27;
		h *= 0x94D049BB133111EBL;
		h ^= h >>> 31;
		int shown = (int) Math.floorMod(h, total);

		for (ToolType t : ROLL_WHEEL) {
			int count = textureCount(t);
			if (shown < count) {
				return typeOffset(t) + shown / 10000.0f;
			}
			shown -= count;
		}
		return getTexture(stack); // unreachable: shown < total by construction
	}

	public static ItemStack CloneItem(ItemStack stack) {
		ItemStack copy = new ItemStack(stack.getItem());

		// Preserve the tool's durability so texture/trait changes don't repair it.
		copy.set(DataComponents.DAMAGE, stack.get(DataComponents.DAMAGE));

		@Nullable ToolModifier mods = stack.get(ModDataComponents.TOOL_MODIFIER.get());
		if (mods == null) {
			return copy;
		}

		// Shared, like vanilla's ItemStack.copy(): every write goes through GearTags,
		// which replaces the component rather than editing a stored tag.
		copy.set(ModDataComponents.TOOL_MODIFIER.get(), mods);

		copy.set(DataComponents.CUSTOM_NAME, stack.get(DataComponents.CUSTOM_NAME));

		// Smithing and Essence-retexturing must not strip table/anvil enchantments.
		copy.set(DataComponents.ENCHANTMENTS, stack.get(DataComponents.ENCHANTMENTS));
		copy.set(DataComponents.REPAIR_COST, stack.get(DataComponents.REPAIR_COST));

		// Armor carries its slot + worn-texture in the per-stack EQUIPPABLE component.
		updateEquippable(copy);

		// The copy's tags were set wholesale rather than through GearTags.mutate, so
		// stamp the derived components here. Without this the recipe output carried
		// default attributes until its first inventoryTick.
		refreshDerivedComponents(copy);

		return copy;
	}
	
	/**
	 * Breaks a block as if {@code player} had mined it (drops + block-break stats),
	 * but only when the player can actually harvest it. Returns {@code true} when the
	 * block was destroyed so callers only spend durability on blocks they really broke.
	 */
	public static boolean breakBlockAsPlayer(ItemStack itemstack, BlockPos pos, ServerPlayer player, Level level, BlockState state) {
		if (!Services.PLATFORM.canHarvestBlock(state, level, pos, player)) {
			return false;
		}

		// Pass the block entity like vanilla does: block loot that copies from it
		// (a shulker box's contents, a banner's pattern) drops empty without one.
		state.getBlock().playerDestroy((ServerLevel) level, player, pos, state, level.getBlockEntity(pos), itemstack);
		level.removeBlock(pos, false);
		return true;
	}

	public static void setItemName(ItemStack stack, String name, String color) {
		stack.set(DataComponents.CUSTOM_NAME, Component.literal(name)
				.withStyle(Style.EMPTY.withItalic(false).withColor(TextColor.parseColor(color).getOrThrow())));
	}

	public static String getItemLore(ItemStack stack) {
		return GearTags.read(stack, GearTags.LORE).getStringOr("itemLore", "");
	}

	/**
	 * One level-up's effects, in order: the goodness bump, the sound, and on the server
	 * the chance of a bonus trait with its chat line and criteria.
	 */
	private static void levelUp(ItemStack item, LivingEntity holder, double bonusTraitChance) {

		float stats = GearStats.leveledGoodness(getStats(item));
		setStats(item, stats);

		holder.level().playSound(null, holder.getX(), holder.getY(), holder.getZ(), SoundEvents.PLAYER_LEVELUP,
				holder.getSoundSource(), 1.0f, 1.0f);

		if (!(holder.level() instanceof ServerLevel serverLevel)) {
			return;
		}

		Modifier bonus = GearRoll.bonusTrait(TraitEligibility.contextOf(item), bonusTraitChance, holder.getRandom());
		if (bonus == null) {
			return;
		}

		TraitGrant.Outcome rolled = TraitGrant.grant(item, bonus, serverLevel.getSeed());
		if (holder instanceof ServerPlayer player) {
			String key = rolled.kind() == TraitGrant.Kind.LEVELED
					? "message.randomloot.level_up_trait_leveled"
					: "message.randomloot.level_up_trait";
			Component trait = rolled.trait().displayName().copy().withStyle(rolled.trait().color());
			player.sendSystemMessage(Component.translatable(key, item.getHoverName(), trait));

			rolled.obtainedBy(player, TraitObtainedTrigger.SOURCE_LEVELED);
		}
	}

	/**
	 * Cheap "does this stack carry an enabled trait" check - a key lookup on the raw
	 * component, without deserializing the whole modifier list like getModifiers does.
	 */
	public static boolean hasEnabledModifier(ItemStack stack, String tagName) {
		return Config.traitEnabled(tagName) && hasRawTrait(stack, tagName);
	}

	/**
	 * Whether the trait is written on the gear at all, ignoring the config toggle -
	 * config-disabled traits are still on the item and still removable.
	 */
	public static boolean hasRawTrait(ItemStack stack, String tagName) {
		return GearTags.read(stack, Modifier.MODTAG).contains(tagName);
	}

	/** Every trait written on the gear, including config-disabled ones. */
	public static Set<String> rawTraitNames(ItemStack stack) {
		return GearTags.read(stack, Modifier.MODTAG).keySet();
	}

	/**
	 * Gives the gear XP. {@link GearStats#xpStep} decides where that leaves it; each level
	 * gained is then applied as a level-up, in order, before the new level is written.
	 */
	public static void addXp(ItemStack item, LivingEntity holder, int amount) {
		GearStats.XpStep step = GearStats.xpStep(getLevel(item), getXP(item), amount);

		double bonusTraitChance = Config.LEVEL_UP_TRAIT_CHANCE.get();
		for (int i = 0; i < step.levelsGained(); i++) {
			levelUp(item, holder, bonusTraitChance);
		}

		if (step.levelsGained() > 0) {
			ModCriteria.toolLeveled(holder, step.level());
		}

		setLevelAndXP(item, step.level(), step.xp());

		if (step.levelsGained() > 0) {
			TraitDispatch.levelUp(item, holder, step.level());
		}
	}

	public static int getLevel(ItemStack item) {
		return GearTags.read(item, GearTags.XP).getIntOr("level", 0);
	}

	public static int getXP(ItemStack item) {
		return GearTags.read(item, GearTags.XP).getIntOr("xp", 0);
	}

	public static void setLevelAndXP(ItemStack item, int level, int xp) {
		GearTags.mutate(item, GearTags.XP, tag -> {
			tag.putInt("level", level);
			tag.putInt("xp", xp);
		});
	}

	public static List<Modifier> getModifiers(ItemStack item) {
		return getModifiers(GearTags.read(item, Modifier.MODTAG));
	}

	/**
	 * The enabled traits a tag of stored traits holds: what {@link Modifier#MODTAG} is
	 * on a stack, or what a {@link GearRoll} has decided so far.
	 */
	public static List<Modifier> getModifiers(CompoundTag modifiers) {
		List<Modifier> traits = new ArrayList<>();
		for (String tag : modifiers.keySet()) {
			// Null for a tag of a trait that no longer exists, which saved gear can carry.
			Modifier trait = ModifierRegistry.loadModifier(tag, modifiers.getCompoundOrEmpty(tag));
			if (trait != null && Config.traitEnabled(trait.tagName())) {
				traits.add(trait);
			}
		}
		return traits;
	}

	/**
	 * Saves what one hook changed in a trait the gear carries: the fields that differ between
	 * {@code before} and {@code after}, and no others. A hook can set off another event, such
	 * as a kill, whose own hooks have saved to the same trait in the meantime.
	 */
	public static void updateModifier(ItemStack item, String tagName, CompoundTag before, CompoundTag after) {
		if (before.equals(after) || !hasRawTrait(item, tagName)) {
			return;
		}

		GearTags.mutate(item, Modifier.MODTAG, modifiers -> {
			CompoundTag saved = modifiers.getCompoundOrEmpty(tagName).copy();
			for (String key : after.keySet()) {
				if (!Objects.equals(after.get(key), before.get(key))) {
					saved.put(key, after.get(key));
				}
			}
			modifiers.put(tagName, saved);
		});
	}

	/**
	 * Rewrites a trait the gear already carries, so a trait can save its own state.
	 * Putting a trait on or taking one off is {@link TraitGrant}'s.
	 */
	public static void updateModifier(ItemStack item, Modifier mod) {

		if (!hasRawTrait(item, mod.tagName())) { // not on the gear, nothing to update
			return;
		}

		GearTags.mutate(item, Modifier.MODTAG, modifiers -> modifiers.put(mod.tagName(), mod.toNBT()));
	}

	public static void setStats(ItemStack stack, float goodness) {
		GearTags.mutate(stack, GearTags.STATS, tag -> tag.putFloat("goodness", goodness));
	}

	public static float getStats(ItemStack stack) {
		return GearTags.read(stack, GearTags.STATS).getFloatOr("goodness", 0f);
	}

	public static float getBiomeTemperature(ItemStack stack) {
		return GearTags.read(stack, GearTags.INFO).getFloatOr("biomeTemp", 0.7f);
	}

	public static String getBiomeKey(ItemStack stack) {
		return GearTags.read(stack, GearTags.INFO).getStringOr("biomeKey", "");
	}

	public static String getDimension(ItemStack stack) {
		return GearTags.read(stack, GearTags.INFO).getStringOr("dimension", "minecraft:overworld");
	}

	public static void setOwnerUUID(ItemStack stack, String uuid) {
		GearTags.mutate(stack, GearTags.INFO, tag -> tag.putString("ownerUUID", uuid));
	}

	public static String getOwnerUUID(ItemStack stack) {
		return GearTags.read(stack, GearTags.INFO).getStringOr("ownerUUID", "");
	}

	public static String getOwnerName(ItemStack stack) {
		return GearTags.read(stack, GearTags.INFO).getStringOr("ownerName", "");
	}

	public static void setTexture(ItemStack stack, int texture) {
		GearTags.mutate(stack, GearTags.COSMETICS, tag -> tag.putInt("texture", texture));

		// Worn armor looks come from the EQUIPPABLE asset id, which tracks the texture index.
		updateEquippable(stack);
	}

	/**
	 * Rebuilds the per-stack EQUIPPABLE component for armor pieces so the equipment
	 * slot and worn texture (equipment asset {@code randomloot:setN}) match the piece
	 * type and cosmetic texture index. No-op for hand tools.
	 */
	public static void updateEquippable(ItemStack stack) {
		ToolType type = getToolType(stack);
		if (!type.isArmor()) {
			return;
		}

		// Rolling gear has no identity yet; finishRoll() re-runs this at the reveal.
		if (isRolling(stack)) {
			return;
		}

		int set = (getTextureIndex(stack) % ARMOR_SET_COUNT) + 1;
		ResourceKey<EquipmentAsset> asset = ResourceKey.create(EquipmentAssets.ROOT_ID,
				Identifier.fromNamespaceAndPath(RandomLoot.MODID, "set" + set));

		stack.set(DataComponents.EQUIPPABLE, Equippable.builder(type.armorSlot()).setAsset(asset).build());
	}

	public static float getTexture(ItemStack stack) {
		int texture = getTextureIndex(stack);

		return typeOffset(getToolType(stack)) + ((float) texture) / 10000.0f;
	}

	/** range_dispatch offset per type; must match the entries in items/tool.json + items/armor.json. */
	public static float typeOffset(ToolType type) {
		return switch (type) {
		case PICKAXE -> 0.1f;
		case SHOVEL -> 0.2f;
		case AXE -> 0.3f;
		case SWORD -> 0.4f;
		case HELMET -> 0.5f;
		case CHESTPLATE -> 0.6f;
		case LEGGINGS -> 0.7f;
		case BOOTS -> 0.8f;
		default -> 0.0f;
		};
	}

	/** How many texture variants exist for the given type. */
	public static int textureCount(ToolType type) {
		return switch (type) {
		case PICKAXE -> 28;
		case AXE -> 24;
		case SHOVEL -> 18;
		case SWORD -> 59;
		case HELMET, CHESTPLATE, LEGGINGS, BOOTS -> ARMOR_SET_COUNT;
		default -> 0;
		};
	}

	public static int getTextureIndex(ItemStack stack) {
		return GearTags.read(stack, GearTags.COSMETICS).getIntOr("texture", 0);
	}

	public static ToolType getToolType(ItemStack item) {
		String type = GearTags.read(item, GearTags.INFO).getStringOr("type", "");
		if (type.isEmpty()) {
			return ToolType.NULL;
		}
		return ToolType.valueOf(type);
	}

	public static void setToolType(ItemStack item, ToolType type) {
		GearTags.mutate(item, GearTags.INFO, tag -> tag.putString("type", type.name()));
	}

	/** Moves the gear {@code count} textures on, wrapping; a type-less stack has none and gets 0. */
	public static void addTexture(ItemStack stack, int count) {
		int max = textureCount(getToolType(stack));
		setTexture(stack, max == 0 ? 0 : (getTextureIndex(stack) + count) % max);
	}

	/**
	 * A player opens a case: gear rolled at their progression, with the case criteria
	 * fired. The caller decides where the item goes (hand slot, inventory, ...).
	 *
	 * <p>We want the loot to get better over time for players, and the opener's
	 * cases-opened stat is what says how far along they are. Goodness rides a square-root
	 * curve of it ({@link GearStats#goodnessForCases}): gear keeps improving without
	 * getting out of hand, a new piece is comparable to the leveled one the player already
	 * carries, and it comes with a clean XP slate so it levels faster again.
	 */
	public static ItemStack openCase(ServerPlayer player) {
		// The case's use stat is awarded after this runs, so this is the cases opened
		// before the one in hand. The curve counts that one itself; the criteria wants
		// it counted, hence the + 1 below.
		int openedBefore = player.getStats().getValue(Stats.ITEM_USED.get(ModItems.CASE.get()));
		float goodness = GearStats.goodnessForCases(openedBefore, Config.GOODNESS.get());

		ItemStack gear = rollAt(player.level(), player.blockPosition(), goodness, player);

		ModCriteria.caseOpened(player, openedBefore + 1, getToolType(gear));
		ModCriteria.traitsObtained(player, gear, TraitObtainedTrigger.SOURCE_GENERATED);

		return gear;
	}

	/**
	 * A machine (a dispenser) opens a case. There is no opener stat to read, so the gear
	 * rides the curve of the most progressed online player, scaled down by config.
	 * Deliberately awards no stats and fires no criteria: dispensers must not farm
	 * progression.
	 */
	public static ItemStack dispenseCase(ServerLevel level, BlockPos pos) {
		int best = 0;
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			best = Math.max(best, p.getStats().getValue(Stats.ITEM_USED.get(ModItems.CASE.get())));
		}
		float goodness = GearStats.goodnessForCases(best, Config.GOODNESS.get() * Config.DISPENSER_GOODNESS.get());

		return rollAt(level, pos, goodness, null);
	}

	private static ItemStack rollAt(ServerLevel level, BlockPos pos, float goodness, @Nullable Player opener) {
		return stamp(GearRoll.roll(goodness, sceneAt(level, pos, opener), Config.ARMOR_CHANCE.get(), level.getRandom()));
	}

	/**
	 * Builds a tool/armor piece of the given type and goodness: stats, biome + owner
	 * data, name/lore, random texture, and {@code floor(goodness / 2)} starting traits.
	 * At goodness 0 that is base gear with no traits, which is what
	 * {@code /randomloot give} hands out.
	 */
	public static ItemStack buildTool(@Nullable Player player, ServerLevel level, BlockPos pos, ToolType type,
			float goodness) {
		return stamp(GearRoll.ofType(type, goodness, sceneAt(level, pos, player), level.getRandom()));
	}

	/** Reads what a {@link GearRoll} needs to know about where, and for whom, gear is being made. */
	private static GearRoll.Scene sceneAt(ServerLevel level, BlockPos pos, @Nullable Player opener) {
		Holder<Biome> biomeHolder = level.getBiome(pos);

		String biomeKey = "unknown";
		if (biomeHolder.unwrapKey().isPresent()) {
			biomeKey = biomeHolder.unwrapKey().get().identifier().toString();
		} else {
			// Fallback: search registry for this biome
			Registry<Biome> biomeRegistry = level.registryAccess().lookupOrThrow(Registries.BIOME);
			for (var entry : biomeRegistry.entrySet()) {
				if (entry.getValue() == biomeHolder.value()) {
					biomeKey = entry.getKey().identifier().toString();
					break;
				}
			}
		}

		GearRoll.Place place = new GearRoll.Place(biomeKey, biomeHolder.value().getBaseTemperature(),
				level.dimension().identifier().toString());
		long worldSeed = level.getSeed();
		GearRoll.Owner owner = opener == null ? null
				: new GearRoll.Owner(opener.getStringUUID(), opener.getDisplayName().getString());

		return new GearRoll.Scene(place, worldSeed, level.isRaining(), owner);
	}

	/**
	 * Makes the item a {@link GearRoll} decided on. This is the one place generated gear
	 * is written: every namespace goes on raw, and the vanilla components that derive
	 * from them are built once at the end instead of once per field.
	 */
	public static ItemStack stamp(GearRoll.Rolled rolled) {
		ToolType type = rolled.type();
		ItemStack gear = new ItemStack(type.isArmor() ? ModItems.ARMOR.get() : ModItems.TOOL.get());

		CompoundTag stats = new CompoundTag();
		stats.putFloat("goodness", rolled.goodness());
		GearTags.write(gear, GearTags.STATS, stats);

		CompoundTag info = new CompoundTag();
		info.putString("type", type.name());
		info.putFloat("biomeTemp", rolled.place().temperature());
		info.putString("biomeKey", rolled.place().biomeKey());
		info.putString("dimension", rolled.place().dimension());
		// Owner data is what Soulbound checks.
		if (rolled.owner() != null) {
			info.putString("ownerUUID", rolled.owner().uuid());
			info.putString("ownerName", rolled.owner().name());
		}
		GearTags.write(gear, GearTags.INFO, info);

		if (!rolled.traits().isEmpty()) {
			GearTags.write(gear, Modifier.MODTAG, rolled.traits().copy());
		}

		CompoundTag lore = new CompoundTag();
		lore.putString("itemLore", rolled.lore());
		GearTags.write(gear, GearTags.LORE, lore);

		CompoundTag cosmetics = new CompoundTag();
		cosmetics.putInt("texture", rolled.texture());
		GearTags.write(gear, GearTags.COSMETICS, cosmetics);

		setItemName(gear, rolled.name(), rolled.nameColor());

		// Worn armor's slot and look come from the type and texture just written.
		updateEquippable(gear);
		refreshDerivedComponents(gear);

		return gear;
	}

	/** A registry id as words: {@code minecraft:dark_forest} becomes "Dark Forest". */
	public static String titleCase(String id) {
		StringBuilder result = new StringBuilder();
		for (String word : id.substring(id.indexOf(':') + 1).split("_")) {
			if (word.isEmpty()) {
				continue;
			}
			if (!result.isEmpty()) {
				result.append(' ');
			}
			result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return result.toString();
	}

	private static final int[] ROMAN_VALUES = { 1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1 };
	private static final String[] ROMAN_SYMBOLS = { "M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV",
			"I" };

	public static String roman(int input) {
		if (input < 1 || input > 3999)
			return "Invalid Roman Number Value";
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < ROMAN_VALUES.length; i++) {
			while (input >= ROMAN_VALUES[i]) {
				s.append(ROMAN_SYMBOLS[i]);
				input -= ROMAN_VALUES[i];
			}
		}
		return s.toString();
	}

}
