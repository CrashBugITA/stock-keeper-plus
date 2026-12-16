package io.github.crashbugita.stockkeeperplus.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import io.github.crashbugita.stockkeeperplus.client.JeiSearchRules.Index;
import io.github.crashbugita.stockkeeperplus.client.JeiSearchRules.Mode;
import io.github.crashbugita.stockkeeperplus.client.JeiSearchRules.Token;

class JeiSearchRulesTest {
	private static final Function<Index, Mode> DEFAULTS = index -> index.defaultMode;

	// The Create Aeronautics bundle: three mods, and Create Simulated's JEI plugin registers each one's
	// id as an extra name of the other two.
	private static final Map<String, String> NAMES = Map.of("aeronautics", "Create Aeronautics", "simulated",
		"Create Simulated", "offroad", "Create Offroad", "create", "Create", "minecraft", "Minecraft");
	private static final Map<String, Set<String>> ALIASES = Map.of("aeronautics", Set.of("simulated", "offroad"),
		"simulated", Set.of("aeronautics", "offroad"), "offroad", Set.of("aeronautics", "simulated"));

	private static Set<String> modNames(String modId, boolean ids, boolean aliases, boolean shortNames) {
		return JeiSearchRules.modSearchNames(modId, modId, id -> NAMES.getOrDefault(id, JeiSearchRules.fallbackModName(id)),
			id -> ALIASES.getOrDefault(id, Set.of()), ids, aliases, shortNames);
	}

	/** Defaults of JEI: mod ids and extra names on, short names off. */
	private static boolean modMatches(String modId, String query) {
		return modNames(modId, true, true, false).stream()
			.anyMatch(name -> name.contains(query));
	}

	// --- @aero -----------------------------------------------------------------------------------

	@Test
	void aeroFindsTheWholeAeronauticsBundleLikeJei() {
		assertTrue(modMatches("aeronautics", "aero"));
		assertTrue(modMatches("simulated", "aero"), "Create Simulated has aeronautics as an extra name");
		assertTrue(modMatches("offroad", "aero"), "Create Offroad has aeronautics as an extra name");
		assertFalse(modMatches("create", "aero"));
		assertFalse(modMatches("minecraft", "aero"));
	}

	@Test
	void extraNamesAreLeftOutWhenJeiIsToldTo() {
		assertFalse(modNames("simulated", true, false, false).stream()
			.anyMatch(name -> name.contains("aero")));
	}

	@Test
	void modNamesAreSearchedWithoutSpaces() {
		assertTrue(modMatches("aeronautics", "createaero"));
		assertFalse(modMatches("aeronautics", "create aero"));
	}

	@Test
	void modIdsAreSearchedOnlyWhenJeiSaysSo() {
		assertTrue(modNames("offroad", true, false, false).contains("offroad"));
		assertEquals(Set.of("createoffroad"), modNames("offroad", false, false, false));
	}

	@Test
	void theModThatShowsTheItemAndTheOneThatRegisteredItAreBothSearched() {
		Set<String> names = JeiSearchRules.modSearchNames("aeronautics", "create", NAMES::get, id -> Set.of(), true,
			false, false);
		assertEquals(Set.of("createaeronautics", "create", "aeronautics"), names);
	}

	@Test
	void unloadedModsAreNamedAfterTheirId() {
		assertEquals("Somemod", JeiSearchRules.fallbackModName("somemod"));
		assertEquals(Set.of("somemod"), modNames("somemod", true, true, false));
	}

	@Test
	void shortModNamesFollowJei() {
		assertEquals(List.of("CA", "CrAe"), JeiSearchRules.shortModNames("Create Aeronautics"));
		assertEquals(List.of("CA", "CrAe"), JeiSearchRules.shortModNames("CreateAeronautics"));
		// JEI keeps the capitals here (they are lowercased with the rest), and splits before a _ keeping it.
		assertEquals(List.of("s_", "st_k"), JeiSearchRules.shortModNames("stock_keeper"));
		assertEquals(List.of(), JeiSearchRules.shortModNames("Create"));
		assertTrue(modNames("aeronautics", false, false, true).contains("crae"));
		assertFalse(modNames("aeronautics", false, false, false).contains("crae"));
	}

	// --- Parsing ---------------------------------------------------------------------------------

	private static List<List<Token>> parse(String query) {
		return JeiSearchRules.parse(query, DEFAULTS);
	}

	@Test
	void prefixesPickTheIndex() {
		List<Token> words = parse("@Aero #c:ingots $info %tab &id").getFirst();
		assertEquals(Index.MOD, words.get(0)
			.index());
		assertEquals("aero", words.get(0)
			.text());
		assertEquals(Index.TAG, words.get(1)
			.index());
		assertEquals(Index.TOOLTIP, words.get(2)
			.index());
		// Creative tab and id search are off in JEI by default: the prefix stays part of the word.
		assertNull(words.get(3)
			.index());
		assertEquals("%tab", words.get(3)
			.text());
		assertNull(words.get(4)
			.index());
	}

	@Test
	void wordsAlternativesExclusionsAndPhrases() {
		List<List<Token>> groups = parse("mech -arm | \"brass hand\" @\"create aero\" a\\ b");
		assertEquals(2, groups.size());
		assertEquals(List.of(new Token(null, "mech", false), new Token(null, "arm", true)), groups.get(0));
		assertEquals(List.of(new Token(null, "brass hand", false), new Token(Index.MOD, "create aero", false),
			new Token(null, "a b", false)), groups.get(1));
	}

	// --- Tooltip ---------------------------------------------------------------------------------

	@Test
	void tooltipIsSearchedByWordWithoutNameModAndId() {
		Set<String> words = JeiSearchRules.tooltipWords(List.of("Propeller Bearing", "Hold [Shift] for  summary",
			"Create Aeronautics", "aeronautics"), "Propeller Bearing", "Create Aeronautics", "aeronautics",
			"propeller_bearing");
		assertTrue(words.contains("propeller"), "the name line's words are searched, as in JEI");
		assertTrue(words.contains("[shift]"));
		assertTrue(words.contains("summary"));
		assertTrue(words.contains("create"));
		assertFalse(words.contains("aeronautics"), "the mod id word is removed");
		assertFalse(words.contains(""));
		assertFalse(words.stream()
			.anyMatch(word -> word.contains(" ")));
	}

	@Test
	void aLonePrefixIsNotAWord() {
		assertEquals(List.of(new Token(null, "cog", false)), parse("cog -@ #").getFirst());
		// With the prefix off, the character is an ordinary word, as in JEI.
		assertEquals(List.of(new Token(null, "%", false)), parse("%").getFirst());
	}

	// --- Tags ------------------------------------------------------------------------------------

	@Test
	void tagsAreSearchedByPathLikeJei() {
		Set<String> tags = JeiSearchRules.tagSearchNames(List.of("c:ingots/brass", "c:ingots"), List.of());
		assertEquals(Set.of("ingots/brass", "ingots"), tags);
		assertTrue(tags.stream()
			.anyMatch(tag -> tag.contains("ingots")));
		assertFalse(tags.stream()
			.anyMatch(tag -> tag.contains("c:")), "JEI does not search the tag's namespace");
	}

	@Test
	void blockTagsOfBlockItemsAreSearchedToo() {
		Set<String> tags = JeiSearchRules.tagSearchNames(List.of("minecraft:logs"),
			List.of("minecraft:mineable/axe", "minecraft:logs"));
		assertEquals(Set.of("logs", "mineable/axe"), tags);
	}

	// --- Creative tabs ---------------------------------------------------------------------------

	@Test
	void creativeTabsAreSearchedByWord() {
		Set<String> words = JeiSearchRules.words(List.of("Create's Building Blocks", "Create"));
		assertEquals(Set.of("create's", "building", "blocks", "create"), words);
	}
}
