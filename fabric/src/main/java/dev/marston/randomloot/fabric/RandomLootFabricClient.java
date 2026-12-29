package dev.marston.randomloot.fabric;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitLoader;
import dev.marston.randomloot.loot.modifiers.TraitSync;
import net.fabricmc.api.ClientModInitializer;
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

        // The host of a world shares its server's registry, so it has the traits already.
        ClientPlayNetworking.registerGlobalReceiver(TraitSync.TYPE, (traits, context) -> {
            if (!context.client().hasSingleplayerServer()) {
                TraitLoader.receive(traits, context.player().registryAccess());
            }
        });
    }
}
