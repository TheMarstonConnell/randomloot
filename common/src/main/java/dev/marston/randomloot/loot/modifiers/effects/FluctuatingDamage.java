package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import java.util.Random;

import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.loot.modifiers.Stored;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public class FluctuatingDamage extends TraitAction {
    private final LevelValue max;
    /** Seconds between swings of the bonus. */
    private final LevelValue seconds;

    public FluctuatingDamage(Trigger trigger, LevelValue max, LevelValue seconds) {
        super(trigger);
        this.max = max;
        this.seconds = seconds;
    }

    /** Ticks between swings. */
    private long interval() {
        return Math.max(1, Math.round(at(this.seconds) * 20));
    }

    private static final String SEED = "chaoticSeed";

    /**
     * What this tool's swings are drawn from. Every grant gets its own ({@link #granted});
     * one seed shared by every Chaotic tool made them all swing in step.
     */
    private final Stored<Long> seed = stored(SEED, 12345L);

    /** A fresh grant gets a seed of its own, drawn from the grant's random source. */
    @Override
    protected void granted(RandomSource random) {
        this.seed.set(random.nextLong());
    }

    /**
     * Calculate current state based on game time and seed.
     * This works on both client and server since it's deterministic.
     */
    private float getCurrentState(Level level) {
        // Get which "period" we're in (changes every interval)
        long period = level.getGameTime() / interval();
        // Use seed XOR'd with period * large prime for better distribution
        Random rand = new Random(seed.get() ^ (period * 6364136223846793005L));
        float max = at(this.max);
        return (rand.nextFloat() * 2 * max) - max;
    }

    @Override
    public Component writeDetailsToLore(Level level) {
        if (unknown(this.max) || unknown(this.seconds)) {
            return null;
        }
        if (level == null) {
            return Modifier.makeComp("Unknown", ChatFormatting.GRAY);
        }
        
        float currentState = getCurrentState(level);
        int percentage = Math.round(currentState * 100);
        
        // Calculate time until next update
        long gameTime = level.getGameTime();
        long ticksUntilUpdate = interval() - (gameTime % interval());
        int secondsUntilUpdate = (int) Math.ceil(ticksUntilUpdate / 20.0);
        
        String stateText;
        ChatFormatting stateColor;
        // A low roll adds no bonus (it cannot be applied as a penalty after the hit has
        // landed), so show what the player actually gets rather than a negative number.
        if (percentage > 0) {
            stateText = "+" + percentage + "%";
            stateColor = ChatFormatting.GREEN;
        } else {
            stateText = "+0%";
            stateColor = ChatFormatting.GRAY;
        }
        
        return Modifier.makeComp(stateText + " (" + secondsUntilUpdate + "s)", stateColor);
    }

    @Override
    protected boolean act(TraitEvent event, LivingEntity hurtee) {
        float currentState = getCurrentState(hurtee.level());

        // Apply damage modifier based on current state. dealBonusDamage ignores
        // non-positive amounts, so negative fluctuations simply add no bonus
        // (a negative hurt() would heal the target).
        return currentState > 0 && dealBonusDamage(hurtee, event.holder(), weaponDamage(event) * currentState);
    }
}
