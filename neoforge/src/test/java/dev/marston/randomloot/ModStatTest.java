package dev.marston.randomloot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.marston.randomloot.stats.ModStat;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;

class ModStatTest {

	/** The Statistics screen lists what Stats.CUSTOM iterates, so a stat the mod never created is missing from it. */
	@Test
	void everyStatIsOnTheStatisticsScreen() {
		Set<Identifier> listed = new HashSet<>();
		for (Stat<Identifier> stat : Stats.CUSTOM) {
			listed.add(BuiltInRegistries.CUSTOM_STAT.getKey(stat.getValue()));
		}
		for (ModStat stat : ModStat.values()) {
			assertTrue(listed.contains(Identifier.fromNamespaceAndPath(RandomLoot.MODID, stat.id())), stat.id());
		}
	}

	/** A stat added without regenerating the wiki would show its raw translation key in game. */
	@Test
	void everyStatHasItsName() throws IOException {
		try (Reader file = new InputStreamReader(
				ModStat.class.getResourceAsStream("/assets/randomloot/lang/en_us.json"), StandardCharsets.UTF_8)) {
			JsonObject lang = JsonParser.parseReader(file).getAsJsonObject();
			for (ModStat stat : ModStat.values()) {
				assertTrue(lang.has(stat.translationKey()), "no lang entry for " + stat.id());
				assertEquals(stat.displayName(), lang.get(stat.translationKey()).getAsString());
			}
		}
	}
}
