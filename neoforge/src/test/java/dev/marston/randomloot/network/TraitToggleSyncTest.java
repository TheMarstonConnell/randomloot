package dev.marston.randomloot.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.marston.randomloot.Config;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The toggle sync apart from gear, whose tooltip is the {@code client_follows_server_toggles} gametest. */
class TraitToggleSyncTest {

	@AfterEach
	void leaveTheServer() {
		Config.dropServerToggles();
	}

	@Test
	void aTraitOffOnTheServerIsOffForItsClient() {
		TraitToggleSync.onReceived(new ServerTraitToggles(List.of("thorny")));
		assertFalse(Config.traitEnabled("thorny"));
		assertTrue(Config.traitEnabled("bulwark"));

		TraitToggleSync.onClientConnectionChange();
		assertTrue(Config.traitEnabled("thorny"));
	}

	@Test
	void aTraitOffOnlyOnTheClientIsOnWhileConnected() {
		try (Config.Substitution off = Config.traitToggle("thorny").substitute(false)) {
			TraitToggleSync.onReceived(new ServerTraitToggles(List.of()));
			assertTrue(Config.traitEnabled("thorny"));

			TraitToggleSync.onClientConnectionChange();
			assertFalse(Config.traitEnabled("thorny"));
		}
	}

	@Test
	void theClientsOwnSettingsAreLeftAlone() {
		TraitToggleSync.onReceived(new ServerTraitToggles(List.of("thorny")));
		assertTrue(Config.traitToggle("thorny").get());
		assertEquals(List.of(), Config.disabledTraits());
	}

	@Test
	void aLaterSendReplacesTheEarlierOne() {
		TraitToggleSync.onReceived(new ServerTraitToggles(List.of("thorny")));
		TraitToggleSync.onReceived(new ServerTraitToggles(List.of("bulwark", "a_trait_only_the_server_has")));
		assertTrue(Config.traitEnabled("thorny"));
		assertFalse(Config.traitEnabled("bulwark"));
	}

	@Test
	void thePayloadSurvivesTheWire() {
		try (Config.Substitution thorny = Config.traitToggle("thorny").substitute(false);
				Config.Substitution veiny = Config.traitToggle("veiny").substitute(false)) {
			ServerTraitToggles sent = new ServerTraitToggles(Config.disabledTraits());
			assertEquals(2, sent.disabled().size());

			FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
			ServerTraitToggles.CODEC.encode(wire, sent);
			assertEquals(sent, ServerTraitToggles.CODEC.decode(wire));
			assertEquals(0, wire.readableBytes());
		}
	}

	@Test
	void oneConfigLoadIsSentOnce() {
		TraitToggleSync.takeChange(); // the first load of this JVM
		TraitToggleSync.onConfigLoad();
		assertTrue(TraitToggleSync.takeChange());
		assertFalse(TraitToggleSync.takeChange());
	}
}
