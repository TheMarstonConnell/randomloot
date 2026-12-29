package dev.marston.randomloot.loot.modifiers.effects;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** The blocks an effect works on: any of a list of block ids and {@code #tags}. */
public final class BlockMatch extends RegistryMatch<Block> {
	public BlockMatch(List<TagOrElementLocation> entries) {
		super(BuiltInRegistries.BLOCK, "block", entries);
	}

	public boolean matches(BlockState state) {
		return matches(state.typeHolder());
	}
}
