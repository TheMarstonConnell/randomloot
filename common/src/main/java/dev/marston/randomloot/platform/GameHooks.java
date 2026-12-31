package dev.marston.randomloot.platform;

import java.util.Collection;
import dev.marston.randomloot.loot.modifiers.Later;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.component.DataComponents;
import dev.marston.randomloot.loot.modifiers.HolderWatch;
import dev.marston.randomloot.loot.modifiers.TraitEvent.On;
import dev.marston.randomloot.loot.modifiers.effects.AttributeBoost;
import java.util.List;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.mojang.brigadier.CommandDispatcher;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.commands.ModCommands;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.LootInjection;
import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.ArmorDispatcher;
import dev.marston.randomloot.loot.modifiers.TraitDispatch;
import dev.marston.randomloot.loot.modifiers.TraitLoader;
import dev.marston.randomloot.loot.modifiers.TraitSync;
import dev.marston.randomloot.loot.modifiers.effects.HighlightBlocks;
import dev.marston.randomloot.network.ServerTraitToggles;
import dev.marston.randomloot.network.TraitToggleSync;
import dev.marston.randomloot.recipes.TraitAdditionRecipe;
import dev.marston.randomloot.stats.ModStat;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.LootContext;

/**
 * The loader hook contract: one method per {@link GameHook}, and the only thing in common
 * a loader shim calls when the game does something.
 *
 * <p>Every method takes vanilla types, so a shim method is an unpacking of its loader's
 * event and one call here. What the event means for gear is decided behind this class,
 * once, for both loaders. Each method's javadoc is the contract for its hook: the
 * <b>stage</b> of the game event the shim must call at, the <b>side</b>, and the
 * <b>scope</b> (which entities, stacks or tables it must be called for). Where the two
 * loaders cannot deliver the same thing, the difference is written down at the method,
 * with the gametest that pins what they do share.
 *
 * <p>Calling a method records its hook as delivered. Nothing is declared by hand: the
 * {@code loader_hooks_all_bound} gametest makes the game do the thing behind each hook
 * and fails on any that never arrived, so a hook passes only when the loader's own wiring
 * (an event listener, a mixin, an item override or a data file) really reached common.
 */
public final class GameHooks {

	/**
	 * One flag per hook, not an EnumSet: hooks arrive on more than one thread (the server's,
	 * the client's, the config file watcher's). Setting an array element touches that
	 * hook's flag alone; an EnumSet add rewrites the one word every hook shares and can
	 * undo another thread's.
	 */
	private static final boolean[] DELIVERED = new boolean[GameHook.values().length];

	private GameHooks() {
	}

	private static void delivered(GameHook hook) {
		DELIVERED[hook.ordinal()] = true;
	}

	/** Hooks the running loader has not delivered since the game started. */
	public static Set<GameHook> undelivered() {
		Set<GameHook> undelivered = EnumSet.noneOf(GameHook.class);
		for (GameHook hook : GameHook.values()) {
			if (!DELIVERED[hook.ordinal()]) {
				undelivered.add(hook);
			}
		}
		return undelivered;
	}

	/**
	 * {@link GameHook#KILL}: a living entity died.
	 *
	 * <p><b>Stage</b>: inside the entity's {@code die}, once per death, with the damage
	 * source that killed it. Whether the victim's drops have spawned yet is not promised:
	 * NeoForge's {@code LivingDeathEvent} comes before them, Fabric's {@code AFTER_DEATH}
	 * after. <b>Side</b>: server. NeoForge also fires its event on the client, with a
	 * generic source, when the death animation replays; common ignores that.
	 * <b>Scope</b>: every living entity, players included.
	 *
	 * <p>Pinned by {@code kill_trait_hooks}.
	 */
	public static void kill(LivingEntity victim, DamageSource source) {
		delivered(GameHook.KILL);
		// Whatever is in the main hand gets the credit, however it finished the job.
		if (source.getEntity() instanceof LivingEntity killer && killer.getMainHandItem().getItem() instanceof LootItem) {
			TraitDispatch.kill(killer.getMainHandItem(), victim, killer);
		}
	}

	/**
	 * {@link GameHook#DAMAGE_PRE}: a living entity is about to lose health. Returns the
	 * damage to apply instead.
	 *
	 * <p><b>Stage</b>: inside {@code actuallyHurt}, after armor, protection enchantments,
	 * Resistance and any reduction of the entity's own (a Witch's against magic); before
	 * absorption hearts soak any of it and before health changes. So {@code damage} is
	 * what is about to be taken, not the hit that was dealt, and it is 0 for a hit a
	 * shield blocked whole. <b>Side</b>: server. <b>Scope</b>: every living entity,
	 * players included, for every hit that gets as far as {@code actuallyHurt}.
	 *
	 * <p>Pinned by {@code thorny_reflects_for_player}: a player, a zombie and a witch
	 * wearer each reflect 75% of the damage they took.
	 */
	public static float damagePre(LivingEntity wearer, DamageSource source, float damage) {
		delivered(GameHook.DAMAGE_PRE);
		return ArmorDispatcher.onLivingDamagePre(wearer, source, damage);
	}

	/**
	 * {@link GameHook#DAMAGE_POST}: a hit on a living entity has been resolved.
	 *
	 * <p><b>Stage</b>: the end of {@code hurtServer}, after health changed and, for a
	 * killing hit, after the entity died and dropped its loot. {@code damage} is the
	 * amount {@link #damagePre} answered for this hit: what was taken, after a shield,
	 * armor, protection enchantments, Resistance and the wearer-hurt traits, and before
	 * absorption. It is 0 when a shield or a trait took the whole hit. <b>Side</b>:
	 * server. <b>Scope</b>: every living entity, players included, for every hit that
	 * reaches the end of {@code hurtServer}, a killing one too.
	 *
	 * <p>NeoForge's {@code LivingDamageEvent.Post} is this already. Fabric API's
	 * {@code AFTER_DAMAGE} is not - it reports the hit before armor and skips killing
	 * hits - so the Fabric shim carries {@link #damagePre}'s answer to the tail of
	 * {@code hurtServer} itself.
	 *
	 * <p>Pinned by {@code armor_xp_per_hit}, as the armor XP one hit earns:
	 * <pre>
	 * hit for 10 that nothing mitigates, 10 taken              10
	 * hit for 10 against 20 armor, 4 taken                      4
	 * the same hit with a shield blocking half, 1.5 taken       2
	 * the same hit with a shield blocking all of it             0
	 * fall for 6, maxed Featherweight cancels it                0
	 * hit for 4, then 10 inside its invulnerability         4 + 6
	 * killing hit on a wearer with 20 max health               20
	 * </pre>
	 */
	public static void damagePost(LivingEntity wearer, float damage) {
		delivered(GameHook.DAMAGE_POST);
		ArmorDispatcher.onLivingDamagePost(wearer, damage);
	}

	/**
	 * {@link GameHook#ARMOR_HURT}: an equipped stack is about to lose durability. Returns
	 * the durability to take instead; 0 skips the loss.
	 *
	 * <p><b>Stage</b>: before the loss is applied. <b>Side</b>: server. <b>Scope</b>:
	 * at least every piece in an armor slot that is about to be damaged by a hit its
	 * wearer took. A shim may deliver more: Fabric's stand-in sees every
	 * {@code ItemStack.hurtAndBreak} that has an owner and a slot, a tool in the hand
	 * included. Common keeps the armor slots, which is what NeoForge's
	 * {@code ArmorHurtEvent} covers.
	 *
	 * <p>Pinned by {@code unbreaking_skips_armor_durability}: none lost with the trait
	 * maxed, some lost without it.
	 */
	public static float armorHurt(LivingEntity wearer, ItemStack stack, EquipmentSlot slot, float durabilityDamage) {
		delivered(GameHook.ARMOR_HURT);
		return ArmorDispatcher.onArmorHurt(wearer, stack, slot, durabilityDamage);
	}

	/**
	 * {@link GameHook#BLOCK_DROPS}: a block that was broken is about to drop its loot.
	 * Returns the items to drop instead.
	 *
	 * <p><b>Stage</b>: once the block's loot table has been rolled, before any of it is in
	 * the world. <b>Side</b>: server. <b>Scope</b>: every block that somebody broke through
	 * {@code Block.dropResources}, the extra ones of an area trait included. No loader has
	 * an event at this stage for both kinds of drops, so a mixin in common delivers it.
	 *
	 * <p>Pinned by {@code drops_change}.
	 */
	public static List<ItemStack> blockDrops(BlockState broken, BlockPos pos, @Nullable Entity breaker, ItemInstance tool,
			List<ItemStack> drops) {
		delivered(GameHook.BLOCK_DROPS);
		return breaker instanceof LivingEntity living ? TraitDispatch.blockDrops(broken, pos, living, tool, drops) : drops;
	}

	/**
	 * {@link GameHook#ENTITY_DROPS}: an entity that died is about to drop its loot. Returns
	 * the items to drop instead.
	 *
	 * <p><b>Stage</b>: once its loot table has been rolled, before any of it is in the
	 * world. <b>Side</b>: server. <b>Scope</b>: the loot table alone. What the entity wore
	 * or carried, a player's inventory above all, must not be handed over: a trait that
	 * multiplies drops would copy it.
	 *
	 * <p>Pinned by {@code drops_change}.
	 */
	public static List<ItemStack> entityDrops(LivingEntity victim, DamageSource source, List<ItemStack> drops) {
		delivered(GameHook.ENTITY_DROPS);
		return TraitDispatch.killDrops(victim, source, drops);
	}

	/**
	 * {@link GameHook#BREAK_SPEED}: a player's block-breaking speed is being worked out.
	 * Returns the speed to use instead.
	 *
	 * <p><b>Stage</b>: the end of {@code Player.getDestroySpeed}, so {@code speed}
	 * already has the tool, Efficiency, Haste, Mining Fatigue and the in-water and
	 * in-air penalties in it. <b>Side</b>: both. <b>Scope</b>: every query, for any
	 * player and any block.
	 *
	 * <p>Pinned by {@code soulbound_owner_mines_faster}: 1.15 times the speed.
	 */
	public static float breakSpeed(Player player, float speed) {
		delivered(GameHook.BREAK_SPEED);
		ItemStack tool = player.getMainHandItem();
		return tool.is(ModItems.TOOL.get()) ? speed * TraitDispatch.heldSpeedMultiplier(tool, player) : speed;
	}

	/**
	 * {@link GameHook#AFTER_USE_ITEM}: the server finished an item use.
	 *
	 * <p><b>Stage</b>: on return from {@code ServerPlayerGameMode.useItem}, with its
	 * result, on every return path. <b>Side</b>: server. <b>Scope</b>: every use, either
	 * hand. No loader has an event for the result, so a mixin in common delivers it.
	 *
	 * <p>Pinned by {@code right_click_traits_yield_to_usable_offhand}.
	 */
	public static void afterUseItem(ServerPlayer player, InteractionHand hand, InteractionResult result) {
		delivered(GameHook.AFTER_USE_ITEM);
		LootItem.afterUseItem(player, hand, result);
	}

	/**
	 * {@link GameHook#AFTER_USE_ITEM}, for a use on a block: the same contract as
	 * {@link #afterUseItem}, on return from {@code ServerPlayerGameMode.useItemOn}.
	 */
	public static void afterUseItemOn(ServerPlayer player, InteractionHand hand, InteractionResult result) {
		delivered(GameHook.AFTER_USE_ITEM);
		LootItem.afterUseItemOn(player, hand, result);
	}

	/**
	 * {@link GameHook#JUMP}: a living entity jumped off the ground.
	 *
	 * <p><b>Stage</b>: the end of {@code jumpFromGround}. <b>Side</b>: at least the server;
	 * common ignores the client's. <b>Scope</b>: every living entity.
	 *
	 * <p>Pinned by {@code holder_events_reach_gear}.
	 */
	public static void jump(LivingEntity entity) {
		delivered(GameHook.JUMP);
		TraitDispatch.holderEvent(entity, On.JUMP, null, 0);
	}

	/**
	 * {@link GameHook#EAT}: a living entity finished using an item.
	 *
	 * <p><b>Stage</b>: after the item's own effects, in {@code completeUsingItem}.
	 * <b>Side</b>: at least the server. <b>Scope</b>: every item that is used up to its end;
	 * common keeps the ones that are eaten or drunk.
	 *
	 * <p>Pinned by {@code holder_events_reach_gear}.
	 *
	 * @param used the item as it was before the use, which may have shrunk it to nothing
	 */
	public static void finishedUsing(LivingEntity entity, ItemStack used) {
		delivered(GameHook.EAT);
		if (used.has(DataComponents.CONSUMABLE)) {
			TraitDispatch.deed(entity, On.EAT, null, used, 0);
		}
	}

	/**
	 * {@link GameHook#SHIELD_BLOCK}: a shield is stopping some or all of a hit.
	 *
	 * <p><b>Stage</b>: inside {@code hurtServer}, once the blocked amount is known and before
	 * the rest of the hit lands. <b>Side</b>: server. <b>Scope</b>: every living entity, for
	 * every hit of which more than 0 is blocked.
	 *
	 * <p>Pinned by {@code holder_events_reach_gear}.
	 */
	public static void shieldBlock(LivingEntity blocker, DamageSource source, float blocked) {
		delivered(GameHook.SHIELD_BLOCK);
		TraitDispatch.holderEvent(blocker, On.SHIELD_BLOCK, source, blocked);
	}

	/**
	 * {@link GameHook#CRITICAL_HIT}: a player's melee hit was a critical one.
	 *
	 * <p><b>Stage</b>: in {@code ServerPlayer.crit}, after the damage and before the weapon's
	 * {@code hurtEnemy}. <b>Side</b>: server. <b>Scope</b>: every player, with any weapon.
	 *
	 * <p>Pinned by {@code deeds_reach_gear}.
	 */
	public static void criticalHit(ServerPlayer player, Entity target) {
		delivered(GameHook.CRITICAL_HIT);
		if (target instanceof LivingEntity living) {
			TraitDispatch.criticalHit(player, living);
		}
	}

	/**
	 * {@link GameHook#DEATH}: a living entity has no health left. Returns whether it lives on.
	 *
	 * <p><b>Stage</b>: the end of {@code checkTotemDeathProtection}, with its result, so a totem
	 * goes first. <b>Side</b>: server. <b>Scope</b>: every living entity.
	 *
	 * <p>Pinned by {@code traits_cheat_death}.
	 */
	public static boolean death(LivingEntity entity, DamageSource source, boolean saved) {
		delivered(GameHook.DEATH);
		return saved || !entity.level().isClientSide() && TraitDispatch.death(entity, source);
	}

	/**
	 * {@link GameHook#ITEM_BREAK}: an item is about to get new damage. Returns the damage to give it.
	 *
	 * <p><b>Stage</b>: the start of {@code ItemStack.applyDamage}, after Unbreaking.
	 * <b>Side</b>: server. <b>Scope</b>: every item a player uses up; common keeps gear that breaks.
	 *
	 * <p>Pinned by {@code traits_save_breaking_gear}.
	 */
	public static int applyDamage(ItemStack stack, int damage, @Nullable LivingEntity owner) {
		delivered(GameHook.ITEM_BREAK);
		// Fabric only knows the owner when it is a player, so neither loader tells of a mob.
		return owner instanceof ServerPlayer && LootUtils.isLootGear(stack) && stack.isDamageableItem()
				&& damage >= stack.getMaxDamage() ? TraitDispatch.itemBreak(stack, owner, damage) : damage;
	}

	/**
	 * {@link GameHook#PICKUP}: a player picked up some or all of an item on the ground.
	 *
	 * <p><b>Stage</b>: once it is in the inventory. <b>Side</b>: server. <b>Scope</b>: every pickup.
	 *
	 * <p>Pinned by {@code deeds_reach_gear}.
	 *
	 * @param before what lay on the ground
	 * @param left   what still does
	 */
	public static void pickedUp(Player player, ItemStack before, ItemStack left) {
		delivered(GameHook.PICKUP);
		int count = before.getCount() - left.getCount();
		if (count > 0) {
			TraitDispatch.deed(player, On.PICKUP, null, before.copyWithCount(count), count);
		}
	}

	/**
	 * {@link GameHook#PICKUP_EXPERIENCE}: a player picked up an experience orb worth {@code value}.
	 *
	 * <p><b>Stage</b>: in {@code ExperienceOrb.playerTouch}, before Mending and the player get it.
	 * <b>Side</b>: server. <b>Scope</b>: every orb, each of a stack on its own.
	 *
	 * <p>Pinned by {@code deeds_reach_gear}.
	 */
	public static void pickedUpExperience(Player player, int value) {
		delivered(GameHook.PICKUP_EXPERIENCE);
		TraitDispatch.deed(player, On.PICKUP_EXPERIENCE, null, null, value);
	}

	/**
	 * {@link GameHook#FISH}: a player reeled in their line.
	 *
	 * <p><b>Stage</b>: the start of the fishing advancement trigger. <b>Side</b>: server.
	 * <b>Scope</b>: every catch. {@code caught} is empty for a hooked entity, which common leaves out.
	 *
	 * <p>Pinned by {@code deeds_reach_gear}.
	 */
	public static void fished(ServerPlayer player, Collection<ItemStack> caught) {
		delivered(GameHook.FISH);
		if (!caught.isEmpty()) {
			TraitDispatch.deed(player, On.FISH, null, caught.iterator().next().copy(), caught.size());
		}
	}

	/**
	 * {@link GameHook#BREED}: two animals a player fed made {@code child}, or an egg if it is null.
	 *
	 * <p><b>Stage</b>: the start of the breeding advancement trigger. <b>Side</b>: server.
	 * <b>Scope</b>: every pair.
	 *
	 * <p>Pinned by {@code deeds_reach_gear}.
	 */
	public static void bred(ServerPlayer player, LivingEntity parent, @Nullable LivingEntity child) {
		delivered(GameHook.BREED);
		TraitDispatch.deed(player, On.BREED, child != null ? child : parent, null, 0);
	}

	/**
	 * {@link GameHook#TRADE}: a player bought {@code bought} from a villager or trader.
	 *
	 * <p><b>Stage</b>: the start of the trading advancement trigger. <b>Side</b>: server.
	 * <b>Scope</b>: every trade.
	 *
	 * <p>Pinned by {@code deeds_reach_gear}.
	 */
	public static void traded(ServerPlayer player, LivingEntity villager, ItemStack bought) {
		delivered(GameHook.TRADE);
		TraitDispatch.deed(player, On.TRADE, villager, bought.copy(), bought.getCount());
	}

	/**
	 * {@link GameHook#SERVER_TICK}: a server tick ended.
	 *
	 * <p><b>Stage</b>: after the levels ticked. <b>Side</b>: server, on its thread.
	 * <b>Scope</b>: once per tick.
	 */
	public static void serverTick(MinecraftServer server) {
		delivered(GameHook.SERVER_TICK);
		// A copy: an effect can make a player leave the list.
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			HolderWatch.tick(player);
		}
		HolderWatch.forgetGone();
		Later.onServerTick();
		AttributeBoost.onServerTick();
		HighlightBlocks.onServerTick();
		TraitToggleSync.onServerTick(server);
	}

	/**
	 * {@link GameHook#SERVER_STOPPING}: the server is shutting down.
	 *
	 * <p><b>Stage</b>: while its levels are still loaded. <b>Side</b>: server.
	 * <b>Scope</b>: once per server, integrated or dedicated.
	 *
	 * <p>No gametest can see it, because a gametest ends before the server stops:
	 * {@code loader_hooks_all_bound} leaves it out.
	 */
	public static void serverStopping() {
		delivered(GameHook.SERVER_STOPPING);
		HighlightBlocks.onServerStopping();
		AttributeBoost.onServerStopping();
		HolderWatch.onServerStopping();
		Later.onServerStopping();
	}

	/**
	 * {@link GameHook#COMMANDS}: the server is building its command tree.
	 *
	 * <p><b>Stage</b>: while {@code dispatcher} still accepts registrations.
	 * <b>Side</b>: server. <b>Scope</b>: every time the tree is built, which is at
	 * startup and again on each datapack reload.
	 *
	 * <p>Pinned by {@code admin_commands}, which runs /randomloot through the server's
	 * own dispatcher.
	 */
	public static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
		delivered(GameHook.COMMANDS);
		ModCommands.register(dispatcher);
	}

	/**
	 * {@link GameHook#TRAIT_RELOAD}: the server is gathering the listeners that read its
	 * datapacks. Returns the one that reads trait definitions, for the shim to add under
	 * {@link TraitLoader#ID}.
	 *
	 * <p><b>Stage</b>: before the reload starts. <b>Side</b>: server, the integrated one
	 * included. <b>Scope</b>: startup and every {@code /reload}.
	 *
	 * <p>Pinned by {@code datapack_traits_load}.
	 *
	 * @param registries the registries this reload reads against
	 */
	public static TraitLoader traitLoader(HolderLookup.Provider registries) {
		delivered(GameHook.TRAIT_RELOAD);
		return new TraitLoader(registries);
	}

	/**
	 * {@link GameHook#TRAIT_SYNC}: players need the server's traits. Returns the packet for
	 * the shim to send to each of them.
	 *
	 * <p><b>Stage</b>: after the datapacks are loaded. <b>Side</b>: server. <b>Scope</b>:
	 * each player as they join, and everyone after a {@code /reload}.
	 *
	 * <p>The receiving end is {@link #traitsReceived}.
	 */
	public static TraitSync traitSync() {
		delivered(GameHook.TRAIT_SYNC);
		return TraitLoader.sync();
	}

	/**
	 * {@link GameHook#TRAITS_RECEIVED}: the packet from {@link #traitSync} has arrived.
	 *
	 * <p><b>Stage</b>: on the client's main thread. <b>Side</b>: client. <b>Scope</b>: every
	 * such packet, also in a world the client hosts itself. No gametest can pin it: they
	 * have no client.
	 *
	 * @param hosting whether this client runs the server it is on, and so already shares
	 *                that server's traits
	 */
	public static void traitsReceived(TraitSync traits, HolderLookup.Provider registries, boolean hosting) {
		delivered(GameHook.TRAITS_RECEIVED);
		if (!hosting) {
			TraitLoader.receive(traits, registries);
		}
	}

	/**
	 * {@link GameHook#CONFIG}: the config file's values changed.
	 *
	 * <p><b>Stage</b>: after {@link Config#SPEC} holds the new values. <b>Side</b>:
	 * both. <b>Scope</b>: the first load and every reload of {@code randomloot-common.toml}.
	 * <b>Thread</b>: any. A reload arrives on the config file watcher's own thread on both
	 * loaders, so nothing here may touch a server or its players; what has to reach them
	 * waits for the next {@link #serverTick}.
	 *
	 * <p><b>The Fabric shim adds its listeners before it registers the config.</b> Forge
	 * Config API Port reads the file inside {@code ConfigRegistry.register}, so a loading
	 * listener added after that call never hears the first load, and the values in the
	 * file then only arrive if it is edited while the game runs. The shim once had that
	 * order; measured then with {@code caseChance = 0.5} in the file, NeoForge ran with
	 * 0.5 and Fabric with the default 0.25. {@code loader_hooks_all_bound} fails on
	 * either loader when the first load does not arrive.
	 */
	public static void config() {
		delivered(GameHook.CONFIG);
		Config.onLoad();
		TraitToggleSync.onConfigLoad();
	}

	/**
	 * {@link GameHook#CREATIVE_TAB}: a creative tab's contents are being built.
	 *
	 * <p><b>Stage</b>: after vanilla filled the tab, so a stack given to {@code output}
	 * lands at its end, shown in the tab and in the search tab. <b>Side</b>: wherever
	 * tabs are built, which in play is the client. <b>Scope</b>: at least the tab
	 * {@link ModItems#CREATIVE_TAB}; a shim may deliver every tab and common ignores the
	 * others.
	 *
	 * <p>Pinned by {@code creative_tab_lists_mod_items}.
	 */
	public static void creativeTab(ResourceKey<CreativeModeTab> tab, Consumer<ItemStack> output) {
		delivered(GameHook.CREATIVE_TAB);
		if (!ModItems.CREATIVE_TAB.equals(tab)) {
			return;
		}

		for (Item item : ModItems.creativeTabItems()) {
			output.accept(new ItemStack(item));
		}
	}

	/**
	 * {@link GameHook#ANVIL_COMBINE}: an anvil worked out a result for its two inputs.
	 * Returns true when it must offer nothing, which the shim then makes so.
	 *
	 * <p>Every piece of gear is one of a kind, so vanilla's combining of two of the same
	 * item would destroy the right one's identity and repair the left one for free.
	 * Repairing gear with its repair material is a different right-hand input and is not
	 * refused.
	 *
	 * <p><b>Stage</b>: after vanilla computed the result. <b>Side</b>: both.
	 * <b>Scope</b>: every time an anvil with a left input recomputes.
	 *
	 * <p>Pinned by {@code anvil_cannot_combine_loot_gear}.
	 */
	public static boolean blocksAnvilCombine(ItemStack left, ItemStack right) {
		delivered(GameHook.ANVIL_COMBINE);
		return LootUtils.isLootGear(left) && LootUtils.isLootGear(right);
	}

	/**
	 * {@link GameHook#ENCHANT_GATE}: the game asks whether an enchantment may go on a
	 * stack. Returns {@code allow} or {@code deny} when the mod's per-type filter
	 * decides, and {@code loaderDefault} when it has no opinion: the stack is not gear,
	 * or the enchantment is in none of the mod's enchantment tags.
	 *
	 * <p>The three answers are passed in because each loader spells them its own way:
	 * NeoForge wants a boolean and its default is the item's inherited check, Fabric
	 * wants a tri-state whose third value hands the question back.
	 *
	 * <p><b>Stage</b>: in place of the loader's own answer. <b>Side</b>: both.
	 * <b>Scope</b>: the enchanting table, the anvil with a book, and every other path
	 * the loader routes through its enchantability check. A shim may ask for stacks that
	 * are not gear (Fabric's event does); those get {@code loaderDefault}.
	 *
	 * <p>Pinned by {@code enchanting_table_filters_by_type} and
	 * {@code anvil_books_filter_by_type}.
	 */
	public static <T> T enchantGate(ItemStack stack, Holder<Enchantment> enchantment, T allow, T deny,
			Supplier<T> loaderDefault) {
		delivered(GameHook.ENCHANT_GATE);
		Boolean allowed = LootUtils.gearEnchantGate(stack, enchantment);
		if (allowed == null) {
			return loaderDefault.get();
		}
		return allowed ? allow : deny;
	}

	/**
	 * {@link GameHook#LOOT_INJECTION}, for a loader whose hook sees the tables as they
	 * roll: gives {@code drops} the stacks to add to this table's drops.
	 *
	 * <p><b>Stage</b>: after {@code table} produced its own drops. <b>Side</b>: server.
	 * <b>Scope</b>: every table with an id that rolls, a table rolled from inside
	 * another included. {@link LootInjection} keeps that to one roll per loot context.
	 * This is Fabric's shape; see {@link LootInjection} for how the two differ.
	 *
	 * <p>Pinned, like the per-item form, by {@code loot_injection_rolls_once_per_chest}:
	 * exactly one case and one template per roll with both chances at 1.
	 */
	public static void lootInjection(Identifier table, LootContext context, Consumer<ItemStack> drops) {
		delivered(GameHook.LOOT_INJECTION);
		LootInjection.rollOncePerContext(table, context, drops);
	}

	/**
	 * {@link GameHook#LOOT_INJECTION}, for a loader whose hook runs once per injected
	 * item on a finished roll: gives {@code drops} the stacks of {@code item} to add.
	 *
	 * <p><b>Stage</b>: after the whole roll, nested tables included, produced its drops.
	 * <b>Side</b>: server. <b>Scope</b>: once per top-level roll and injected item, with
	 * the id of the table that was asked for. This is NeoForge's shape, one global loot
	 * modifier per item; see {@link LootInjection} for how the two differ.
	 */
	public static void lootInjection(Identifier queriedTable, LootContext context, Item item,
			Consumer<ItemStack> drops) {
		delivered(GameHook.LOOT_INJECTION);
		LootInjection.rollItem(queriedTable, context, item, drops);
	}

	/**
	 * {@link GameHook#SMITHING_TAKE}: a result is leaving a smithing table.
	 *
	 * <p><b>Stage</b>: before vanilla shrinks the three inputs. <b>Side</b>: both;
	 * only the server knows which recipe was used, so the client does nothing.
	 * <b>Scope</b>: once per take, for a click and for a shift-click, for any recipe.
	 *
	 * <p>Pinned by {@code smithing_take_consumes_count} and
	 * {@code smithing_shift_click_consumes_count}.
	 */
	public static void smithingTake(SmithingMenu menu, Player player) {
		delivered(GameHook.SMITHING_TAKE);
		TraitAdditionRecipe.onTake(menu, player);
	}

	/**
	 * {@link GameHook#PLAYER_JOIN}: a player joined the server.
	 *
	 * <p><b>Stage</b>: after the login packet and before the recipes are sent, so a client
	 * that draws recipes as they arrive already knows the toggles. <b>Side</b>: server, on its thread. <b>Scope</b>: every player who joins, not one who
	 * respawns or changes dimension. NeoForge's event also fires for {@code /reload}, with
	 * no player; a null one is not a join and is ignored.
	 */
	public static void playerJoin(@Nullable ServerPlayer player) {
		if (player == null) {
			return;
		}
		delivered(GameHook.PLAYER_JOIN);
		TraitToggleSync.sendTo(player);
		ModStat.syncProgress(player);
	}

	/**
	 * {@link GameHook#SERVER_TOGGLES}: the server's trait toggles arrived.
	 *
	 * <p><b>Stage</b>: on receipt. <b>Side</b>: client, on its main thread, so it stays in
	 * order with {@link #clientConnection}. <b>Scope</b>: every {@link ServerTraitToggles}.
	 *
	 * <p>Client only, so no gametest can see it.
	 */
	public static void serverToggles(ServerTraitToggles toggles) {
		delivered(GameHook.SERVER_TOGGLES);
		TraitToggleSync.onReceived(toggles);
	}

	/**
	 * {@link GameHook#CLIENT_CONNECTION}: the client entered or left a server.
	 *
	 * <p><b>Stage</b>: on entering, when the login packet has been handled and before any
	 * payload sent at {@link #playerJoin} is; on leaving, when the connection ends.
	 * Entering counts because a proxy can hand a client to another server without a
	 * disconnect. <b>Side</b>: client; leaving may arrive on the network thread (Fabric).
	 * <b>Scope</b>: every server, an integrated one included.
	 *
	 * <p>Client only, so no gametest can see it.
	 *
	 * @param remote whether the client is entering a server that it does not run itself. One
	 *               it runs shares its traits with the client, so they must stay as they are.
	 */
	public static void clientConnection(boolean remote) {
		delivered(GameHook.CLIENT_CONNECTION);
		TraitToggleSync.onClientConnectionChange();
		if (remote) {
			TraitLoader.forgetServer();
		}
	}
}
