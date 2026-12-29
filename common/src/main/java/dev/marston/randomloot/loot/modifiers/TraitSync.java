package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.RandomLoot;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/** The server's trait definitions, by tag, as the JSON they were written in. */
public record TraitSync(Map<String, String> definitions) implements CustomPacketPayload {

	/** The largest one definition may be, in characters. */
	private static final int MAX_DEFINITION = 1 << 18;

	/** The largest the whole packet may be, in bytes, for a loader that asks. */
	public static final int MAX_BYTES = 1 << 24;

	public static final Type<TraitSync> TYPE = new Type<>(Identifier.fromNamespaceAndPath(RandomLoot.MODID, "traits"));

	public static final StreamCodec<RegistryFriendlyByteBuf, TraitSync> STREAM_CODEC = ByteBufCodecs
			.<RegistryFriendlyByteBuf, String, String, Map<String, String>>map(HashMap::new, ByteBufCodecs.STRING_UTF8,
					ByteBufCodecs.stringUtf8(MAX_DEFINITION))
			.map(TraitSync::new, TraitSync::definitions);

	@Override
	public Type<TraitSync> type() {
		return TYPE;
	}
}
