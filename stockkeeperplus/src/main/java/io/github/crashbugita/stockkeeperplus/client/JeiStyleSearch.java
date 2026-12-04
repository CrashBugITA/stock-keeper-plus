package io.github.crashbugita.stockkeeperplus.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import io.github.crashbugita.stockkeeperplus.StockKeeperPlus;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Search with JEI's syntax, so the Stock Keeper finds what JEI's search bar finds for the same text.
 * <ul>
 * <li>words separated by spaces must all match, in any order: {@code mech a} finds Mechanical Arm;</li>
 * <li>{@code |} separates alternatives, {@code -word} excludes, {@code "two words"} keeps a phrase
 * together, {@code \} escapes the next character;</li>
 * <li>{@code @} mod, {@code #} tag, {@code $} tooltip, {@code %} creative tab, {@code &} item id;</li>
 * <li>which of these need their prefix, are searched without it, or are off follows JEI's own config
 * (config/jei/client/default/jei-client.ini), with JEI's defaults when it is not there.</li>
 * </ul>
 * Colour search ({@code ^}) is not supported: JEI computes item colours from their textures.
 */
final class JeiStyleSearch {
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
	private record Token(@Nullable Index index, String text, boolean negated) {}

	private JeiStyleSearch() {}

	// --- JEI's settings -------------------------------------------------------------------------

	private static final Path JEI_CONFIG = FMLPaths.CONFIGDIR.get()
		.resolve("jei")
		.resolve("client")
		.resolve("default")
		.resolve("jei-client.ini");
	private static final Map<Index, Mode> MODES = new EnumMap<>(Index.class);
	private static boolean searchModIds = true;
	private static boolean searchAdvancedTooltips = false;
	private static long configModified = Long.MIN_VALUE;

	/** Reads JEI's search settings again when its config file changed. */
	private static void loadJeiConfig() {
		long modified;
		try {
			modified = Files.exists(JEI_CONFIG) ? Files.getLastModifiedTime(JEI_CONFIG)
				.toMillis() : -1;
		} catch (IOException e) {
			modified = -1;
		}
		if (modified == configModified)
			return;
		configModified = modified;
		for (Index index : Index.values())
			MODES.put(index, index.defaultMode);
		searchModIds = true;
		searchAdvancedTooltips = false;
		if (modified < 0)
			return;
		try {
			for (String line : Files.readAllLines(JEI_CONFIG, StandardCharsets.UTF_8)) {
				int equals = line.indexOf('=');
				if (equals < 0 || line.trim()
					.startsWith("#"))
					continue;
				String key = line.substring(0, equals)
					.trim();
				String value = line.substring(equals + 1)
					.trim();
				for (Index index : Index.values())
					if (index.configKey.equals(key))
						MODES.put(index, parseMode(value, index.defaultMode));
				if (key.equals("searchModIds"))
					searchModIds = Boolean.parseBoolean(value);
				if (key.equals("searchAdvancedTooltips"))
					searchAdvancedTooltips = Boolean.parseBoolean(value);
			}
		} catch (IOException e) {
			StockKeeperPlus.LOGGER.warn("Could not read JEI's search settings from {}", JEI_CONFIG, e);
		}
	}

	private static Mode parseMode(String value, Mode fallback) {
		try {
			return Mode.valueOf(value.toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return fallback;
		}
	}

	private static Mode mode(Index index) {
		return MODES.getOrDefault(index, index.defaultMode);
	}

	// --- Parsing --------------------------------------------------------------------------------

	/** Same rules as JEI's SearchTokenizer: alternatives (split by |), each a list of words. */
	private static List<List<Token>> parse(String query) {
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
					add(group, word, negated);
					quoted = false;
					negated = false;
				} else if (!word.isEmpty() && !isPrefix(word)) {
					add(group, word, negated);
					negated = false;
				} else {
					quoted = true;
				}
			} else if (!quoted && Character.isWhitespace(c)) {
				add(group, word, negated);
				negated = false;
			} else if (!quoted && c == '|') {
				add(group, word, negated);
				negated = false;
				groups.add(group);
				group = new ArrayList<>();
			} else if (!quoted && word.isEmpty() && c == '-') {
				negated = true;
			} else {
				word.append(c);
			}
		}
		add(group, word, negated);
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

	private static void add(List<Token> group, StringBuilder word, boolean negated) {
		String text = word.toString()
			.trim();
		word.setLength(0);
		if (text.isEmpty())
			return;
		Index index = null;
		for (Index candidate : Index.values()) {
			if (text.charAt(0) == candidate.prefix && mode(candidate) != Mode.DISABLED) {
				index = candidate;
				text = text.substring(1);
				break;
			}
		}
		group.add(new Token(index, lower(text), negated));
	}

	// --- Matching -------------------------------------------------------------------------------

	/** A filter for the given search text; null when the text is blank (everything matches). */
	@Nullable
	static Predicate<ItemStack> compile(String query) {
		if (query.isBlank())
			return null;
		loadJeiConfig();
		List<List<Token>> groups = parse(query);
		return stack -> {
			Strings strings = new Strings(stack);
			for (List<Token> group : groups) {
				if (group.isEmpty())
					continue;
				boolean all = true;
				for (Token token : group) {
					if (strings.matches(token) == token.negated) {
						all = false;
						break;
					}
				}
				if (all)
					return true;
			}
			return groups.stream()
				.allMatch(List::isEmpty);
		};
	}

	/** The texts of one item, worked out only when a word needs them. */
	private static final class Strings {
		private final ItemStack stack;
		@Nullable
		private String name;
		private final Map<Index, List<String>> texts = new EnumMap<>(Index.class);

		Strings(ItemStack stack) {
			this.stack = stack;
		}

		boolean matches(Token token) {
			if (token.index != null)
				return contains(texts(token.index), token.text);
			if (name().contains(token.text))
				return true;
			for (Index index : Index.values())
				if (mode(index) == Mode.ENABLED && contains(texts(index), token.text))
					return true;
			return false;
		}

		private static boolean contains(List<String> texts, String text) {
			for (String candidate : texts)
				if (candidate.contains(text))
					return true;
			return false;
		}

		private String name() {
			if (name == null)
				name = lower(stack.getHoverName()
					.getString());
			return name;
		}

		private List<String> texts(Index index) {
			return texts.computeIfAbsent(index, this::compute);
		}

		private List<String> compute(Index index) {
			List<String> out = new ArrayList<>();
			ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
			switch (index) {
			case MOD -> {
				String modId = id.getNamespace();
				ModList.get()
					.getModContainerById(modId)
					.ifPresent(mod -> out.add(lower(mod.getModInfo()
						.getDisplayName())));
				if (searchModIds || out.isEmpty())
					out.add(lower(modId));
			}
			case TAG -> stack.getTags()
				.forEach(tag -> out.add(lower(tag.location()
					.toString())));
			case TOOLTIP -> {
				List<String> cached = cachedTooltip(stack);
				if (cached != null)
					return cached;
				Minecraft mc = Minecraft.getInstance();
				TooltipFlag flag = searchAdvancedTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL;
				List<Component> lines = stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, flag);
				// The first line is the name, which is searched on its own.
				for (int i = 1; i < lines.size(); i++)
					out.add(lower(lines.get(i)
						.getString()));
				cacheTooltip(stack, out);
			}
			case CREATIVE_TAB -> {
				for (CreativeModeTab tab : CreativeModeTabs.allTabs())
					if (tab.getType() == CreativeModeTab.Type.CATEGORY && tab.contains(stack))
						out.add(lower(tab.getDisplayName()
							.getString()));
			}
			case ID -> out.add(lower(id.toString()));
			}
			return out;
		}
	}

	// Tooltips are the slow part, and the list is filtered again at every key and stock update.
	private record CachedTooltip(ItemStack stack, List<String> lines) {}

	private static final Map<Integer, List<CachedTooltip>> TOOLTIPS = new java.util.HashMap<>();
	private static int cachedTooltips;

	@Nullable
	private static List<String> cachedTooltip(ItemStack stack) {
		List<CachedTooltip> bucket = TOOLTIPS.get(ItemStack.hashItemAndComponents(stack));
		if (bucket != null)
			for (CachedTooltip cached : bucket)
				if (ItemStack.isSameItemSameComponents(cached.stack, stack))
					return cached.lines;
		return null;
	}

	private static void cacheTooltip(ItemStack stack, List<String> lines) {
		if (cachedTooltips > 4096) {
			TOOLTIPS.clear();
			cachedTooltips = 0;
		}
		TOOLTIPS.computeIfAbsent(ItemStack.hashItemAndComponents(stack), h -> new ArrayList<>())
			.add(new CachedTooltip(stack.copyWithCount(1), lines));
		cachedTooltips++;
	}

	private static String lower(String text) {
		String plain = ChatFormatting.stripFormatting(text);
		return (plain == null ? text : plain).toLowerCase(Locale.ROOT);
	}
}
