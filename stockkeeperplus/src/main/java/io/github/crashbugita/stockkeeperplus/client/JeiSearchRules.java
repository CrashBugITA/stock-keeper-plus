package io.github.crashbugita.stockkeeperplus.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.jetbrains.annotations.Nullable;

/**
 * The parts of JEI's search that do not need the game: how the search text is split into words, and
 * which strings an item's mod and tooltip give to search in. Kept apart from {@link JeiStyleSearch} so
 * the rules can be tested without starting Minecraft.
 */
final class JeiSearchRules {
	enum Index {
		MOD('@', "modNameSearchMode", Mode.REQUIRE_PREFIX),
		TAG('#', "tagSearchMode", Mode.REQUIRE_PREFIX),
		TOOLTIP('$', "tooltipSearchMode", Mode.ENABLED),
		CREATIVE_TAB('%', "creativeTabSearchMode", Mode.DISABLED),
		ID('&', "resourceLocationSearchMode", Mode.DISABLED);

		final char prefix;
		final String configKey;
		final Mode defaultMode;

		Index(char prefix, String configKey, Mode defaultMode) {
			this.prefix = prefix;
			this.configKey = configKey;
			this.defaultMode = defaultMode;
		}
	}

	/** JEI's SearchMode. */
	enum Mode {
		ENABLED, REQUIRE_PREFIX, DISABLED
	}

	/** One search word: where to look ({@code null} = name and every ENABLED index), its text, and if it excludes. */
	record Token(@Nullable Index index, String text, boolean negated) {}

	private static final Pattern WHITESPACE = Pattern.compile("\\s+");
	/** JEI's MOD_NAME_SEPARATOR_PATTERN: before a capital, _ or -, and at spaces. */
	private static final Pattern MOD_NAME_SEPARATOR = Pattern.compile("(?=[A-Z_-])|\\s+");

	private JeiSearchRules() {}

	// --- Parsing --------------------------------------------------------------------------------

	/** Same rules as JEI's SearchTokenizer: alternatives (split by |), each a list of words. */
	static List<List<Token>> parse(String query, Function<Index, Mode> modes) {
		List<List<Token>> groups = new ArrayList<>();
		List<Token> group = new ArrayList<>();
		StringBuilder word = new StringBuilder();
		boolean quoted = false;
		boolean negated = false;
		boolean escaped = false;
		for (int i = 0; i < query.length(); i++) {
			char c = query.charAt(i);
			if (escaped) {
				word.append(c);
				escaped = false;
			} else if (c == '\\') {
				escaped = true;
			} else if (c == '"') {
				if (quoted) {
					add(group, word, negated, modes);
					quoted = false;
					negated = false;
				} else if (!word.isEmpty() && !isPrefix(word)) {
					add(group, word, negated, modes);
					negated = false;
				} else {
					quoted = true;
				}
			} else if (!quoted && Character.isWhitespace(c)) {
				add(group, word, negated, modes);
				negated = false;
			} else if (!quoted && c == '|') {
				add(group, word, negated, modes);
				negated = false;
				groups.add(group);
				group = new ArrayList<>();
			} else if (!quoted && word.isEmpty() && c == '-') {
				negated = true;
			} else {
				word.append(c);
			}
		}
		add(group, word, negated, modes);
		groups.add(group);
		return groups;
	}

	/** A single character that is not a letter, digit, - or |: a prefix waiting for a quoted phrase. */
	private static boolean isPrefix(StringBuilder word) {
		if (word.length() != 1)
			return false;
		char c = word.charAt(0);
		return !Character.isLetterOrDigit(c) && c != '-' && c != '|';
	}

	private static void add(List<Token> group, StringBuilder word, boolean negated, Function<Index, Mode> modes) {
		String text = word.toString()
			.trim();
		word.setLength(0);
		if (text.isEmpty())
			return;
		Index index = null;
		for (Index candidate : Index.values()) {
			if (text.charAt(0) == candidate.prefix && modes.apply(candidate) != Mode.DISABLED) {
				index = candidate;
				text = text.substring(1);
				break;
			}
		}
		// A prefix on its own is not a word for JEI: "-@" excludes nothing.
		if (text.isEmpty())
			return;
		group.add(new Token(index, lower(text), negated));
	}

	// --- Mod names ------------------------------------------------------------------------------

	/**
	 * What {@code @} searches in, as JEI's ListElementInfo builds it: the names of the item's mods (the
	 * one that shows it, and the one that registered it when they differ), their ids, the extra names
	 * other mods' JEI plugins add to them, and their short names; lowercase, without spaces.
	 *
	 * @param displayModId the mod the item says made it ({@code Item#getCreatorModId})
	 * @param namespace the namespace of the item's registry id
	 * @param modName a mod's display name from its id
	 * @param modAliases the extra names JEI plugins registered for a mod id
	 */
	static Set<String> modSearchNames(String displayModId, String namespace, Function<String, String> modName,
		Function<String, ? extends Collection<String>> modAliases, boolean searchModIds, boolean searchModAliases,
		boolean searchShortModNames) {
		List<String> modIds = displayModId.equals(namespace) ? List.of(displayModId) : List.of(displayModId, namespace);
		List<String> modNames = modIds.stream()
			.map(modName)
			.toList();
		Set<String> names = new LinkedHashSet<>(modNames);
		if (searchModIds)
			names.addAll(modIds);
		if (searchModAliases)
			for (String modId : modIds)
				names.addAll(modAliases.apply(modId));
		if (searchShortModNames)
			for (String name : modNames)
				names.addAll(shortModNames(name));
		Set<String> out = new LinkedHashSet<>();
		for (String name : names)
			out.add(WHITESPACE.matcher(name.toLowerCase(Locale.ROOT))
				.replaceAll(""));
		return out;
	}

	/** JEI's short mod names: the first one and two letters of each part, "Create Aeronautics" gives ca and crae. */
	static List<String> shortModNames(String modName) {
		String[] parts = MOD_NAME_SEPARATOR.split(modName);
		if (parts.length <= 1)
			return List.of();
		return List.of(firstLetters(parts, 1), firstLetters(parts, 2));
	}

	private static String firstLetters(String[] parts, int count) {
		StringBuilder out = new StringBuilder();
		for (String part : parts)
			out.append(part, 0, Math.min(count, part.length()));
		return out.toString();
	}

	/** JEI's mod name for an id when the mod is not loaded: the id with a capital first letter. */
	static String fallbackModName(String modId) {
		return modId.isEmpty() ? modId : Character.toTitleCase(modId.charAt(0)) + modId.substring(1);
	}

	// --- Tooltip --------------------------------------------------------------------------------

	/**
	 * What {@code $} searches in, as JEI builds it: every word of the tooltip lines (the name line
	 * included), lowercase, without the item's name, its mod's name and id, and its id's path when those
	 * are whole words.
	 */
	static Set<String> tooltipWords(List<String> lines, String name, String modName, String modId, String path) {
		Set<String> words = words(lines);
		words.remove(lower(name));
		words.remove(modName.toLowerCase(Locale.ROOT));
		words.remove(modId);
		words.remove(path);
		return words;
	}

	/** Every word of the given texts, lowercase: JEI searches tooltips and creative tab names by word. */
	static Set<String> words(Collection<String> texts) {
		Set<String> words = new LinkedHashSet<>();
		for (String text : texts) {
			String trimmed = text.toLowerCase(Locale.ROOT)
				.trim();
			if (trimmed.isEmpty())
				continue;
			for (String word : WHITESPACE.split(trimmed))
				if (!word.isEmpty())
					words.add(word);
		}
		return words;
	}

	// --- Tags -----------------------------------------------------------------------------------

	/**
	 * What {@code #} searches in, as JEI builds it: the path of each tag, without its namespace
	 * ({@code c:ingots/iron} is searched as {@code ingots/iron}), item tags first, then the block's tags
	 * for a block item when JEI's {@code lookupBlockTagsEnabled} is on.
	 */
	static Set<String> tagSearchNames(Collection<String> itemTagIds, Collection<String> blockTagIds) {
		Set<String> out = new LinkedHashSet<>();
		for (String tag : itemTagIds)
			out.add(tagPath(tag));
		for (String tag : blockTagIds)
			out.add(tagPath(tag));
		return out;
	}

	private static String tagPath(String tagId) {
		return tagId.substring(tagId.indexOf(':') + 1);
	}

	static String lower(String text) {
		return text.toLowerCase(Locale.ROOT);
	}
}
