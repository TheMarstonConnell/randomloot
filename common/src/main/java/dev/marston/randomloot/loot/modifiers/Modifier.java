package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.NameGenerator;
import dev.marston.randomloot.loot.ToolType;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * A trait on a piece of gear: its {@link TraitDeclaration} plus what the gear stores for
 * it - a name, a level and whatever its {@link TraitEffect effects} keep.
 *
 * <p>There is one class for every trait. What a trait is comes from its definition file,
 * and what it does from the effects listed there. Instances come from
 * {@link ModifierRegistry}, never from {@code new}.
 */
public final class Modifier {

	public static final String MODTAG = "modifiers";
	static final String NAME = "name";

	/** The temperature a Grace's forger is picked for: the temperate band. */
	private static final float FORGER_TEMPERATURE = 0.5f;

	final TraitDeclaration declaration;
	private final List<TraitEffect> effects;

	/** What gear shows the trait as. Stored, so gear keeps a name the definition has since changed. */
	private String name;
	private int level;
	/** The trait's {@link Counters}, as they were when it was loaded. */
	private CompoundTag counters = new CompoundTag();

	Modifier(TraitDeclaration declaration) {
		this.declaration = declaration;
		this.name = declaration.name;
		this.level = declaration.minLevel;

		this.effects = declaration.effects.stream().map(effect -> new TraitEffect(this, effect, null)).toList();
	}

	/** What the trait does, in the order its definition lists it. */
	public List<TraitEffect> effects() {
		return this.effects;
	}

	/** How many levels above a fresh grant the trait is: 0 for a new one, and for one that does not level. */
	int step() {
		return this.level - this.declaration.minLevel;
	}

	/** What gear stores the trait under; see {@link ModifierRegistry#tagOf}. */
	public String tagName() {
		return this.declaration.tag;
	}

	public ChatFormatting color() {
		return this.declaration.color;
	}

	/** How likely the trait is to be rolled next to the others the gear could take. 0 is never. */
	public int weight() {
		return this.declaration.weight;
	}

	/** The wiki sections the trait is listed under. */
	public Set<TraitDeclaration.Group> wikiGroups() {
		return this.declaration.groups;
	}

	/** Where gear has to come from to take the trait, or null for anywhere. */
	@Nullable
	public Habitat foundIn() {
		return this.declaration.foundIn;
	}

	public boolean forTool(ToolType type) {
		return this.declaration.fits.contains(type);
	}

	public boolean compatible(Modifier mod) {
		return !this.declaration.excludes(mod.declaration);
	}

	public String description() {
		return TraitText.fill("description", this.declaration.description, this.effects);
	}

	public Component writeDetailsToLore(@Nullable Level level) {
		return TraitText.details(this.effects, level);
	}

	/**
	 * The stored name, with a roman numeral from the second level up. The house style: a
	 * freshly granted trait shows no numeral, and the first upgrade shows "II".
	 */
	public String name() {
		if (this.declaration.maxedName != null && !canLevel()) {
			return this.declaration.maxedName;
		}
		if (!this.declaration.levels || step() == 0) {
			return this.name;
		}
		return this.name + " " + LootUtils.roman(step() + 1);
	}

	/**
	 * True for modifiers whose name is generated per instance (e.g. DirtPlace's random
	 * "<Forger>'s Grace"). These get no lang entry and always display their stored name.
	 */
	public boolean hasDynamicName() {
		return this.declaration.namedAfterForger;
	}

	public boolean canLevel() {
		return this.declaration.levels && this.level < this.declaration.maxLevel;
	}

	public void levelUp() {
		this.level++;
	}

	/** Everything the trait keeps on gear: its name, its level if it has one, and its effects' stored fields. */
	public CompoundTag toNBT() {
		CompoundTag tag = new CompoundTag();
		tag.putString(NAME, this.name);

		if (this.declaration.levels) {
			StoredLevels where = this.declaration.storedLevels;
			tag.putInt(where.key(), this.level);
			if (where.mirror() != null) {
				tag.putInt(where.mirror(), this.level);
			}
		}

		for (TraitEffect effect : this.effects) {
			for (Stored<?> field : effect.stored) {
				field.save(tag);
			}
		}
		Counters.save(tagName(), this.counters, tag);
		return tag;
	}

	/** Reads back what {@link #toNBT} wrote. Anything the gear does not have keeps its starting value. */
	void load(CompoundTag tag) {
		String storedName = tag.getStringOr(NAME, null);
		if (storedName != null) {
			this.name = storedName;
		} else if (this.declaration.namedAfterForger) {
			// Every grant writes a name, so only a stored tag that lost its own gets here.
			this.name = forged(NameGenerator.generateForger(RandomSource.create(), FORGER_TEMPERATURE));
		}

		if (this.declaration.levels) {
			StoredLevels where = this.declaration.storedLevels;
			int fallback = this.declaration.minLevel;
			if (where.mirror() != null) {
				fallback = tag.getIntOr(where.mirror(), fallback);
			}
			// Gear from before the level key was unified keeps its level.
			this.level = where.key().equals(ModifierConstants.LEVEL) ? ModifierConstants.getLevel(tag, fallback)
					: tag.getIntOr(where.key(), fallback);
			if (where.capsOnLoad()) {
				this.level = Math.min(this.level, this.declaration.maxLevel);
			}
		}

		for (TraitEffect effect : this.effects) {
			for (Stored<?> field : effect.stored) {
				field.load(tag);
			}
		}
		this.counters = Counters.load(tagName(), tag);
	}

	/** For a tooltip: what one of the trait's counters is at. */
	int counter(String name, long time) {
		return Counters.get(this.counters, name, time);
	}

	/** The kind of entity a counter is highest for, or null. */
	@Nullable
	String mostCounted(String counter, long time) {
		return Counters.most(this.counters, counter, time);
	}

	private String forged(String forger) {
		return forger + "'s " + this.declaration.name;
	}

	/** A new instance of this trait holding what {@code tag} stores. */
	public Modifier fromNBT(CompoundTag tag) {
		Modifier trait = this.declaration.create();
		trait.load(tag);
		return trait;
	}

	/**
	 * This trait as a fresh grant puts it on gear: a new instance holding the same
	 * state, with anything the trait rolls per grant drawn from {@code random}. No two
	 * grants share an instance, so nothing one piece of gear does to its trait can
	 * reach another's.
	 */
	public Modifier granted(RandomSource random) {
		Modifier fresh = fromNBT(toNBT());
		for (TraitEffect effect : fresh.effects) {
			effect.granted.accept(random);
		}
		return fresh;
	}

	/** A trait named after a forger takes the world's, so the same world always credits the same one. */
	public Modifier forWorld(long worldSeed) {
		if (!this.declaration.namedAfterForger) {
			return this;
		}
		Modifier forged = fromNBT(toNBT());
		forged.name = forged(NameGenerator.forgerForWorld(worldSeed, FORGER_TEMPERATURE));
		return forged;
	}

	/**
	 * Translatable display name, keyed {@code modifier.randomloot.<tag>.name} with the
	 * raw English {@link #name()} as fallback. A trait from another namespace is keyed
	 * {@code modifier.<namespace>.<path>.name}, and one whose definition a datapack
	 * renamed shows the pack's text. Use this for anything player-facing.
	 */
	public Component displayName() {
		String full = name();
		String key = this.declaration.translationKey("name");
		if (hasDynamicName() || key == null || !full.startsWith(this.name)) {
			// Custom full names (e.g. a declared maxed name like "Unbreakable") stay literal so
			// a base-name lang entry can't mask them.
			return Component.literal(full);
		}
		// Translate the base name but keep any level suffix: "Poisonous II" becomes
		// "<translated Poisonous> II".
		return Component.translatableWithFallback(key, this.name).append(full.substring(this.name.length()));
	}

	/**
	 * Translatable description, keyed {@code modifier.randomloot.<tag>.description} with
	 * {@link #description()} as fallback. Leveling traits ship no lang entry on purpose:
	 * their descriptions bake in live power/duration values, so the dynamic English
	 * fallback is more accurate than a frozen translation.
	 */
	public Component displayDescription() {
		String key = this.declaration.translationKey("description");
		return key == null ? Component.literal(description()) : Component.translatableWithFallback(key, description());
	}

	/** The trait's line in a gear tooltip: its display name in its colour. */
	public Component loreLine() {
		return makeComp(displayName()).withStyle(color());
	}

	public static MutableComponent makeComp(String text, ChatFormatting color) {
		return Component.empty().append(text).withStyle(color);
	}

	public static MutableComponent makeComp(Component compIn) {
		return Component.empty().append(compIn);
	}

	public static void TrackEntityParticle(Level level, Entity e, ParticleOptions particleType) {
		if (!level.isClientSide()) {
			Random r = new Random();

			ServerLevel sl = ((ServerLevel) level);

			for (int i = 0; i < 32; ++i) {
				double d0 = (double) (r.nextFloat() * 2.0F - 1.0F);
				double d1 = (double) (r.nextFloat() * 2.0F - 1.0F);
				double d2 = (double) (r.nextFloat() * 2.0F - 1.0F);
				if (!(d0 * d0 + d1 * d1 + d2 * d2 > 1.0D)) {
					double d3 = e.getX(d0 / 4.0D);
					double d4 = e.getY(0.5D + d1 / 4.0D);
					double d5 = e.getZ(d2 / 4.0D);
					sl.sendParticles(particleType, d3, d4, d5, 1, d0, d1 + 0.2D, d2, 0.0D);
				}
			}

		}
	}
}
