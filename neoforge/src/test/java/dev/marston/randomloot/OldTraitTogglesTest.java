package dev.marston.randomloot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What becomes of a config file from when every trait had a line of its own. */
class OldTraitTogglesTest {

	private static final String OLD = """
			["Loot Chances"]
				#chance to find a case in a chest.
				caseChance = 0.5
			["Modifiers Enabled"]
				#should the Critical trait be enabled
				critical_enabled = false
				thorny_enabled = true
				void_touched_enabled = false
			["Modifier Settings"]
				livingWhispersPerMinute = 3
			""";

	@TempDir
	Path game;
	private Path configs;
	private Path defaults;

	@BeforeEach
	void folders() throws IOException {
		configs = game.resolve("config");
		defaults = Files.createDirectories(game.resolve("defaultconfigs"));
	}

	private static void write(Path folder, String toml) throws IOException {
		Files.createDirectories(folder);
		Files.writeString(folder.resolve(OldTraitToggles.FILE), toml);
	}

	private String carriedOver() throws IOException {
		OldTraitToggles.carryOver(configs, defaults);
		return Files.readString(configs.resolve(OldTraitToggles.FILE));
	}

	/** The file after the config library has been over it too, as it is when the mod reads it. */
	private static CommentedConfig loaded(String toml) {
		CommentedConfig config = new TomlParser().parse(toml);
		Config.SPEC.correct(config);
		return config;
	}

	private static Object disabled(CommentedConfig config) {
		return config.get(List.of("Modifier Settings", "disabledTraits"));
	}

	@Test
	void traitsSwitchedOffStayOffAndNothingElseChanges() throws IOException {
		write(configs, OLD);
		CommentedConfig config = loaded(carriedOver());

		assertEquals(List.of("critical", "void_touched"), disabled(config));
		assertEquals(0.5, config.<Double>get(List.of("Loot Chances", "caseChance")));
		assertEquals(3, config.<Integer>get(List.of("Modifier Settings", "livingWhispersPerMinute")));
		assertFalse(config.contains(List.of("Modifiers Enabled")), "the config library clears the old section out");
	}

	@Test
	void traitsAlreadyListedAreKept() throws IOException {
		write(configs, OLD + "\tdisabledTraits = [\"mypack:frostbite\", \"critical\"]\n");
		assertEquals(List.of("mypack:frostbite", "critical", "void_touched"), disabled(loaded(carriedOver())));
	}

	@Test
	void aFileWithNothingSwitchedOffIsNotTouched() throws IOException {
		String old = OLD.replace("false", "true");
		write(configs, old);
		assertEquals(old, carriedOver());
	}

	@Test
	void aFileThatCannotBeReadIsLeftToTheConfigLibrary() throws IOException {
		write(configs, "critical_enabled = = false");
		assertEquals("critical_enabled = = false", carriedOver());
	}

	/** Going on would let the config library delete the old lines with nothing to show for them. */
	@Test
	void aFailedWriteStopsTheLaunchAndLeavesTheFile() throws IOException {
		write(configs, OLD);
		Files.createDirectory(configs.resolve("randomloot-common.new.tmp.toml")); // where the new file is put together

		IllegalStateException problem = assertThrows(IllegalStateException.class,
				() -> OldTraitToggles.carryOver(configs, defaults));
		assertTrue(problem.getMessage().contains("critical, void_touched"), problem.getMessage());
		assertEquals(OLD, Files.readString(configs.resolve(OldTraitToggles.FILE)));
	}

	@Test
	void aModpacksOldDefaultsAreCarriedOverWhenThereIsNoFileYet() throws IOException {
		write(defaults, OLD);
		assertEquals(List.of("critical", "void_touched"), disabled(loaded(carriedOver())));
		assertEquals(OLD, Files.readString(defaults.resolve(OldTraitToggles.FILE)));
	}

	@Test
	void aPlayersOwnFileGoesBeforeAModpacksDefaults() throws IOException {
		write(defaults, OLD);
		write(configs, "");
		assertEquals("", carriedOver());
	}

	@Test
	void withNoFileAtAllNoneIsMade() {
		OldTraitToggles.carryOver(configs, defaults);
		assertFalse(Files.exists(configs));
	}
}
