package dev.marston.randomloot.stats;

import java.util.Locale;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.GearStats;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.platform.Services;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatFormatter;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;

/**
 * Every tracked stat: a per-player number on the vanilla Statistics screen, which is also
 * the scoreboard criterion {@code minecraft.custom:randomloot.<id>}.
 *
 * <p>A stat is one constant here - id, name, how it is shown and what it counts - and its
 * registration, its lang entry and its STATS.md row derive from that. The screen sorts by
 * name, so the shared prefix {@link #displayName} adds keeps the mod's stats together.
 */
public enum ModStat {
	CASES_OPENED("Cases Opened", "Loot Cases you have opened by hand."),
	NEXT_GOODNESS("Next Case Goodness", Format.HUNDREDTHS,
			"The goodness your next case will roll. It rises with every case you open."),
	BEST_GOODNESS("Best Gear Goodness", Format.HUNDREDTHS,
			"The highest goodness of any gear you have pulled from a case or leveled up."),
	PICKAXES_FOUND("Pickaxes Found", "Pickaxes pulled from your cases."),
	AXES_FOUND("Axes Found", "Axes pulled from your cases."),
	SHOVELS_FOUND("Shovels Found", "Shovels pulled from your cases."),
	SWORDS_FOUND("Swords Found", "Swords pulled from your cases."),
	HELMETS_FOUND("Helmets Found", "Helmets pulled from your cases."),
	CHESTPLATES_FOUND("Chestplates Found", "Chestplates pulled from your cases."),
	LEGGINGS_FOUND("Leggings Found", "Leggings pulled from your cases."),
	BOOTS_FOUND("Boots Found", "Boots pulled from your cases."),
	TRAITS_FOUND("Traits Found", "Traits that were already on the gear you pulled from cases."),

	GEAR_XP("Gear XP Earned", "XP your gear has earned while you used it."),
	GEAR_LEVELS("Gear Levels Gained", "Levels your gear has gained, all pieces together."),
	HIGHEST_LEVEL("Highest Gear Level", "The highest level any of your gear has reached."),
	TRAITS_LEARNED("Traits Learned", "Bonus traits, or trait levels, your gear rolled by leveling up."),
	TRAITS_ADDED("Traits Added", "Traits, or trait levels, you added with an Addition Template."),
	TRAITS_REMOVED("Traits Removed", "Traits you took off with a Subtraction Template."),

	BLOCKS_MINED("Blocks Mined", "Blocks you mined with a Random Tool."),
	EXTRA_BLOCKS("Extra Blocks Broken", "Further blocks that traits such as Veiny and Excavator broke for you."),
	BLOCKS_PLACED("Blocks Placed by Traits", "Blocks you placed, or fires you lit, with a trait."),
	MINERALS_FOUND("Prospector Finds", "Times Prospector turned up bonus minerals."),
	HITS_LANDED("Hits Landed", "Melee hits you landed with a Random Tool."),
	KILLS("Kills", "Mobs and players you killed with a Random Tool in hand."),
	DAMAGE_DEALT("Damage Dealt", Format.TENTHS, "Melee damage you dealt with a Random Tool in hand."),
	DAMAGE_TAKEN("Damage Taken in Armor", Format.TENTHS, "Damage you took while wearing Random Armor."),
	DAMAGE_PREVENTED("Damage Prevented", Format.TENTHS,
			"Damage that armor traits such as Bulwark and Featherweight spared you."),
	DURABILITY_SAVED("Durability Saved", "Durability that traits such as Unbreaking kept your gear from losing."),
	DURABILITY_MENDED("Durability Mended", "Durability that traits such as Living gave back to your gear."),

	EXECUTIONS("Executions", "Finishing blows Executioner dealt for you."),
	LIGHTNING_STRIKES("Lightning Strikes", "Lightning bolts that traits such as Charged called down."),
	FIREBALLS_THROWN("Fireballs Thrown", "Fireballs you threw with a trait such as Flame Thrower."),
	TELEPORTS("Void Teleports", "Teleports you made with a trait such as Void-Touched."),
	BEES_RELEASED("Bees Released", "Bees that traits such as Hailey's Wrath sent out.");

	/** How a stat's whole number is shown. Stats are ints, so fractions are stored scaled up. */
	private enum Format {
		WHOLE(1, StatFormatter.DEFAULT),
		TENTHS(10, StatFormatter.DIVIDE_BY_TEN),
		HUNDREDTHS(100, value -> StatFormatter.DECIMAL_FORMAT.format(value * 0.01));

		private final int scale;
		private final StatFormatter formatter;

		Format(int scale, StatFormatter formatter) {
			this.scale = scale;
			this.formatter = formatter;
		}
	}

	private final String title;
	private final Format format;
	private final String description;
	private final Supplier<Identifier> registered;

	ModStat(String title, String description) {
		this(title, Format.WHOLE, description);
	}

	ModStat(String title, Format format, String description) {
		this.title = title;
		this.format = format;
		this.description = description;
		this.registered = Services.REG.register(Registries.CUSTOM_STAT, id(),
				() -> Identifier.fromNamespaceAndPath(RandomLoot.MODID, id()));
	}

	/** Classloads the enum so the registrations above run. */
	public static void init() {
	}

	/**
	 * Creates every stat with its formatter. The Statistics screen lists only stats that
	 * have been created, and the first creation fixes the formatter, so this has to come
	 * right after registration.
	 */
	public static void createAll() {
		for (ModStat stat : values()) {
			stat.stat();
		}
	}

	/** Saved in players' stat files and used by scoreboards: never rename a released constant. */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String displayName() {
		return "Random Loot: " + this.title;
	}

	public String description() {
		return this.description;
	}

	/** The key the Statistics screen looks the name up by. */
	public String translationKey() {
		return "stat." + RandomLoot.MODID + "." + id();
	}

	public Stat<Identifier> stat() {
		return Stats.CUSTOM.get(this.registered.get(), this.format.formatter);
	}

	/** The stored number: hundredths or tenths for a stat shown with decimals. */
	public int get(ServerPlayer player) {
		return player.getStats().getValue(stat());
	}

	public void award(@Nullable Entity who) {
		award(who, 1);
	}

	/** Adds to the stat. Does nothing on the client, and for anyone who is not a player. */
	public void award(@Nullable Entity who, float amount) {
		if (who instanceof ServerPlayer player) {
			add(player, scaled(amount));
		}
	}

	/** Lifts the stat to {@code value} if it is below that. */
	public void raiseTo(@Nullable Entity who, float value) {
		if (who instanceof ServerPlayer player) {
			add(player, Math.max(0, scaled(value) - get(player)));
		}
	}

	private void set(ServerPlayer player, float value) {
		add(player, scaled(value) - get(player));
	}

	private int scaled(float amount) {
		return Math.round(amount * this.format.scale);
	}

	/** Every change goes through awardStat, which moves scoreboard objectives along; setValue does not. */
	private void add(ServerPlayer player, int points) {
		if (points != 0) {
			player.awardStat(stat(), points);
		}
	}

	/**
	 * Brings the two progress stats in line with the case's vanilla use count, which is
	 * what gear is rolled from. Run after each opened case, and on joining, so a player
	 * from before these stats existed sees their real numbers and a changed goodness rate
	 * is picked up.
	 */
	public static void syncProgress(ServerPlayer player) {
		int opened = LootUtils.casesOpened(player);
		CASES_OPENED.set(player, opened);
		NEXT_GOODNESS.set(player, GearStats.goodnessForCases(opened, Config.GOODNESS.get()));
	}

	/** The stat that counts gear of this type pulled from cases. */
	public static ModStat found(ToolType type) {
		return switch (type) {
		case PICKAXE -> PICKAXES_FOUND;
		case AXE -> AXES_FOUND;
		case SHOVEL -> SHOVELS_FOUND;
		case SWORD -> SWORDS_FOUND;
		case HELMET -> HELMETS_FOUND;
		case CHESTPLATE -> CHESTPLATES_FOUND;
		case LEGGINGS -> LEGGINGS_FOUND;
		case BOOTS -> BOOTS_FOUND;
		case NULL -> throw new IllegalArgumentException("gear from a case always has a type");
		};
	}
}
