package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitDeclaration.Group;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Trait registry: the traits in play, by tag, and the one place a trait instance is made.
 *
 * <p>Traits are defined in {@code data/<namespace>/randomloot/trait/*.json}, and
 * {@link TraitLoader} puts what the datapacks say in play on every (re)load. Until then,
 * and on a client whose server has sent no traits, none are in play: {@link #getModifiers}
 * is empty, and a trait asked for by name is the mod's own, read from its jar.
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

	/** The mod's own traits, whatever the datapacks did with them, as far as anyone has asked for them. */
	private static final Map<String, Modifier> OWN = new ConcurrentHashMap<>();
	/** The traits in play, or null when there are none yet. Swapped whole, so a reader never sees half of a reload. */
	@Nullable
	private static volatile Map<String, Modifier> loaded;

	private ModifierRegistry() {
	}

	/** Every trait in play, sorted by tag. */
	public static Map<String, Modifier> getModifiers() {
		Map<String, Modifier> traits = loaded;
		return traits == null ? Map.of() : traits;
	}

	/** The registry's own instance of a trait, or null for a name nobody defined. Takes a tag or a full id. */
	@Nullable
	public static Modifier getModifier(String name) {
		Map<String, Modifier> traits = loaded;
		String tag = tagOf(name);
		return traits == null ? own(tag) : traits.get(tag);
	}

	/** The mod's own trait of this tag, whatever the datapacks did with it, or null if it has none. */
	@Nullable
	static Modifier own(String tag) {
		return OWN.computeIfAbsent(tag, name -> {
			TraitDeclaration declaration = TraitLoader.readOwn(name);
			return declaration == null ? null : declaration.create();
		});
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
		for (String tag : LootUtils.rawTraitNames(gear)) {
			Modifier trait = getModifier(tag);
			if (trait != null && trait.declaration.heldSpeed && Config.traitEnabled(tag)) {
				return true;
			}
		}
		return false;
	}

	/** Puts a new set of traits in play. */
	static void replace(Collection<TraitDeclaration> declarations) {
		Map<String, Modifier> traits = new TreeMap<>();
		for (TraitDeclaration declaration : declarations) {
			Modifier own = own(declaration.tag);
			if (own != null) {
				declaration.compareTo(own.declaration);
			}
			traits.put(declaration.tag, declaration.create());
		}
		loaded = Collections.unmodifiableMap(traits);
	}

	/** Takes every trait out of play. */
	static void clear() {
		loaded = null;
	}

	/** A new instance of the named trait holding what {@code tag} stores, or null for a name nobody defined. */
	@Nullable
	public static Modifier loadModifier(String name, CompoundTag tag) {
		Modifier registered = getModifier(name);
		return registered == null ? null : registered.fromNBT(tag);
	}
}
