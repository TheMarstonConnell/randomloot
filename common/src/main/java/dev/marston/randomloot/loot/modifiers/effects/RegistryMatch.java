package dev.marston.randomloot.loot.modifiers.effects;

import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;

/** Any of a list of ids and {@code #tags} of one registry. */
abstract class RegistryMatch<T> {
	private final List<TagKey<T>> tags = new ArrayList<>();
	private final List<Identifier> ids = new ArrayList<>();

	/** @param kind what an entry is called when it does not exist */
	RegistryMatch(Registry<T> registry, String kind, List<TagOrElementLocation> entries) {
		for (TagOrElementLocation entry : entries) {
			if (entry.tag()) {
				this.tags.add(TagKey.create(registry.key(), entry.id()));
			} else if (registry.containsKey(entry.id())) {
				this.ids.add(entry.id());
			} else {
				throw new JsonParseException("there is no " + kind + " " + entry.id());
			}
		}
	}

	final boolean matches(Holder<T> holder) {
		for (TagKey<T> tag : this.tags) {
			if (holder.is(tag)) {
				return true;
			}
		}
		for (Identifier id : this.ids) {
			if (holder.is(id)) {
				return true;
			}
		}
		return false;
	}
}
