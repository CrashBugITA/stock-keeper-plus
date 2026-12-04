package io.github.crashbugita.stockkeeperplus.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Client-side settings, stored in config/stockkeeperplus-client.toml.
 * Also editable in game from the Mods list (Config button). Changes apply the next time the
 * Stock Keeper screen is drawn; nothing needs a restart.
 */
public final class ClientConfig {
	public static final ModConfigSpec SPEC;

	public static final ModConfigSpec.EnumValue<SortMode> SORT_MODE;
	public static final ModConfigSpec.BooleanValue REMEMBER_ORDER;
	public static final ModConfigSpec.BooleanValue REMEMBER_SEARCH;
	public static final ModConfigSpec.BooleanValue CLEAR_SEARCH_ON_SEND;
	public static final ModConfigSpec.BooleanValue FAVORITES;
	public static final ModConfigSpec.BooleanValue JEI_SEARCH;
	public static final ModConfigSpec.IntValue RECENT_CRAFTS_MINUTES;
	public static final ModConfigSpec.BooleanValue RECENT_CRAFTS_IGNORE_SEARCH;
	public static final ModConfigSpec.BooleanValue COUNT_TOOLTIP;
	public static final ModConfigSpec.BooleanValue NUMPAD_ENTER_SENDS;
	public static final ModConfigSpec.BooleanValue DESTINATION_BUTTONS;
	public static final ModConfigSpec.BooleanValue DESTINATION_MENU;
	public static final ModConfigSpec.BooleanValue PICK_DESTINATION_SENDS;

	public static final ModConfigSpec.BooleanValue GAUGES_TAB;
	public static final ModConfigSpec.BooleanValue STORAGE_TAB;
	public static final ModConfigSpec.BooleanValue STORAGE_BAR;

	public static final ModConfigSpec.BooleanValue GAUGE_ANIMATIONS;

	static {
		ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

		builder.translation("stockkeeperplus.configuration.stockKeeper")
			.push("stockKeeper");
		SORT_MODE = builder
			.comment("How items are sorted inside each category of the Stock Keeper.",
				"Can also be changed with the sort button next to the search bar.")
			.translation("stockkeeperplus.configuration.sortMode")
			.defineEnum("sortMode", SortMode.QUANTITY_DESC);
		REMEMBER_ORDER = builder
			.comment("Keep the order (cart) when the screen closes, separately for every Stock Ticker.")
			.translation("stockkeeperplus.configuration.rememberOrder")
			.define("rememberOrder", true);
		REMEMBER_SEARCH = builder
			.comment("Keep the search text when the screen closes, separately for every Stock Ticker.")
			.translation("stockkeeperplus.configuration.rememberSearch")
			.define("rememberSearch", true);
		CLEAR_SEARCH_ON_SEND = builder
			.comment("Clear the search when an order is sent, so the next opening starts from the whole list.")
			.translation("stockkeeperplus.configuration.clearSearchOnSend")
			.define("clearSearchOnSend", true);
		JEI_SEARCH = builder
			.comment("Search like JEI: every word must match, in any order (\"mech a\" finds Mechanical Arm),",
				"| for alternatives, -word to exclude, quotes for phrases, @ mod, # tag, $ tooltip, % creative tab, & id.",
				"Follows JEI's own search settings. Off: Create's search, the whole text as one string.")
			.translation("stockkeeperplus.configuration.jeiSearch")
			.define("jeiSearch", true);
		FAVORITES = builder
			.comment("Alt + click pins items to a Favorites category at the top of the list.")
			.translation("stockkeeperplus.configuration.favorites")
			.define("favorites", true);
		RECENT_CRAFTS_MINUTES = builder
			.comment("Minutes that items sent to be crafted stay in a Recent crafts category at the top of the list.",
				"They also leave it when ordered. 0 turns the category off.")
			.translation("stockkeeperplus.configuration.recentCraftsMinutes")
			.defineInRange("recentCraftsMinutes", 5, 0, 120);
		RECENT_CRAFTS_IGNORE_SEARCH = builder
			.comment("Recent crafts are shown whatever the search. Off: only those that match it, like the other categories.")
			.translation("stockkeeperplus.configuration.recentCraftsIgnoreSearch")
			.define("recentCraftsIgnoreSearch", true);
		COUNT_TOOLTIP = builder
			.comment("Show the exact amount in stock and in the order in item tooltips.")
			.translation("stockkeeperplus.configuration.countTooltip")
			.define("countTooltip", true);
		NUMPAD_ENTER_SENDS = builder
			.comment("The numpad Enter key sends the order, like Shift + Enter.")
			.translation("stockkeeperplus.configuration.numpadEnterSends")
			.define("numpadEnterSends", true);
		DESTINATION_BUTTONS = builder
			.comment("Buttons with the 3 addresses this Stock Ticker sends to most, in place of the address box.",
				"A fourth button lists every saved destination and lets you type one by hand.")
			.translation("stockkeeperplus.configuration.destinationButtons")
			.define("destinationButtons", true);
		DESTINATION_MENU = builder
			.comment("The address box menu also lists the 3 addresses this Stock Ticker sends to most, on top,",
				"and the Frogports and Postboxes your client has loaded.")
			.translation("stockkeeperplus.configuration.destinationMenu")
			.define("destinationMenu", true);
		PICK_DESTINATION_SENDS = builder
			.comment("Clicking a destination (a button, or in the address box menu) sends the order there right away.")
			.translation("stockkeeperplus.configuration.pickDestinationSends")
			.define("pickDestinationSends", true);
		builder.pop();

		builder.translation("stockkeeperplus.configuration.tabs")
			.push("tabs");
		GAUGES_TAB = builder
			.comment("Show the Factory Gauges tab.")
			.translation("stockkeeperplus.configuration.gaugesTab")
			.define("gaugesTab", true);
		STORAGE_TAB = builder
			.comment("Show the Storage tab.")
			.translation("stockkeeperplus.configuration.storageTab")
			.define("storageTab", true);
		STORAGE_BAR = builder
			.comment("Show the storage fill bar under the order slots.")
			.translation("stockkeeperplus.configuration.storageBar")
			.define("storageBar", true);
		builder.pop();

		builder.translation("stockkeeperplus.configuration.gauges")
			.push("gauges");
		GAUGE_ANIMATIONS = builder
			.comment("Animate the gauge map: a flash when a gauge sends a request, moving arrows while it waits.")
			.translation("stockkeeperplus.configuration.gaugeAnimations")
			.define("animations", true);
		builder.pop();

		SPEC = builder.build();
	}

	private ClientConfig() {}

	private static boolean get(ModConfigSpec.BooleanValue value) {
		return !SPEC.isLoaded() || value.get();
	}

	public static SortMode sortMode() {
		return SPEC.isLoaded() ? SORT_MODE.get() : SortMode.QUANTITY_DESC;
	}

	public static void setSortMode(SortMode mode) {
		if (!SPEC.isLoaded())
			return;
		SORT_MODE.set(mode);
		SORT_MODE.save();
	}

	public static boolean rememberOrder() {
		return get(REMEMBER_ORDER);
	}

	public static boolean clearSearchOnSend() {
		return get(CLEAR_SEARCH_ON_SEND);
	}

	public static boolean rememberSearch() {
		return get(REMEMBER_SEARCH);
	}

	public static boolean jeiSearch() {
		return get(JEI_SEARCH);
	}

	public static boolean favorites() {
		return get(FAVORITES);
	}

	public static int recentCraftsMinutes() {
		return SPEC.isLoaded() ? RECENT_CRAFTS_MINUTES.get() : 5;
	}

	public static boolean recentCraftsIgnoreSearch() {
		return get(RECENT_CRAFTS_IGNORE_SEARCH);
	}

	public static boolean countTooltip() {
		return get(COUNT_TOOLTIP);
	}

	public static boolean numpadEnterSends() {
		return get(NUMPAD_ENTER_SENDS);
	}

	public static boolean destinationButtons() {
		return get(DESTINATION_BUTTONS);
	}

	public static boolean destinationMenu() {
		return get(DESTINATION_MENU);
	}

	public static boolean pickDestinationSends() {
		return get(PICK_DESTINATION_SENDS);
	}

	public static boolean gaugesTab() {
		return get(GAUGES_TAB);
	}

	public static boolean storageTab() {
		return get(STORAGE_TAB);
	}

	public static boolean storageBar() {
		return get(STORAGE_BAR);
	}

	public static boolean gaugeAnimations() {
		return get(GAUGE_ANIMATIONS);
	}
}
