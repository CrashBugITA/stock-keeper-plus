package io.github.crashbugita.stockkeeperplus.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import io.github.crashbugita.stockkeeperplus.StockKeeperPlus;
import io.github.crashbugita.stockkeeperplus.client.JeiSearchRules.Index;
import io.github.crashbugita.stockkeeperplus.client.JeiSearchRules.Mode;
import io.github.crashbugita.stockkeeperplus.client.JeiSearchRules.Token;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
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
 * (config/jei/client/default/jei-client.ini), with JEI's defaults when it is not there;</li>
 * <li>the extra mod and item names other mods register with JEI are searched too, when JEI is loaded.</li>
 * </ul>
 * Colour search ({@code ^}) is not supported: JEI computes item colours from their textures.
 */
final class JeiStyleSearch {
	private JeiStyleSearch() {}

	// --- JEI's settings -------------------------------------------------------------------------

	private static final Path JEI_CONFIG = FMLPaths.CONFIGDIR.get()
		.resolve("jei")
		.resolve("client")
		.resolve("default")
		.resolve("jei-client.ini");
	private static final Map<Index, Mode> MODES = new EnumMap<>(Index.class);
	private static boolean searchModIds = true;
	private static boolean searchModAliases = true;
	private static boolean searchShortModNames = false;
	private static boolean searchIngredientAliases = true;
	private static boolean searchAdvancedTooltips = false;
	private static boolean lookupBlockTags = true;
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
		searchModAliases = true;
		searchShortModNames = false;
		searchIngredientAliases = true;
		searchAdvancedTooltips = false;
		lookupBlockTags = true;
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
				switch (key) {
				case "searchModIds" -> searchModIds = Boolean.parseBoolean(value);
				case "searchModAliases" -> searchModAliases = Boolean.parseBoolean(value);
				case "searchShortModNames" -> searchShortModNames = Boolean.parseBoolean(value);
				case "searchIngredientAliases" -> searchIngredientAliases = Boolean.parseBoolean(value);
				case "searchAdvancedTooltips" -> searchAdvancedTooltips = Boolean.parseBoolean(value);
				case "lookupBlockTagsEnabled" -> lookupBlockTags = Boolean.parseBoolean(value);
				default -> {}
				}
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

	// --- Matching -------------------------------------------------------------------------------

	/** A filter for the given search text; null when the text is blank (everything matches). */
	@Nullable
	static Predicate<ItemStack> compile(String query) {
		if (query.isBlank())
			return null;
		loadJeiConfig();
		List<List<Token>> groups = JeiSearchRules.parse(query, JeiStyleSearch::mode);
		return stack -> {
			Strings strings = new Strings(stack);
			for (List<Token> group : groups) {
				if (group.isEmpty())
					continue;
				boolean all = true;
				for (Token token : group) {
					if (strings.matches(token) == token.negated()) {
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
		private final ResourceLocation id;
		@Nullable
		private List<String> names;
		private final Map<Index, Collection<String>> texts = new EnumMap<>(Index.class);

		Strings(ItemStack stack) {
			this.stack = stack;
			this.id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		}

		boolean matches(Token token) {
			if (token.index() != null)
				return contains(texts(token.index()), token.text());
			if (contains(names(), token.text()))
				return true;
			for (Index index : Index.values())
				if (mode(index) == Mode.ENABLED && contains(texts(index), token.text()))
					return true;
			return false;
		}

		private static boolean contains(Collection<String> texts, String text) {
			for (String candidate : texts)
				if (candidate.contains(text))
					return true;
			return false;
		}

		/** The name, then the extra names JEI plugins gave the item. */
		private List<String> names() {
			if (names == null) {
				names = new ArrayList<>();
				names.add(name());
				if (searchIngredientAliases)
					for (String alias : JeiData.ingredientAliases(stack))
						names.add(lower(alias));
			}
			return names;
		}

		private String name() {
			return lower(stack.getHoverName()
				.getString());
		}

		/** The mod JEI shows for the item, which may not be the one that registered it. */
		private String displayModId() {
			String creator = stack.getItem()
				.getCreatorModId(stack);
			return creator != null ? creator : id.getNamespace();
		}

		private Collection<String> texts(Index index) {
			return texts.computeIfAbsent(index, this::compute);
		}

		private Collection<String> compute(Index index) {
			List<String> out = new ArrayList<>();
			switch (index) {
			case MOD -> {
				return JeiSearchRules.modSearchNames(displayModId(), id.getNamespace(), JeiStyleSearch::modName,
					JeiData::modAliases, searchModIds, searchModAliases, searchShortModNames);
			}
			case TAG -> {
				List<String> itemTags = stack.getTags()
					.map(tag -> tag.location()
						.toString())
					.toList();
				List<String> blockTags = lookupBlockTags && stack.getItem() instanceof BlockItem block ? block.getBlock()
					.defaultBlockState()
					.getTags()
					.map(tag -> tag.location()
						.toString())
					.toList() : List.of();
				return JeiSearchRules.tagSearchNames(itemTags, blockTags);
			}
			case TOOLTIP -> {
				Set<String> cached = cachedTooltip(stack);
				if (cached != null)
					return cached;
				Minecraft mc = Minecraft.getInstance();
				TooltipFlag.Default flag = (searchAdvancedTooltips ? TooltipFlag.Default.ADVANCED : TooltipFlag.Default.NORMAL)
					.asCreative();
				List<String> lines = new ArrayList<>();
				for (Component line : stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, flag))
					lines.add(plain(line.getString()));
				String modId = displayModId();
				Set<String> words = JeiSearchRules.tooltipWords(lines, name(), modName(modId), modId, id.getPath());
				cacheTooltip(stack, words);
				return words;
			}
			case CREATIVE_TAB -> {
				List<String> tabs = new ArrayList<>();
				for (CreativeModeTab tab : CreativeModeTabs.allTabs())
					if (tab.shouldDisplay() && tab.getType() == CreativeModeTab.Type.CATEGORY && tab.contains(stack))
						tabs.add(plain(tab.getDisplayName()
							.getString()));
				return JeiSearchRules.words(tabs);
			}
			case ID -> out.add(lower(id.toString()));
			}
			return out;
		}
	}

	/** A mod's name as JEI shows it: its display name, or its id with a capital when it is not loaded. */
	private static String modName(String modId) {
		return ModList.get()
			.getModContainerById(modId)
			.map(mod -> mod.getModInfo()
				.getDisplayName())
			.map(JeiStyleSearch::plain)
			.orElseGet(() -> JeiSearchRules.fallbackModName(modId));
	}

	// Tooltips are the slow part, and the list is filtered again at every key and stock update.
	private record CachedTooltip(ItemStack stack, Set<String> words) {}

	private static final Map<Integer, List<CachedTooltip>> TOOLTIPS = new java.util.HashMap<>();
	private static int cachedTooltips;

	@Nullable
	private static Set<String> cachedTooltip(ItemStack stack) {
		List<CachedTooltip> bucket = TOOLTIPS.get(ItemStack.hashItemAndComponents(stack));
		if (bucket != null)
			for (CachedTooltip cached : bucket)
				if (ItemStack.isSameItemSameComponents(cached.stack, stack))
					return cached.words;
		return null;
	}

	private static void cacheTooltip(ItemStack stack, Set<String> words) {
		if (cachedTooltips > 4096) {
			TOOLTIPS.clear();
			cachedTooltips = 0;
		}
		TOOLTIPS.computeIfAbsent(ItemStack.hashItemAndComponents(stack), h -> new ArrayList<>())
			.add(new CachedTooltip(stack.copyWithCount(1), words));
		cachedTooltips++;
	}

	private static String plain(String text) {
		String plain = ChatFormatting.stripFormatting(text);
		return plain == null ? text : plain;
	}

	private static String lower(String text) {
		return plain(text).toLowerCase(Locale.ROOT);
	}
}
