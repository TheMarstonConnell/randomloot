package dev.marston.randomloot.loot.modifiers.effects;

import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The items an effect works on: any of a list of item ids and {@code #tags}. */
public final class ItemMatch {
	private final List<TagKey<Item>> tags = new ArrayList<>();
	private final List<Identifier> ids = new ArrayList<>();

	public ItemMatch(List<TagOrElementLocation> entries) {
		for (TagOrElementLocation entry : entries) {
			if (entry.tag()) {
				this.tags.add(TagKey.create(Registries.ITEM, entry.id()));
			} else if (BuiltInRegistries.ITEM.containsKey(entry.id())) {
				this.ids.add(entry.id());
			} else {
				throw new JsonParseException("there is no item " + entry.id());
			}
		}
	}

	public boolean matches(ItemStack stack) {
		for (TagKey<Item> tag : this.tags) {
			if (stack.is(tag)) {
				return true;
			}
		}
		return this.ids.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}
}
