package dev.marston.randomloot.loot.modifiers.effects;

import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** The blocks an effect works on: any of a list of block ids and {@code #tags}. */
public final class BlockMatch {
	private final List<TagKey<Block>> tags = new ArrayList<>();
	private final List<Identifier> ids = new ArrayList<>();

	public BlockMatch(List<TagOrElementLocation> entries) {
		for (TagOrElementLocation entry : entries) {
			if (entry.tag()) {
				this.tags.add(TagKey.create(Registries.BLOCK, entry.id()));
			} else if (BuiltInRegistries.BLOCK.containsKey(entry.id())) {
				this.ids.add(entry.id());
			} else {
				throw new JsonParseException("there is no block " + entry.id());
			}
		}
	}

	public boolean matches(BlockState state) {
		for (TagKey<Block> tag : this.tags) {
			if (state.is(tag)) {
				return true;
			}
		}
		for (Identifier id : this.ids) {
			if (state.typeHolder().is(id)) {
				return true;
			}
		}
		return false;
	}
}
