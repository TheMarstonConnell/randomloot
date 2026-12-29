package dev.marston.randomloot.neoforge;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.modifiers.TraitSync;
import dev.marston.randomloot.platform.GameHooks;
import net.minecraft.client.Minecraft;
import dev.marston.randomloot.network.ServerTraitToggles;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = RandomLoot.MODID, value = Dist.CLIENT)
public final class NeoForgeClientEvents {

    private NeoForgeClientEvents() {
    }

    // Since 26.4 range-select properties are a vanilla client registry, filled through RegisterEvent.
    @SubscribeEvent
    public static void registerRangeProperties(RegisterEvent event) {
        event.register(ClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE,
                Identifier.fromNamespaceAndPath(RandomLoot.MODID, "cosmetic"),
                () -> LootUtils.TextureProperty.MAP_CODEC);
    }

    @SubscribeEvent
    public static void registerPayloadHandlers(RegisterClientPayloadHandlersEvent event) {
        event.register(TraitSync.TYPE, (traits, context) -> GameHooks.traitsReceived(traits,
                context.player().registryAccess(), Minecraft.getInstance().hasSingleplayerServer()));
        event.register(ServerTraitToggles.TYPE, (toggles, context) -> GameHooks.serverToggles(toggles));
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        GameHooks.clientConnection(!Minecraft.getInstance().hasSingleplayerServer());
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        GameHooks.clientConnection(false);
    }
}
