package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.Repo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Loads traits the way a server does. A unit test runs without a world, so until this is
 * called no traits are in play and only a lookup by name finds one.
 */
public final class OwnTraits {

	static final RegistryAccess REGISTRIES = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

	private OwnTraits() {
	}

	/** Puts the mod's own traits in play, with those of the packs on top, the last one highest. */
	public static void load(Path... packs) {
		List<PackResources> stack = Stream.concat(Stream.of(Repo.file("common/src/main/resources")), Stream.of(packs))
				.map(OwnTraits::pack).toList();
		try (MultiPackResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, stack)) {
			new TraitLoader(REGISTRIES).load(resources);
		}
	}

	private static PackResources pack(Path root) {
		String name = root.getFileName().toString();
		return new PathPackResources(
				new PackLocationInfo(name, Component.literal(name), PackSource.WORLD, Optional.empty()), root);
	}
}
