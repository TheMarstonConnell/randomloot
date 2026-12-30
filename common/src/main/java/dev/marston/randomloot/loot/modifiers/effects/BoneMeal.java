package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import java.util.ArrayList;
import java.util.List;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockState;

public class BoneMeal extends TraitAction {
    private final LevelValue seconds;
    private final LevelValue radius;
    private final BlockMatch blocks;

    public BoneMeal(Trigger trigger, LevelValue seconds, LevelValue radius, BlockMatch blocks) {
        super(trigger);
        this.seconds = seconds;
        this.radius = radius;
        this.blocks = blocks;
    }

    @Override
    protected boolean act(TraitEvent event, LivingEntity subject) {
        ServerLevel level = event.serverLevel();
        // Paced off the game clock rather than a timestamp stored on the item: writing
        // to the held stack every few seconds resets the block the holder is mining.
        if (event.on() == On.HOLD && level.getGameTime() % Math.max(1, Math.round(at(this.seconds) * 20)) != 0) {
            return false;
        }

        RandomSource random = level.getRandom();

        // Find all bonemealable blocks nearby
        BlockPos center = subject.blockPosition();
        List<BlockPos> bonemealableBlocks = new ArrayList<>();

        int radius = Math.min(whole(this.radius), BreakBlocks.MAX_AREA);
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    BlockPos checkPos = center.offset(x, y, z);
                    BlockState state = level.getBlockState(checkPos);

                    if (this.blocks.matches(state) && state.getBlock() instanceof BonemealableBlock bonemealable
                            && bonemealable.isValidBonemealTarget(level, checkPos, state, BonemealSource.INTERACTION)
                            && level.mayInteract(event.holder(), checkPos)) {
                        bonemealableBlocks.add(checkPos);
                    }
                }
            }
        }

        if (bonemealableBlocks.isEmpty()) {
            return false;
        }

        // Bone meal a random one; nothing has changed the world since the scan saw it.
        BlockPos targetPos = bonemealableBlocks.get(random.nextInt(bonemealableBlocks.size()));
        BlockState state = level.getBlockState(targetPos);
        BonemealableBlock bonemealable = (BonemealableBlock) state.getBlock();

        if (bonemealable.isBonemealSuccess(level, random, targetPos, state, BonemealSource.INTERACTION)) {
            bonemealable.performBonemeal(level, random, targetPos, state, BonemealSource.INTERACTION);

            // Spawn particles
            level.sendParticles(
                ParticleTypes.HAPPY_VILLAGER,
                targetPos.getX() + 0.5, targetPos.getY() + 0.5, targetPos.getZ() + 0.5,
                10, 0.5, 0.5, 0.5, 0.0
            );
        }
        return true;
    }
}
