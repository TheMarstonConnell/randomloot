package dev.marston.randomloot.fabric;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitSync;
import dev.marston.randomloot.platform.GameHooks;
import net.fabricmc.api.ClientModInitializer;
import dev.marston.randomloot.network.ServerTraitToggles;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

public class RandomLootFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // The randomloot:cosmetic range property drives per-stack texture selection
        // in items/tool.json + items/armor.json. Since 26.4 the property types live in
        // a vanilla client registry (Fabric API defers its freeze past mod init);
        // NeoForge wraps the same registration in an event.
        Registry.register(
                BuiltInClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE,
                Identifier.fromNamespaceAndPath(RandomLoot.MODID, "cosmetic"),
                LootUtils.TextureProperty.MAP_CODEC);

        ClientPlayNetworking.registerGlobalReceiver(TraitSync.TYPE, (traits, context) -> GameHooks.traitsReceived(traits,
                context.player().registryAccess(), context.client().hasSingleplayerServer()));
        // SERVER_TOGGLES and CLIENT_CONNECTION of the loader hook contract.
        ClientPlayNetworking.registerGlobalReceiver(ServerTraitToggles.TYPE,
                (toggles, context) -> GameHooks.serverToggles(toggles));
        ClientPlayConnectionEvents.JOIN.register(
                (listener, sender, client) -> GameHooks.clientConnection(!client.hasSingleplayerServer()));
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> GameHooks.clientConnection(false));
    }
}
