package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import net.minecraft.ChatFormatting;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Trait declaration: a trait definition file, read. Everything about a trait is in it:
 * its name and colour, the gear it fits, how it levels, what it cannot share gear with,
 * how likely it is to be rolled, and the list of {@link TraitEffect effects} that do the
 * work. TRAITS.md documents the file.
 *
 * <p>The registry makes a fresh {@link Trait} from the declaration for every grant and
 * every load, so no two pieces of gear ever share a trait object.
 */
public final class TraitDeclaration {

	/** The wiki's sections. A trait is listed under each group its definition names. */
	public enum Group {
		BREAKERS, USERS, HURTERS, HOLDERS, STATS, WEARERS, MISC
	}

	/** How likely a trait is to be rolled, next to the others, when its definition does not say. */
	public static final int DEFAULT_WEIGHT = 10;

	/** The highest level a trait may have. Every level is checked as the definition is read. */
	private static final int MAX_LEVEL = 1000;

	/** The sets of gear a definition can name with a #. */
	private static final Map<String, Set<ToolType>> GEAR_SETS = Map.of(
			"weapons", EnumSet.of(ToolType.SWORD, ToolType.AXE),
			"mining_tools", EnumSet.of(ToolType.PICKAXE, ToolType.AXE, ToolType.SHOVEL),
			"armor", gear(ToolType::isArmor),
			// Everything that is not armor: the fit of a trait whose effects only run for gear
			// in a hand. On armor it would be a dead trait with a tooltip.
			"hand_held", gear(type -> !type.isArmor()),
			"any", EnumSet.allOf(ToolType.class));

	final String tag;
	final String name;
	final String description;
	final ChatFormatting color;
	final Set<ToolType> fits;
	final Set<Group> groups;
	final Set<String> excludes;
	/** The traits its effects ask about. */
	final Set<String> mentions;
	final boolean levels;
	final int minLevel;
	final int maxLevel;
	final StoredLevels storedLevels;
	/** Null unless the trait has a name of its own once it cannot level further. */
	@Nullable
	final String maxedName;
	/** Gear shows the trait as "&lt;Forger&gt;'s &lt;name&gt;", with the world's forger. */
	final boolean namedAfterForger;
	@Nullable
	final Habitat foundIn;
	final int weight;
	final List<EffectDeclaration> effects;
	/** Whether an effect answers right-clicks. Gear answers one once, so it carries only one such trait. */
	final boolean rightClick;

	/** The definition as it was read, which is also what clients are sent. */
	final JsonElement source;
	/** False when a datapack changed what the mod's own translation says. */
	private boolean translateName = true;
	private boolean translateDescription = true;

	/**
	 * Reads a definition.
	 *
	 * @param client reading what a server sent: parts only the server runs are skipped,
	 *               since they may refer to data the client does not have
	 * @throws JsonParseException naming the field that is wrong
	 */
	static TraitDeclaration read(String tag, JsonElement json, DynamicOps<JsonElement> ops, boolean client) {
		return new TraitDeclaration(tag, json, new JsonFields(json, ops, "", client));
	}

	private TraitDeclaration(String tag, JsonElement source, JsonFields fields) {
		this.tag = tag;
		this.source = source;
		this.name = fields.string("name");
		this.description = fields.string("description");
		this.color = fields.choice("color", ChatFormatting.class, ChatFormatting.WHITE);
		if (this.color.ordinal() > ChatFormatting.WHITE.ordinal()) {
			throw new JsonParseException("color should be a colour, not " + this.color.name().toLowerCase(Locale.ROOT));
		}
		this.fits = readFits(fields);

		EnumSet<Group> groups = EnumSet.noneOf(Group.class);
		for (String group : fields.decode("wiki_groups", Codec.STRING.listOf(), List.of())) {
			try {
				groups.add(Group.valueOf(group.toUpperCase(Locale.ROOT)));
			} catch (IllegalArgumentException e) {
				throw new JsonParseException("wiki_groups: there is no group " + group);
			}
		}
		this.groups = Collections.unmodifiableSet(groups);

		Set<String> excludes = new HashSet<>();
		for (String other : fields.decode("excludes", Codec.STRING.listOf(), List.of())) {
			excludes.add(ModifierRegistry.tagOf(other));
		}
		this.excludes = Collections.unmodifiableSet(excludes);

		this.levels = fields.has("levels");
		if (this.levels) {
			JsonFields levels = fields.child(fields.require("levels"), "levels");
			this.minLevel = levels.whole("min", 1, 0);
			this.maxLevel = levels.decode("max", Codec.INT);
			levels.finish();
			if (this.maxLevel < this.minLevel) {
				throw new JsonParseException("levels.max is below levels.min");
			}
			if (this.maxLevel > MAX_LEVEL) {
				throw new JsonParseException("levels.max should be at most " + MAX_LEVEL + ", not " + this.maxLevel);
			}
		} else {
			this.minLevel = 0;
			this.maxLevel = 0;
		}
		this.storedLevels = StoredLevels.of(tag);
		this.maxedName = fields.decode("maxed_name", Codec.STRING, null);
		this.namedAfterForger = fields.flag("named_after_forger", false);
		this.foundIn = fields.has("found_in") ? Habitat.read(fields.child(fields.require("found_in"), "found_in")) : null;
		this.weight = fields.whole("weight", DEFAULT_WEIGHT, 0);
		fields.steps = this.maxLevel - this.minLevel;
		fields.onArmor = this.fits.stream().anyMatch(ToolType::isArmor);
		this.effects = readEffects(fields);
		this.mentions = Set.copyOf(fields.mentioned);
		fields.finish();

		this.rightClick = check().effects().stream().anyMatch(effect -> effect.answers(On.USE) || effect.answers(On.USE_ON_BLOCK));
	}

	private static Set<ToolType> gear(Predicate<ToolType> which) {
		return Stream.of(ToolType.values()).filter(which).collect(Collectors.toCollection(() -> EnumSet.noneOf(ToolType.class)));
	}

	private static Set<ToolType> readFits(JsonFields fields) {
		EnumSet<ToolType> fits = EnumSet.noneOf(ToolType.class);
		for (String entry : fields.decode("fits", Codec.STRING.listOf())) {
			if (entry.startsWith("#")) {
				Set<ToolType> set = GEAR_SETS.get(entry.substring(1));
				if (set == null) {
					throw new JsonParseException("fits: there is no gear set " + entry + ", only " + GEAR_SETS.keySet());
				}
				fits.addAll(set);
				continue;
			}
			try {
				fits.add(ToolType.valueOf(entry.toUpperCase(Locale.ROOT)));
			} catch (IllegalArgumentException e) {
				throw new JsonParseException("fits: there is no gear type " + entry);
			}
		}
		if (fits.isEmpty()) {
			throw new JsonParseException("fits should name at least one gear type");
		}
		return Collections.unmodifiableSet(fits);
	}

	private static List<EffectDeclaration> readEffects(JsonFields fields) {
		if (!(fields.require("effects") instanceof JsonArray list) || list.isEmpty()) {
			throw new JsonParseException("effects should be a list with at least one effect");
		}
		List<EffectDeclaration> effects = new ArrayList<>();
		for (JsonElement json : list) {
			effects.add(TraitEffectTypes.read(fields.effect(json, "effects[" + effects.size() + "]")));
		}
		fields.countersRead.forEach((counter, where) -> {
			if (!fields.counted.contains(counter)) {
				throw new JsonParseException(where + ": no count effect of this trait counts " + (counter.endsWith(Counters.PER_TYPE)
						? counter.substring(0, counter.length() - 1) + " with per_type" : counter));
			}
		});
		return List.copyOf(effects);
	}

	/**
	 * Makes one trait and looks for what only shows then: two effects storing the same
	 * field on gear, and a description that refers to nothing.
	 */
	private Trait check() {
		Trait trait = create();
		Set<String> keys = new HashSet<>(Set.of(Modifier.NAME, Counters.KEY));
		if (Counters.shippedKey(this.tag) != null) {
			keys.add(Counters.shippedKey(this.tag));
		}
		if (this.levels) {
			keys.add(this.storedLevels.key());
			if (this.storedLevels.mirror() != null) {
				keys.add(this.storedLevels.mirror());
			}
		}
		for (TraitEffect effect : trait.effects()) {
			for (Stored<?> field : effect.stored) {
				if (!keys.add(field.key())) {
					throw new JsonParseException("two of the effects both store \"" + field.key()
							+ "\" on the gear, so they cannot share a trait");
				}
			}
		}
		trait.description();
		trait.writeDetailsToLore(null);
		return trait;
	}

	/** The mod's own translations stay in use only for what this definition leaves as {@code builtIn} has it. */
	void compareTo(TraitDeclaration builtIn) {
		this.translateName = this.name.equals(builtIn.name);
		this.translateDescription = this.description.equals(builtIn.description)
				&& Objects.equals(part(this, "levels"), part(builtIn, "levels"))
				&& part(this, "effects").equals(part(builtIn, "effects"));
	}

	private static JsonElement part(TraitDeclaration declaration, String key) {
		return declaration.source.getAsJsonObject().get(key);
	}

	/** The translation key of the trait's name or description, or null when it should not be translated. */
	@Nullable
	String translationKey(String what) {
		if (!(what.equals("name") ? this.translateName : this.translateDescription)) {
			return null;
		}
		String owner = this.tag.contains(":") ? this.tag.replace(':', '.') : RandomLoot.MODID + "." + this.tag;
		return "modifier." + owner + "." + what;
	}

	/**
	 * Whether this trait and {@code other} cannot share a piece of gear. The same answer
	 * whichever of the two is asked, from whichever of them declared it.
	 */
	boolean excludes(TraitDeclaration other) {
		if (other.tag.equals(this.tag)) {
			return false;
		}
		return this.excludes.contains(other.tag) || other.excludes.contains(this.tag)
				|| this.rightClick && other.rightClick;
	}

	/** A new instance of the trait, as a fresh grant starts out. */
	Trait create() {
		return new Trait(this);
	}
}
