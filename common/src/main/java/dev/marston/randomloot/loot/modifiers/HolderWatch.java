package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.LootGearItem;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Notices what a player does that the game has no event for, by comparing them with a tick
 * ago: starting and ending a sneak, landing, and taking gear in hand or putting it on.
 */
public final class HolderWatch {

	private record Seen(WeakReference<ServerPlayer> player, boolean crouching, boolean onGround, double fallen, List<ItemStack> gear) {
	}

	/** Server thread only. Somebody who joins or respawns is a new player, and starts with nothing to compare. */
	private static final Map<UUID, Seen> SEEN = new HashMap<>();

	private HolderWatch() {
	}

	/** The server is shutting down. */
	public static void onServerStopping() {
		SEEN.clear();
	}

	/** Called once a server tick, to forget players who left. */
	public static void forgetGone() {
		SEEN.values().removeIf(seen -> {
			ServerPlayer player = seen.player().get();
			return player == null || player.isRemoved();
		});
	}

	/** Called once a server tick for every player. */
	public static void tick(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator()) {
			SEEN.remove(player.getUUID());
			return;
		}

		boolean onGround = player.onGround();
		List<ItemStack> gear = LootGearItem.inUse(player);
		Seen last = SEEN.get(player.getUUID());
		if (last != null && !last.player().refersTo(player)) {
			last = null;
		}
		// The game resets the distance as the player lands, so the last one in the air counts.
		double fallen = onGround ? 0 : Math.max(player.fallDistance, last == null || last.onGround() ? 0 : last.fallen());
		SEEN.put(player.getUUID(), new Seen(new WeakReference<>(player), player.isCrouching(), onGround, fallen, gear));
		if (last == null) {
			return;
		}

		for (ItemStack stack : gear) {
			// The stack in a slot stays the same object while it is used, damaged and written to.
			if (!containsSame(last.gear(), stack)) {
				TraitDispatch.holderEvent(stack, TraitEvent.holder(On.EQUIP, stack, player, null, 0));
			}
		}
		if (player.isCrouching() != last.crouching()) {
			TraitDispatch.holderEvent(player, last.crouching() ? On.UNSNEAK : On.SNEAK, null, 0);
		}
		if (onGround && !last.onGround()) {
			TraitDispatch.holderEvent(player, On.LAND, null, (float) last.fallen());
		}
	}

	private static boolean containsSame(List<ItemStack> gear, ItemStack stack) {
		return gear.stream().anyMatch(old -> old == stack);
	}
}
