package dev.marston.randomloot.neoforge;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.modifiers.TraitLoader;
import dev.marston.randomloot.loot.modifiers.TraitSync;
import dev.marston.randomloot.network.ServerTraitToggles;
import dev.marston.randomloot.platform.GameHooks;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.SmithingMenu;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.ArmorHurtEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import java.util.Map;

/**
 * The NeoForge shim for the loader hook contract: each handler unpacks one NeoForge
 * event and makes one call to {@link GameHooks}, whose javadoc says what that hook has
 * to be handed. No handler decides anything.
 *
 * <p>Six hooks are not events and are wired elsewhere: AFTER_USE_ITEM by
 * {@code mixin/ServerPlayerGameModeMixin}, BLOCK_DROPS and ENTITY_DROPS by
 * {@code mixin/BlockMixin} and {@code mixin/EntityDropsMixin}, ENCHANT_GATE by the {@code supportsEnchantment}
 * overrides on {@link NeoForgeLootItem} and {@link NeoForgeLootArmorItem}, and
 * LOOT_INJECTION by {@code CaseLootModifier} with its two files in
 * {@code data/randomloot/loot_modifiers/}. The client's two hooks, SERVER_TOGGLES and
 * CLIENT_CONNECTION, are in {@link NeoForgeClientEvents}.
 */
@EventBusSubscriber(modid = RandomLoot.MODID)
public final class NeoForgeEvents {

    private NeoForgeEvents() {
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        GameHooks.kill(event.getEntity(), event.getSource());
    }

    @SubscribeEvent
    public static void onLivingDamagePre(LivingDamageEvent.Pre event) {
        event.setNewDamage(GameHooks.damagePre(event.getEntity(), event.getSource(), event.getNewDamage()));
    }

    @SubscribeEvent
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        GameHooks.damagePost(event.getEntity(), event.getInflictedDamage());
    }

    @SubscribeEvent
    public static void onArmorHurt(ArmorHurtEvent event) {
        for (Map.Entry<EquipmentSlot, ArmorHurtEvent.ArmorEntry> entry : event.getArmorMap().entrySet()) {
            ArmorHurtEvent.ArmorEntry armorEntry = entry.getValue();
            event.setNewDamage(entry.getKey(), GameHooks.armorHurt(event.getEntity(),
                    armorEntry.armorItemStack, entry.getKey(), armorEntry.newDamage));
        }
    }

    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        event.setNewSpeed(GameHooks.breakSpeed(event.getEntity(), event.getNewSpeed()));
    }

    /**
     * Cancelling the event empties the result. isCombineRepairable=false on the two item
     * classes is not enough: it only stops the durability merge, and the enchantment
     * transfer would still produce a result. Fabric's shim is AnvilMenuMixin.
     */
    @SubscribeEvent
    public static void onAnvilUpdate(AnvilUpdateEvent event) {
        if (GameHooks.blocksAnvilCombine(event.getLeft(), event.getRight())) {
            event.setCanceled(true);
        }
    }

    /**
     * Fired once per take, before the inputs shrink, for a click (from onTake) and for a
     * shift-click (from onQuickCraft) alike. The event's javadoc warns against touching
     * the inputs because vanilla is about to decrement them; shrinking the addition
     * further is exactly the point here, and vanilla re-reads the slot before its own
     * shrink. The event carries the player and not the menu, and getResult() is no use:
     * on a shift-click it is a copy of gear that is already in the inventory. Fabric's
     * shim is SmithingMenuMixin.
     */
    @SubscribeEvent
    public static void onItemSmithed(PlayerEvent.ItemSmithedEvent event) {
        if (event.getEntity().containerMenu instanceof SmithingMenu menu) {
            GameHooks.smithingTake(menu, event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onJump(LivingEvent.LivingJumpEvent event) {
        GameHooks.jump(event.getEntity());
    }

    @SubscribeEvent
    public static void onFinishUsing(LivingEntityUseItemEvent.Finish event) {
        GameHooks.finishedUsing(event.getEntity(), event.getItem());
    }

    /** Last, to see what other mods made of the block. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onShieldBlock(LivingShieldBlockEvent event) {
        if (event.getBlocked() && event.getBlockedDamage() > 0.0f) {
            GameHooks.shieldBlock(event.getEntity(), event.getDamageSource(), event.getBlockedDamage());
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        GameHooks.serverTick(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        GameHooks.serverStopping();
    }

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        GameHooks.commands(event.getDispatcher());
    }

    @SubscribeEvent
    public static void addTraitLoader(AddServerReloadListenersEvent event) {
        event.addListener(TraitLoader.ID, GameHooks.traitLoader(event.getServerResources().getRegistryLookup()));
    }

    /** Joining and /reload. Not PlayerLoggedInEvent, which comes after the recipes. The event's player is null for /reload. */
    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        TraitSync traits = GameHooks.traitSync();
        event.getRelevantPlayers().filter(player -> player.connection.hasChannel(TraitSync.TYPE))
                .forEach(player -> PacketDistributor.sendToPlayer(player, traits));
        GameHooks.playerJoin(event.getPlayer());
    }

    // Mod-bus events below: @EventBusSubscriber auto-routes by event type in 26.x.

    /**
     * Optional, so a client and a server on different versions of the mod can still connect.
     * The client's handlers are registered in {@link NeoForgeClientEvents}.
     */
    @SubscribeEvent
    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TraitSync.TYPE, TraitSync.STREAM_CODEC)
                .playToClient(ServerTraitToggles.TYPE, ServerTraitToggles.CODEC);
    }

    @SubscribeEvent
    public static void onConfigLoad(ModConfigEvent event) {
        GameHooks.config();
    }

    @SubscribeEvent
    public static void addCreative(BuildCreativeModeTabContentsEvent event) {
        GameHooks.creativeTab(event.getTabKey(), event::accept);
    }
}
