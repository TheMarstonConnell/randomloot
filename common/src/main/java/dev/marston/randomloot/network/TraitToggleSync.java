package dev.marston.randomloot.network;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.platform.Services;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Toggle sync: clients connected to a server go by that server's trait toggles. The config
 * is a local file on each side, so without this a client's tooltips and predictions follow
 * its own file.
 *
 * <p>The server sends its toggles to a player who joins, and to everyone after its config
 * changed. The client keeps them in memory beside its own ({@link Config#useServerToggles})
 * and drops them when the connection ends; its file is never written.
 *
 * <p>The player hosting an integrated server is sent nothing. Host and server share one
 * JVM, and so one {@link Config}: there the client's toggles are the server's already, and
 * a received copy would override what the server itself reads.
 */
public final class TraitToggleSync {

	/**
	 * Set on whichever thread loaded the config (a reload comes from the file watcher's) and
	 * taken on the server's, which is the one that may walk the player list.
	 */
	private static volatile boolean changed;

	private TraitToggleSync() {
	}

	/** The config's values changed. Any thread. */
	public static void onConfigLoad() {
		changed = true;
	}

	public static void onServerTick(MinecraftServer server) {
		if (takeChange()) {
			server.getPlayerList().getPlayers().forEach(TraitToggleSync::onPlayerJoin);
		}
	}

	/** Whether the config changed since the last call. Cleared before the values are read, so a change during the send is sent next tick. */
	static boolean takeChange() {
		if (!changed) {
			return false;
		}
		changed = false;
		return true;
	}

	/** Sends a player this server's toggles. */
	public static void onPlayerJoin(ServerPlayer player) {
		if (!player.level().getServer().isSingleplayerOwner(player.nameAndId())) {
			Services.PLATFORM.sendToClient(player, serverToggles());
		}
	}

	/** This side's own toggles, as a server sends them. */
	public static ServerTraitToggles serverToggles() {
		return new ServerTraitToggles(Config.disabledTraits());
	}

	/** Client: the server's toggles arrived. */
	public static void onReceived(ServerTraitToggles toggles) {
		RandomLoot.LOGGER.debug("Using the server's trait toggles, switched off: {}", toggles.disabled());
		Config.useServerToggles(toggles.disabled());
	}

	/** Client: a connection to a server began or ended. */
	public static void onClientConnectionChange() {
		RandomLoot.LOGGER.debug("Using this client's own trait toggles");
		Config.dropServerToggles();
	}
}
