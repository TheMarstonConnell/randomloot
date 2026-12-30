package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Map;

/**
 * Highlights blocks near the holder by spawning short-lived invisible glowing shulkers
 * inside them. The marker lifecycle hooks ({@link #onServerStopping()},
 * {@link #onServerTick()}) are called from each loader's event shim. Blocks are matched
 * by id or tag, not by display name: the name is translated with the integrated server's
 * language, so "contains ore" found nothing outside English and lit up Spore Blossoms in it.
 */
public class HighlightBlocks extends TraitAction {
	private final BlockMatch blocks;
	private final BlockMatch except;
	private final LevelValue radius;
	private final LevelValue seconds;

	/**
	 * @param radius  half the size of the cube around the subject that is searched
	 * @param seconds how long a block glows after it was last seen
	 */
	public HighlightBlocks(Trigger trigger, BlockMatch blocks, BlockMatch except, LevelValue radius, LevelValue seconds) {
		super(trigger);
		this.blocks = blocks;
		this.except = except;
		this.radius = radius;
		this.seconds = seconds;
	}

	/** Ticks between scans; the block sweep is too expensive to run every tick. */
	private static final int SCAN_INTERVAL = 20;
	/** Ticks between marker lifecycle sweeps. */
	private static final int CLEANUP_INTERVAL = 10;

	private static int time = 0;

	/**
	 * Live markers and the lifecycle sweeps each has left. Only touched on
	 * the server thread. An expired marker is discarded outright, with no death animation
	 * or drops. This used to teleport it to (0, -256, 0) with zero health and wait for it
	 * to die, but an entity moved into an unloaded chunk stops ticking and is saved there
	 * instead - so every expired marker piled up in chunk (0, 0)'s entity storage.
	 */
	private static final Map<Shulker, Integer> markers = new HashMap<>();

	private boolean isTarget(BlockState state) {
		return this.blocks.matches(state) && !this.except.matches(state);
	}

	public static void onServerStopping() {
		markers.keySet().forEach(Shulker::discard);
		markers.clear();
	}

	/** Post-server-tick marker lifecycle sweep. */
	public static void onServerTick() {
		time = (time + 1) % CLEANUP_INTERVAL;
		if (time != 0) {
			return;
		}

		markers.replaceAll((sh, n) -> n - 1);
		markers.entrySet().removeIf(e -> {
			Shulker sh = e.getKey();
			// Check loaded-ness first: getBlockState on an unloaded position would
			// force the chunk back in just to ask about a marker nobody can see.
			boolean gone = e.getValue() <= 0
					|| sh.isRemoved()
					|| !sh.level().isLoaded(sh.blockPosition())
					|| sh.level().getBlockState(sh.blockPosition()).isAir();
			if (gone) {
				sh.discard();
			}
			return gone;
		});
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		ServerLevel level = event.serverLevel();
		if (event.on() == On.HOLD && level.getGameTime() % SCAN_INTERVAL != 0) {
			return false;
		}

		int radius = Math.min(whole(this.radius), BreakBlocks.MAX_AREA);
		// A sweep to get going, and one for a marker made right before it.
		int life = Math.round(at(this.seconds) * 20 / CLEANUP_INTERVAL) + 2;
		boolean found = false;
		for (int i = -radius; i < radius; i++) {
			for (int j = -radius; j < radius; j++) {
				for (int k = -radius; k < radius; k++) {
					BlockPos p = new BlockPos((int) (subject.getX() + i), (int) (subject.getY() + j),
							(int) (subject.getZ() + k));
					if (isTarget(level.getBlockState(p))
							&& level.getEntities(EntityTypes.SHULKER, new AABB(p), e -> true).isEmpty()) {
						spawnMarker(level, p, life);
						found = true;
					}
				}
			}
		}
		return found;
	}

	private static void spawnMarker(Level level, BlockPos p, int life) {
		// Never written to disk: a marker only means something while this class is
		// tracking it, and a saved copy would come back as an untracked, invulnerable,
		// AI-less shulker stuck inside the block forever. Unsaved entities are also left
		// in memory when their chunk unloads, so the lifecycle sweep can still discard them.
		Shulker se = new Shulker(EntityTypes.SHULKER, level) {
			@Override
			public boolean shouldBeSaved() {
				return false;
			}
		};
		se.setGlowingTag(true);
		se.setPermanentlyInvulnerable(true);
		se.setInvisible(true);
		se.setPos(p.getX(), p.getY(), p.getZ());
		se.setNoAi(true);

		level.addFreshEntity(se);
		se.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 1200, 0, false, false));

		markers.put(se, life);
	}
}
