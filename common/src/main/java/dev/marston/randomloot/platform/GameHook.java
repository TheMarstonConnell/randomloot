package dev.marston.randomloot.platform;

/**
 * Every game event the mod needs a loader to deliver into common. The names only: what a
 * loader shim has to hand over for a hook - stage, side and scope - is the javadoc of the
 * {@link GameHooks} method that records it, which is also the one method the shim calls.
 * A constant's usages lead to that method.
 *
 * <p>Adding a hook: add the constant here, its method to {@link GameHooks}, a call from
 * each loader shim, and a step in the {@code loader_hooks_all_bound} gametest that makes
 * the game do the thing. That gametest fails for a hook either loader never delivers.
 */
public enum GameHook {
	KILL,
	DAMAGE_PRE,
	DAMAGE_POST,
	ARMOR_HURT,
	BLOCK_DROPS,
	ENTITY_DROPS,
	BREAK_SPEED,
	AFTER_USE_ITEM,
	JUMP,
	EAT,
	SHIELD_BLOCK,
	CRITICAL_HIT,
	DEATH,
	ITEM_BREAK,
	PICKUP,
	PICKUP_EXPERIENCE,
	FISH,
	BREED,
	TRADE,
	SERVER_TICK,
	SERVER_STOPPING,
	COMMANDS,
	TRAIT_RELOAD,
	TRAIT_SYNC,
	TRAITS_RECEIVED,
	CONFIG,
	CREATIVE_TAB,
	ANVIL_COMBINE,
	ENCHANT_GATE,
	LOOT_INJECTION,
	SMITHING_TAKE,
	PLAYER_JOIN,
	SERVER_TOGGLES,
	CLIENT_CONNECTION
}
