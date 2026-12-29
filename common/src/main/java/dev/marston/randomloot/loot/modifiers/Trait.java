package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.NameGenerator;
import dev.marston.randomloot.loot.ToolType;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A trait on a piece of gear: its {@link TraitDeclaration} plus what the gear stores for
 * it - a name, a level and whatever its {@link TraitEffect effects} keep.
 *
 * <p>There is one class for every trait. What a trait is comes from its definition file,
 * and what it does from the effects listed there. Instances come from
 * {@link ModifierRegistry}, never from {@code new}.
 */
public final class Trait implements Modifier {

	/** The temperature a Grace's forger is picked for: the temperate band. */
	private static final float FORGER_TEMPERATURE = 0.5f;

	final TraitDeclaration declaration;
	private final List<TraitEffect> effects;

	/** What gear shows the trait as. Stored, so gear keeps a name the definition has since changed. */
	private String name;
	private int level;
	/** The trait's {@link Counters}, as they were when it was loaded. */
	private CompoundTag counters = new CompoundTag();

	Trait(TraitDeclaration declaration) {
		this.declaration = declaration;
		this.name = declaration.name;
		this.level = declaration.minLevel;

		List<TraitEffect> effects = new ArrayList<>(declaration.effects.size());
		for (EffectDeclaration declared : declaration.effects) {
			TraitEffect effect = declared.factory().get();
			effect.bind(this, declared);
			effects.add(effect);
		}
		this.effects = effects;
	}

	@Override
	public List<TraitEffect> effects() {
		return this.effects;
	}

	/** How many levels above a fresh grant the trait is: 0 for a new one, and for one that does not level. */
	int step() {
		return this.level - this.declaration.minLevel;
	}

	@Override
	public String tagName() {
		return this.declaration.tag;
	}

	@Override
	public ChatFormatting color() {
		return this.declaration.color;
	}

	@Override
	public int weight() {
		return this.declaration.weight;
	}

	@Override
	public Set<TraitDeclaration.Group> wikiGroups() {
		return this.declaration.groups;
	}

	@Override
	@Nullable
	public Habitat foundIn() {
		return this.declaration.foundIn;
	}

	@Override
	public boolean forTool(ToolType type) {
		return this.declaration.fits.contains(type);
	}

	@Override
	public boolean compatible(Modifier mod) {
		return !(mod instanceof Trait other) || !this.declaration.excludes(other.declaration);
	}

	@Override
	public String description() {
		return TraitText.fill(this.declaration.description, this.effects);
	}

	@Override
	public Component writeDetailsToLore(@Nullable Level level) {
		for (TraitEffect effect : this.effects) {
			Component details = effect.writeDetailsToLore(level);
			if (details != null) {
				return details;
			}
		}
		return null;
	}

	/**
	 * The stored name, with a roman numeral from the second level up. The house style: a
	 * freshly granted trait shows no numeral, and the first upgrade shows "II".
	 */
	@Override
	public String name() {
		if (this.declaration.maxedName != null && !canLevel()) {
			return this.declaration.maxedName;
		}
		if (!this.declaration.levels || step() == 0) {
			return this.name;
		}
		return this.name + " " + LootUtils.roman(step() + 1);
	}

	@Override
	public boolean hasDynamicName() {
		return this.declaration.namedAfterForger;
	}

	@Override
	public boolean canLevel() {
		return this.declaration.levels && this.level < this.declaration.maxLevel;
	}

	@Override
	public void levelUp() {
		this.level++;
	}

	/** Everything the trait keeps on gear: its name, its level if it has one, and its effects' stored fields. */
	@Override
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
		if (!this.counters.isEmpty()) {
			tag.put(Counters.KEY, this.counters.copy());
		}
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
		this.counters = tag.getCompoundOrEmpty(Counters.KEY).copy();
	}

	/** For a tooltip: what one of the trait's counters is at. */
	int counter(String name, long time) {
		return Counters.get(this.counters, name, time);
	}

	private String forged(String forger) {
		return forger + "'s " + this.declaration.name;
	}

	/** A new instance of this trait holding what {@code tag} stores. */
	@Override
	public Trait fromNBT(CompoundTag tag) {
		Trait trait = this.declaration.create();
		trait.load(tag);
		return trait;
	}

	@Override
	public Modifier granted(RandomSource random) {
		Trait fresh = fromNBT(toNBT());
		for (TraitEffect effect : fresh.effects) {
			effect.granted(random);
		}
		return fresh;
	}

	/** A trait named after a forger takes the world's, so the same world always credits the same one. */
	@Override
	public Modifier forWorld(long worldSeed) {
		if (!this.declaration.namedAfterForger) {
			return this;
		}
		Trait forged = fromNBT(toNBT());
		forged.name = forged(NameGenerator.forgerForWorld(worldSeed, FORGER_TEMPERATURE));
		return forged;
	}

	@Override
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

	@Override
	public Component displayDescription() {
		String key = this.declaration.translationKey("description");
		return key == null ? Component.literal(description()) : Component.translatableWithFallback(key, description());
	}
}
