package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import dev.marston.randomloot.Config;
import dev.marston.randomloot.RandomLoot;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.StrictJsonParser;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Trait loading: reads trait definitions out of the mod's jar, the datapacks, or what a
 * server sent, and puts them in play in {@link ModifierRegistry}.
 *
 * <p>A definition that cannot be read is logged with the field that is wrong and skipped,
 * and the rest load. When it replaced one of the mod's own, that one stays as it was.
 */
public final class TraitLoader extends SimplePreparableReloadListener<Map<String, TraitDeclaration>> {

	public static final Identifier ID = Identifier.fromNamespaceAndPath(RandomLoot.MODID, "traits");

	/** {@code data/<namespace>/randomloot/trait/<path>.json} */
	private static final FileToIdConverter FILES = FileToIdConverter.json(RandomLoot.MODID + "/trait");
	/** {@code data/randomloot/randomloot/trait_weights.json}: every pack's copy counts, the last word winning. */
	private static final Identifier WEIGHTS = Identifier.fromNamespaceAndPath(RandomLoot.MODID,
			RandomLoot.MODID + "/trait_weights.json");

	private final DynamicOps<JsonElement> ops;

	public TraitLoader(HolderLookup.Provider registries) {
		this.ops = RegistryOps.create(JsonOps.INSTANCE, registries);
	}

	/** The mod's own definition of a trait, straight from its jar, or null if it has none. */
	@Nullable
	static TraitDeclaration readOwn(String tag) {
		// A tag comes off gear, so it can be anything. This lets no folders through.
		if (!Identifier.isValidNamespace(tag)) {
			return null;
		}
		String file = "/data/randomloot/randomloot/trait/" + tag + ".json";
		try (InputStream in = TraitLoader.class.getResourceAsStream(file)) {
			if (in == null) {
				return null;
			}
			Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
			return TraitDeclaration.read(tag, StrictJsonParser.parse(reader), JsonOps.INSTANCE, false);
		} catch (IOException | JsonParseException e) {
			throw new IllegalStateException("the mod's own trait definition " + file + " cannot be read", e);
		}
	}

	@Override
	protected Map<String, TraitDeclaration> prepare(ResourceManager resources, ProfilerFiller profiler) {
		Map<String, Integer> weights = readWeights(resources);
		Map<String, TraitDeclaration> declarations = new TreeMap<>();
		Map<Identifier, Resource> files = FILES.listMatchingResources(resources);

		// A file for one of the mod's own traits holds room for the mod's version, which has
		// to stand in if the file is bad. The version that is used takes over that room.
		Map<String, Integer> reserved = new HashMap<>();
		int size = 0;
		for (Identifier file : files.keySet()) {
			String tag = tagOf(file);
			Modifier own = ModifierRegistry.own(tag);
			if (own != null) {
				int room = TraitSync.sizeOf(tag, weighted(own.declaration.source, weights.get(tag)), TraitSync.MAX_BYTES - size);
				reserved.put(tag, room);
				size += room;
			}
		}

		for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
			String tag = tagOf(file.getKey());
			TraitDeclaration declaration;
			try (Reader reader = file.getValue().openAsReader()) {
				declaration = read(tag, StrictJsonParser.parse(reader), weights.get(tag));
				int others = size - reserved.getOrDefault(tag, 0);
				size = others + TraitSync.sizeOf(tag, declaration.source, TraitSync.MAX_BYTES - others);
			} catch (IOException | RuntimeException e) {
				Modifier own = ModifierRegistry.own(tag);
				RandomLoot.LOGGER.error("Trait definition {} in pack {} was skipped{}: {}", file.getKey(),
						file.getValue().sourcePackId(), own == null ? "" : ", keeping the mod's own", e.getMessage());
				if (own == null) {
					continue;
				}
				declaration = read(tag, own.declaration.source, weights.get(tag));
			}
			declarations.put(tag, declaration);
		}

		for (String tag : weights.keySet()) {
			if (!declarations.containsKey(tag)) {
				RandomLoot.LOGGER.warn("{} sets a weight for {}, which is not a trait", WEIGHTS, tag);
			}
		}
		for (String tag : Config.disabledTraits()) {
			if (!declarations.containsKey(tag)) {
				RandomLoot.LOGGER.warn("{} in the config names {}, which is not a trait", Config.DISABLED_TRAITS.key(), tag);
			}
		}
		for (TraitDeclaration declaration : declarations.values()) {
			for (String tag : declaration.mentions) {
				if (!declarations.containsKey(tag)) {
					RandomLoot.LOGGER.warn("The trait {} asks about {}, which is not a trait", declaration.tag, tag);
				}
			}
		}
		return declarations;
	}

	private static String tagOf(Identifier file) {
		return ModifierRegistry.tagOf(FILES.fileToId(file).toString());
	}

	private TraitDeclaration read(String tag, JsonElement json, @Nullable Integer weight) {
		return TraitDeclaration.read(tag, weighted(json, weight), this.ops, false);
	}

	/** The definition with {@code weight}, if there is one, in place of its own: clients are sent the result. */
	private static JsonElement weighted(JsonElement json, @Nullable Integer weight) {
		if (weight == null || !json.isJsonObject()) {
			return json;
		}
		JsonElement copy = json.deepCopy();
		copy.getAsJsonObject().addProperty("weight", weight);
		return copy;
	}

	private static Map<String, Integer> readWeights(ResourceManager resources) {
		Map<String, Integer> weights = new HashMap<>();
		// Lowest pack first, so a later one overrules it trait by trait.
		for (Resource file : resources.getResourceStack(WEIGHTS)) {
			try (Reader reader = file.openAsReader()) {
				JsonElement json = StrictJsonParser.parse(reader);
				JsonFields fields = new JsonFields(json, JsonOps.INSTANCE, "", false);
				Map<String, Integer> read = new HashMap<>();
				for (String name : json.getAsJsonObject().keySet()) {
					read.put(ModifierRegistry.tagOf(name), fields.whole(name, 0, 0));
				}
				// Only once all of it has been read: a file with a mistake counts for nothing.
				weights.putAll(read);
			} catch (IOException | RuntimeException e) {
				RandomLoot.LOGGER.error("{} in pack {} was skipped: {}", WEIGHTS, file.sourcePackId(), e.getMessage());
			}
		}
		return weights;
	}

	@Override
	protected void apply(Map<String, TraitDeclaration> declarations, ResourceManager resources, ProfilerFiller profiler) {
		ModifierRegistry.replace(declarations.values());
		RandomLoot.LOGGER.info("Loaded {} traits", declarations.size());
	}

	/** Reads the traits out of {@code resources} and puts them in play, all at once. For tests; a server reloads. */
	public void load(ResourceManager resources) {
		apply(prepare(resources, InactiveProfiler.INSTANCE), resources, InactiveProfiler.INSTANCE);
	}

	/** The traits in play, for a client that has just joined or whose server reloaded. */
	public static TraitSync sync() {
		Map<String, String> definitions = new HashMap<>();
		for (Modifier trait : ModifierRegistry.getModifiers().values()) {
			definitions.put(trait.tagName(), trait.declaration.source.toString());
		}
		return new TraitSync(definitions);
	}

	/**
	 * Takes the last server's traits out of play on a client that joins another. That one may
	 * not send any, and its gear is then shown with the mod's own.
	 */
	public static void forgetServer() {
		ModifierRegistry.clear();
	}

	/**
	 * Puts a server's traits in play on a client, which needs them for tooltips, dig speed
	 * and to predict what a right-click places. Not to be called in the server's own
	 * process, where the full definitions are already in play.
	 */
	public static void receive(TraitSync sync, HolderLookup.Provider registries) {
		DynamicOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registries);
		Map<String, TraitDeclaration> declarations = new TreeMap<>();
		sync.definitions().forEach((tag, json) -> {
			try {
				declarations.put(tag, TraitDeclaration.read(tag, JsonParser.parseString(json), ops, true));
			} catch (RuntimeException e) {
				RandomLoot.LOGGER.error("The server's trait {} could not be read: {}", tag, e.getMessage());
			}
		});
		ModifierRegistry.replace(declarations.values());
	}
}
