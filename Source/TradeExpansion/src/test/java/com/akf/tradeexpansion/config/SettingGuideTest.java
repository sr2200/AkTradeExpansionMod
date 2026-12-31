package com.akf.tradeexpansion.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** What the settings screen shows first and the headings of the rest (design G-3). */
class SettingGuideTest {
	private static final Path LANG = Path.of("src/main/resources/assets/ak_trade_expansion/lang");
	private static final Path LIST = Path.of("../../docs/config.md");

	private static Set<String> keys() {
		JsonObject file = TradeExpansionConfig.CODEC.encodeStart(JsonOps.INSTANCE, TradeExpansionConfig.defaults()).getOrThrow().getAsJsonObject();
		Set<String> keys = new TreeSet<>();
		for (Map.Entry<String, JsonElement> section : file.entrySet()) {
			if (section.getValue() instanceof JsonObject values) values.keySet().forEach(name -> keys.add(section.getKey() + "." + name));
		}
		return keys;
	}

	@Test
	void basicSettingsExist() {
		Set<String> unknown = new TreeSet<>(SettingGuide.BASIC);
		unknown.removeAll(keys());
		assertEquals(Set.of(), unknown);
		assertTrue(SettingGuide.BASIC.size() <= 100, "too many to call them the most used");
	}

	/** Every setting on a tab with several sections has a heading in both languages. */
	@Test
	void sectionsAreNamed() throws IOException {
		Set<String> whole = Set.of("currency", "price", "recovery", "wallet", "reputation", "client", "consumables", "goods"); // one section on their tab
		for (String language : new String[]{"ja_jp", "en_us"}) {
			JsonObject lang = JsonParser.parseString(Files.readString(LANG.resolve(language + ".json"))).getAsJsonObject();
			Set<String> missing = new TreeSet<>();
			for (String key : keys()) {
				String section = SettingGuide.section(key);
				if (!whole.contains(section) && !lang.has("config.ak_trade_expansion.section." + section)) missing.add(section);
			}
			assertEquals(Set.of(), missing, language);
		}
	}

	@Test
	void longestPrefixWins() {
		assertEquals("adventure_escort", SettingGuide.section("adventure.escortShare"));
		assertEquals("adventure_relief", SettingGuide.section("adventure.reliefDays"));
		assertEquals("adventure_relic", SettingGuide.section("adventure.relicShare"));
		assertEquals("adventure", SettingGuide.section("adventure.requests"));
		assertEquals("villager_cart", SettingGuide.section("villager.transportMax"));
		assertEquals("other", SettingGuide.section("log.trades"));
	}

	/** docs/config.md marks the same settings with a star. */
	@Test
	void theListMarksTheBasicSettings() throws IOException {
		assertTrue(Files.exists(LIST), "run from the Gradle project");
		Set<String> marked = new TreeSet<>();
		Matcher m = Pattern.compile("(?m)^\\| ★ `([\\w.]+)`").matcher(Files.readString(LIST));
		while (m.find()) marked.add(m.group(1));
		assertEquals(new TreeSet<>(SettingGuide.BASIC), marked);
	}
}
