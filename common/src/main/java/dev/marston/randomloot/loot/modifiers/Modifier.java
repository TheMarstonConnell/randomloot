package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.ToolType;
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

import java.util.List;
import java.util.Random;
import java.util.Set;

public interface Modifier {

	public static MutableComponent makeComp(String text, ChatFormatting color) {
		MutableComponent comp = Component.empty();
		comp.append(text);
		comp = comp.withStyle(color);

		return comp;
	}

	public static MutableComponent makeComp(Component compIn) {
		MutableComponent comp = Component.empty();
		comp.append(compIn);
		return comp;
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

	public static final String MODTAG = "modifiers";

	static final String NAME = "name";

	/** What gear stores the trait under; see {@link ModifierRegistry#tagOf}. */
	public String tagName();

	/** What the trait does, in the order its definition lists it. */
	List<TraitEffect> effects();

	/** How likely the trait is to be rolled next to the others the gear could take. 0 is never. */
	int weight();

	/** The wiki sections the trait is listed under. */
	Set<TraitDeclaration.Group> wikiGroups();

	/** Where gear has to come from to take the trait, or null for anywhere. */
	@Nullable
	Habitat foundIn();

	/** The trait's first effect of a kind - a hook interface or an effect class - or null. */
	@Nullable
	default <T> T effect(Class<T> kind) {
		for (TraitEffect effect : effects()) {
			if (effect.answers(kind)) {
				return kind.cast(effect);
			}
		}
		return null;
	}

	public String description();

	public String name();

	/**
	 * True for modifiers whose name is generated per instance (e.g. DirtPlace's random
	 * "<Forger>'s Grace"). These get no lang entry and always display their stored name.
	 */
	default boolean hasDynamicName() {
		return false;
	}

	/**
	 * Translatable display name, keyed {@code modifier.randomloot.<tag>.name} with the
	 * raw English {@link #name()} as fallback. A trait from another namespace is keyed
	 * {@code modifier.<namespace>.<path>.name}, and one whose definition a datapack
	 * renamed shows the pack's text. Use this for anything player-facing.
	 */
	Component displayName();

	/** The trait's line in a gear tooltip: its display name in its colour. */
	default Component loreLine() {
		return makeComp(displayName()).withStyle(color());
	}

	/**
	 * Translatable description, keyed {@code modifier.randomloot.<tag>.description} with
	 * {@link #description()} as fallback. Leveling traits ship no lang entry on purpose:
	 * their descriptions bake in live power/duration values, so the dynamic English
	 * fallback is more accurate than a frozen translation.
	 */
	Component displayDescription();

	public ChatFormatting color();

	public CompoundTag toNBT();

	public Modifier fromNBT(CompoundTag tag);

	public boolean forTool(ToolType type);

	default Component writeDetailsToLore(Level level) {
		return null;
	}

	boolean compatible(Modifier mod);

	/**
	 * Returns the variant of this modifier for the given world, or {@code this} when the
	 * modifier has no world-dependent state. Used by traits with world-constant flavor
	 * (e.g. DirtPlace's "&lt;Forger&gt;'s Grace" name) so the same world always produces
	 * the same variant.
	 */
	default Modifier forWorld(long worldSeed) {
		return this;
	}

	/**
	 * This trait as a fresh grant puts it on gear: a new instance holding the same
	 * state, with anything the trait rolls per grant drawn from {@code random}. No two
	 * grants share an instance, so nothing one piece of gear does to its trait can
	 * reach another's.
	 */
	Modifier granted(RandomSource random);

	boolean canLevel();

	void levelUp();
}
