package dev.marston.randomloot.fabric;

import dev.marston.randomloot.Config;
import dev.marston.randomloot.OldTraitToggles;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.items.ModItems;
import dev.marston.randomloot.loot.modifiers.TraitLoader;
import dev.marston.randomloot.loot.modifiers.TraitSync;
import dev.marston.randomloot.network.ServerTraitToggles;
import dev.marston.randomloot.platform.GameHooks;
import dev.marston.randomloot.recipes.Recipies;
import fuzs.forgeconfigapiport.fabric.api.v6.ConfigRegistry;
import fuzs.forgeconfigapiport.fabric.api.v6.ModConfigEvents;
import fuzs.forgeconfigapiport.fabric.fml.config.ModConfig;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.item.v1.EnchantmentEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization;
import net.fabricmc.fabric.api.resource.v1.DataResourceLoader;
import net.fabricmc.fabric.api.util.TriState;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The Fabric mod entrypoint and, in {@link #registerHooks}, most of the Fabric shim for
 * the loader hook contract: each listener unpacks one Fabric API event and makes one call
 * to {@link GameHooks}, whose javadoc says what that hook has to be handed.
 *
 * <p>Fabric API has no event, or none at the right stage, for these hooks; they are
 * mixins, listed in {@code randomloot.fabric.mixins.json}: DAMAGE_PRE and DAMAGE_POST
 * ({@code LivingEntityMixin} and {@code PlayerMixin}), ARMOR_HURT
 * ({@code ItemStackMixin}), BREAK_SPEED ({@code PlayerMixin}), ANVIL_COMBINE
 * ({@code AnvilMenuMixin}) and SMITHING_TAKE ({@code SmithingMenuMixin}). Those neither
 * loader has are in common, in {@code randomloot.mixins.json}. The client's two hooks, SERVER_TOGGLES and
 * CLIENT_CONNECTION, are in {@link RandomLootFabricClient}.
 */
public class RandomLootFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        // Common registration (items, components, criteria, recipe serializers).
        RandomLoot.init();

        // JEI reads recipes the server syncs, and on Fabric it asks for vanilla's serializers only.
        // (On NeoForge it asks for whole recipe types, which covers ours.)
        RecipeSynchronization.synchronizeRecipeSerializer(Recipies.TRAIT_ADDITION_RECIPE.get());

        // Dispenser behavior; mod init is single-threaded on Fabric so no deferral needed.
        RandomLoot.commonSetup();

        // NeoForge-style TOML config via Forge Config API Port; same file name on both loaders.
        // The hooks go first: Forge Config API Port loads the file inside register(), so a
        // loading listener added after it never hears the first load, and the mod then runs
        // on its defaults whatever the file says. FCAP 26.4 renamed COMMON to LOCAL (as FML did
        // in 26.3); the explicit file name keeps it randomloot-common.toml, matching NeoForge.
        registerHooks();
        FabricLoader loader = FabricLoader.getInstance();
        OldTraitToggles.carryOver(loader.getConfigDir(), loader.getGameDir().resolve("defaultconfigs"));
        ConfigRegistry.INSTANCE.register(RandomLoot.MODID, ModConfig.Type.LOCAL, Config.SPEC, OldTraitToggles.FILE);

        // Shared gametests from the common table; does nothing outside a gametest run or dev environment.
        RandomLootFabricGameTests.registerShared();
    }

    private static void registerHooks() {
        // Both registrations matter: dropping .reloading silently breaks /reload-time
        // config refresh, which NeoForge gets from the single ModConfigEvent.
        ModConfigEvents.loading(RandomLoot.MODID).register(config -> GameHooks.config());
        ModConfigEvents.reloading(RandomLoot.MODID).register(config -> GameHooks.config());

        ServerLivingEntityEvents.AFTER_DEATH.register(GameHooks::kill);

        ServerTickEvents.END_SERVER_TICK.register(GameHooks::serverTick);

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> GameHooks.serverStopping());

        PayloadTypeRegistry.clientboundPlay().register(ServerTraitToggles.TYPE, ServerTraitToggles.CODEC);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> GameHooks.playerJoin(handler.getPlayer()));

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                GameHooks.commands(dispatcher));

        DataResourceLoader.get().registerReloadListener(TraitLoader.ID, GameHooks::traitLoader);

        // Fires for a player who joins and, after a /reload, for everyone.
        PayloadTypeRegistry.clientboundPlay().registerLarge(TraitSync.TYPE, TraitSync.STREAM_CODEC, TraitSync.MAX_BYTES);
        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> {
            TraitSync traits = GameHooks.traitSync();
            if (ServerPlayNetworking.canSend(player, TraitSync.TYPE)) {
                ServerPlayNetworking.send(player, traits);
            }
        });

        CreativeModeTabEvents.modifyOutputEvent(ModItems.CREATIVE_TAB).register(output ->
                GameHooks.creativeTab(ModItems.CREATIVE_TAB, output::accept));

        // NeoForge's shim is the supportsEnchantment override on its two item classes.
        EnchantmentEvents.ALLOW_ENCHANTING.register((enchantment, target, context) ->
                GameHooks.enchantGate(target, enchantment, TriState.TRUE, TriState.FALSE, () -> TriState.DEFAULT));

        // Fired for every table as it rolls, nested ones included; a table defined inline
        // has no id and is skipped. NeoForge's shim is the case_item global loot modifier.
        LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> table.unwrapKey().ifPresent(key ->
                GameHooks.lootInjection(key.identifier(), context, drops::add)));
    }
}
