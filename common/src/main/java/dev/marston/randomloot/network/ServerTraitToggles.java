package dev.marston.randomloot.network;

import dev.marston.randomloot.RandomLoot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Server to client, play phase: the tag names of the traits the server's config switches
 * off. Every other trait is on. When it is sent is {@link TraitToggleSync}'s business.
 */
public record ServerTraitToggles(List<String> disabled) implements CustomPacketPayload {

	public static final Type<ServerTraitToggles> TYPE = new Type<>(
			Identifier.fromNamespaceAndPath(RandomLoot.MODID, "trait_toggles"));

	public static final StreamCodec<FriendlyByteBuf, ServerTraitToggles> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8.<FriendlyByteBuf>cast().apply(ByteBufCodecs.list()),
			ServerTraitToggles::disabled,
			ServerTraitToggles::new);

	@Override
	public Type<ServerTraitToggles> type() {
		return TYPE;
	}
}
