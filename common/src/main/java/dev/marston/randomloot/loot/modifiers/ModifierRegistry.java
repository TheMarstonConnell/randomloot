package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitDeclaration.Group;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Trait registry: the traits in play, by tag, and the one place a trait instance is made.
 *
 * <p>Traits are defined in {@code data/<namespace>/randomloot/trait/*.json}. The mod's own
 * definitions are read from its jar when this class loads, so there are traits before any
 * world is: the config declares its toggles from them. {@link TraitLoader} then replaces
 * the set with what the datapacks say, on every (re)load.
 *
 * <p>The registry keeps one instance of each trait for itself - what
 * {@link #getModifiers} holds - for anything that only asks about a trait: the gate, the
 * wiki, the case roll. Gear never carries that instance. {@link #loadModifier} builds a
 * new one for every trait read off gear, and a grant stores a new one too
 * ({@link Modifier#granted}).
 *
 * <p>A tag is what gear stores the trait under: the bare name for the mod's own
 * ({@code critical}), and the whole id for any other namespace ({@code mypack:frostbite}).
 */
public final class ModifierRegistry {

	/** One loaded set of traits. Swapped whole, so a reader never sees half of a reload. */
	private record Loaded(Map<String, Modifier> traits, List<String> heldSpeed) {
	}

	private static final Map<String, TraitDeclaration> BUILT_IN = TraitLoader.readBuiltIn();
	private static volatile Loaded loaded = load(BUILT_IN.values());

	private ModifierRegistry() {
	}

	/** Every trait in play, sorted by tag. */
	public static Map<String, Modifier> getModifiers() {
		return loaded.traits();
	}

	/** The registry's own instance of a trait, or null for a name nobody defined. Takes a tag or a full id. */
	@Nullable
	public static Modifier getModifier(String name) {
		return loaded.traits().get(tagOf(name));
	}

	/** The mod's own definitions by tag, whatever the datapacks did with them. */
	static Map<String, TraitDeclaration> builtIn() {
		return BUILT_IN;
	}

	/** What gear stores a trait under: {@code randomloot:critical} is {@code critical}. */
	public static String tagOf(String name) {
		String own = RandomLoot.MODID + ":";
		return name.startsWith(own) ? name.substring(own.length()) : name;
	}

	/** The traits a wiki section lists: the registry's own instances. */
	public static Set<Modifier> inGroup(Group group) {
		Set<Modifier> members = new HashSet<>();
		for (Modifier trait : getModifiers().values()) {
			if (trait.wikiGroups().contains(group)) {
				members.add(trait);
			}
		}
		return Collections.unmodifiableSet(members);
	}

	/** Whether the gear has a trait switched on whose mining speed depends on the holder. Reads no more than the gear's trait keys. */
	static boolean hasHeldSpeed(ItemStack gear) {
		for (String tag : loaded.heldSpeed()) {
			if (LootUtils.hasEnabledModifier(gear, tag)) {
				return true;
			}
		}
		return false;
	}

	/** Puts a new set of traits in play. */
	static void replace(Collection<TraitDeclaration> declarations) {
		for (TraitDeclaration declaration : declarations) {
			TraitDeclaration builtIn = BUILT_IN.get(declaration.tag);
			if (builtIn != null) {
				declaration.compareTo(builtIn);
			}
		}
		loaded = load(declarations);
	}

	private static Loaded load(Collection<TraitDeclaration> declarations) {
		Map<String, Modifier> traits = new TreeMap<>();
		List<String> heldSpeed = new ArrayList<>();
		for (TraitDeclaration declaration : declarations) {
			Modifier trait = declaration.create();
			traits.put(declaration.tag, trait);
			if (trait.effects().stream().anyMatch(effect -> effect.heldSpeed)) {
				heldSpeed.add(declaration.tag);
			}
		}
		return new Loaded(Collections.unmodifiableMap(traits), List.copyOf(heldSpeed));
	}

	/** A new instance of the named trait holding what {@code tag} stores, or null for a name nobody defined. */
	@Nullable
	public static Modifier loadModifier(String name, CompoundTag tag) {
		Modifier registered = getModifier(name);
		return registered == null ? null : registered.fromNBT(tag);
	}
}
