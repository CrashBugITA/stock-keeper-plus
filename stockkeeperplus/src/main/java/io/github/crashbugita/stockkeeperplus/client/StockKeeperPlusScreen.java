package io.github.crashbugita.stockkeeperplus.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.trains.schedule.DestinationSuggestions;
import io.github.crashbugita.stockkeeperplus.mixin.AddressEditBoxAccessor;
import io.github.crashbugita.stockkeeperplus.mixin.DestinationSuggestionsAccessor;
import net.createmod.catnip.data.IntAttached;
import com.simibubi.create.content.logistics.stockTicker.CraftableBigItemStack;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestMenu;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import io.github.crashbugita.stockkeeperplus.StockKeeperPlus;
import io.github.crashbugita.stockkeeperplus.mixin.CategoryEntryAccessor;
import io.github.crashbugita.stockkeeperplus.mixin.StockKeeperRequestScreenAccessor;
import io.github.crashbugita.stockkeeperplus.mixin.StockTickerBlockEntityAccessor;

import net.createmod.catnip.data.Couple;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

/**
 * Drop-in replacement for Create's Stock Keeper request screen, opened by {@link ScreenSwapHandler}.
 * <p>
 * It extends {@link StockKeeperRequestScreen} so that everything which checks
 * {@code instanceof StockKeeperRequestScreen} keeps working: Create's JEI recipe transfer handler,
 * its JEI hovered-ingredient handler, and the stock response packets that go through
 * {@code menu.screenReference}.
 */
public class StockKeeperPlusScreen extends StockKeeperRequestScreen implements ItemGridCover {
	/** Entry whose tooltip is being rendered right now, or null. Only set during renderForeground. */
	@Nullable
	private BigItemStack tooltipEntry;
	private boolean tooltipEntryIsOrder;

	public StockKeeperPlusScreen(StockKeeperRequestMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
		Favorites.loadIfNeeded(registries());
		if (Favorites.isCollapsed())
			accessor().stockkeeperplus$getHiddenCategories()
				.add(FAVORITES_CATEGORY);
		restoreCart();
		destinationBar = new DestinationBar(this);
		gaugeTab = new GaugeTab(this);
		storageTab = new StorageTab(this);
		tab = lastTab;
		checkTabStillVisible();
	}

	// ---------------------------------------------------------------------------------------------
	// Cart kept between openings
	// ---------------------------------------------------------------------------------------------
	// Not used while programming a Redstone Requester / Table Cloth (the order is their configuration)
	// or in clipboard (schematic list) mode, where Create fills the order from the clipboard.
	// Create re-checks the restored amounts against the stock as soon as it arrives (revalidateOrders),
	// so items that ran out are reduced or dropped.

	private boolean usesSavedCart() {
		return !isSchematicListMode() && !accessor().stockkeeperplus$isEncodingRequester();
	}

	private void restoreCart() {
		if (!usesSavedCart() || !ClientConfig.rememberOrder())
			return;
		List<BigItemStack> saved = CartStore.load(menu.contentHolder.getLevel()
			.dimension(), menu.contentHolder.getBlockPos(), registries());
		// Create allows at most one row (9 different items) in the order.
		for (BigItemStack entry : saved)
			if (itemsToOrder.size() < COLUMNS)
				itemsToOrder.add(entry);
	}

	private void saveCart() {
		if (!usesSavedCart() || !ClientConfig.rememberOrder())
			return;
		CartStore.save(menu.contentHolder.getLevel()
			.dimension(), menu.contentHolder.getBlockPos(), itemsToOrder, registries());
	}

	// Search text kept between openings, like the cart. Create builds a new, empty search box every
	// time the screen is laid out (also when the window is resized), so the text is put back there.

	private boolean searchRestored;

	private void restoreSearch(@Nullable String previous) {
		if (previous != null) { // the window was resized: keep what was typed
			searchBox.setValue(previous);
			return;
		}
		if (searchRestored || !usesSavedCart() || !ClientConfig.rememberSearch())
			return;
		searchRestored = true;
		if (!searchBox.getValue()
			.isEmpty())
			return; // JEI search sync already filled it in
		String saved = CartStore.loadSearch(menu.contentHolder.getLevel()
			.dimension(), menu.contentHolder.getBlockPos());
		if (saved.isEmpty())
			return;
		searchBox.setValue(saved);
		refreshSearchNextTick = true;
		accessor().stockkeeperplus$syncJEI(false);
	}

	private void saveSearch() {
		if (!usesSavedCart() || !ClientConfig.rememberSearch())
			return;
		CartStore.saveSearch(menu.contentHolder.getLevel()
			.dimension(), menu.contentHolder.getBlockPos(), searchBox.getValue());
	}

	@Override
	protected void init() {
		String previousSearch = searchBox == null ? null : searchBox.getValue();
		super.init();
		restoreSearch(previousSearch);
		addDestinations();
		setUpDestinationBar();
		layoutSearchBox();
		// Keep JEI's side panels away from the tabs.
		int[] tabs = visibleTabs();
		if (tabs.length > 0)
			getExtraAreas().add(new Rect2i(tabX(), tabY(0), TAB_WIDTH, (tabs.length - 1) * TAB_SPACING + TAB_HEIGHT));
		if (tab == TAB_GAUGES)
			gaugeTab.refreshNow();
		refreshStorage();
		StockKeeperPlus.LOGGER.debug("Stock Keeper Plus screen initialised for ticker at {}",
			menu.contentHolder.getBlockPos());
	}

	private StockKeeperRequestScreenAccessor accessor() {
		return (StockKeeperRequestScreenAccessor) this;
	}

	// ---------------------------------------------------------------------------------------------
	// Sorting and the Favorites category
	// ---------------------------------------------------------------------------------------------
	// Create rebuilds displayedItems and categories (always as new lists) inside containerTick whenever
	// the stock or the search changes. Right after that we post-process them:
	//  1. sort the items of every category;
	//  2. put a "Favorites" category on top with the favorite items that pass the search (they also
	//     stay in their own category);
	//  3. recompute the header positions the same way Create does.
	// Everything Create does afterwards (drawing, hovering, clicking, collapsing, JEI) reads these
	// two lists in parallel, so the extra category behaves like a normal one.

	/** targetBECategory of the Favorites header. Never sent to the server (see removed()). */
	private static final int FAVORITES_CATEGORY = -2;
	/** targetBECategory of the Recent crafts header. Never sent to the server either. */
	private static final int RECENT_CRAFTS_CATEGORY = -3;

	@Nullable
	private List<List<BigItemStack>> lastProcessedItems;

	@Override
	protected void containerTick() {
		super.containerTick();
		checkTabStillVisible();
		tickDestinationBar();
		tickClearSearch();
		if (RecentCrafts.expire(tickerKey()))
			recentCraftsChanged = true;
		if (recentCraftsChanged) {
			recentCraftsChanged = false;
			rebuildList();
		} else if (displayedItems != lastProcessedItems)
			postProcessList();
		if (tab != TAB_STOCK) {
			// The search row scrolls with Create's item list; keep it in place under the other tabs.
			if (itemScroll.getChaseTarget() != 0)
				itemScroll.startWithValue(0);
		}
		if (tab == TAB_GAUGES)
			gaugeTab.tick();
		// The storage bar shows on every tab, so it reads the same server data as the Storage tab.
		if (tab == TAB_STORAGE || ClientConfig.storageBar())
			ServerLink.pollStorage(); // no-op unless the server has the mod
		if (--ticksUntilStorageUpdate <= 0)
			refreshStorage();
	}

	/** Asks Create to rebuild the list now (e.g. after a sort or favorite change), then post-processes it. */
	private void rebuildList() {
		accessor().stockkeeperplus$refreshSearchResults(false);
		postProcessList();
	}

	private void postProcessList() {
		SortMode mode = ClientConfig.sortMode();
		List<List<BigItemStack>> lists = new ArrayList<>(displayedItems.size() + 1);
		for (List<BigItemStack> category : displayedItems)
			lists.add(mode.sorted(category));
		boolean filtered = applySearch(lists);

		if (!isSchematicListMode()) {
			// Inserted bottom-up: Recent crafts ends up above Favorites.
			List<BigItemStack> favorites = collectFavorites(lists, mode);
			List<BigItemStack> recent = collectRecentCrafts(lists);
			boolean added = addTopCategory(lists, favorites, FAVORITES_CATEGORY, "stockkeeperplus.gui.favorites");
			added |= addTopCategory(lists, recent, RECENT_CRAFTS_CATEGORY, "stockkeeperplus.gui.recent_crafts");
			if (added || filtered)
				layoutCategories(lists);
		} else if (filtered) {
			layoutCategories(lists);
		}

		displayedItems = lists;
		lastProcessedItems = lists;
	}

	@Override
	public boolean stockkeeperplus$filtersSearch() {
		return ClientConfig.jeiSearch() && !isSchematicListMode();
	}

	/**
	 * The JEI-style search: Create listed every item (see the mixin), keep those that match. Like
	 * Create, the headers go away when only the last category ("Unsorted") has anything left.
	 * Returns true if the lists were filtered.
	 */
	private boolean applySearch(List<List<BigItemStack>> lists) {
		if (!stockkeeperplus$filtersSearch())
			return false;
		Predicate<ItemStack> filter = JeiStyleSearch.compile(searchBox.getValue());
		if (filter == null)
			return false;
		boolean otherThanLast = false;
		for (int i = 0; i < lists.size(); i++) {
			List<BigItemStack> kept = new ArrayList<>();
			for (BigItemStack entry : lists.get(i))
				if (filter.test(entry.stack))
					kept.add(entry);
			lists.set(i, kept);
			if (!kept.isEmpty() && i < lists.size() - 1)
				otherThanLast = true;
		}
		if (!otherThanLast)
			categories.clear();
		else if (categories.isEmpty())
			createMissingCategoryEntries(lists.size());
		return true;
	}

	private boolean addTopCategory(List<List<BigItemStack>> lists, List<BigItemStack> items, int target, String nameKey) {
		if (items.isEmpty())
			return false;
		if (categories.isEmpty())
			createMissingCategoryEntries(lists.size());
		lists.add(0, items);
		categories.add(0, new CategoryEntry(target, Component.translatable(nameKey)
			.getString(), 0));
		return true;
	}

	/**
	 * Items recently sent to be crafted that are in stock, most recent first. By default they ignore
	 * the search: the point is to watch them without searching for them again.
	 */
	private List<BigItemStack> collectRecentCrafts(List<List<BigItemStack>> searched) {
		if (ClientConfig.recentCraftsMinutes() <= 0 || !usesSavedCart())
			return List.of();
		List<ItemStack> recent = RecentCrafts.of(tickerKey());
		if (recent.isEmpty())
			return List.of();
		List<BigItemStack> pool = new ArrayList<>();
		if (ClientConfig.recentCraftsIgnoreSearch()) {
			InventorySummary stock = menu.contentHolder.getLastClientsideStockSnapshotAsSummary();
			if (stock != null)
				pool.addAll(stock.getStacks());
		} else {
			for (List<BigItemStack> category : searched)
				pool.addAll(category);
		}
		List<BigItemStack> found = new ArrayList<>();
		pendingCrafts.clear();
		for (ItemStack wanted : recent) {
			BigItemStack match = null;
			for (BigItemStack entry : pool)
				if (ItemStack.isSameItemSameComponents(entry.stack, wanted)) {
					match = entry;
					break;
				}
			if (match == null && showsPendingCraft(wanted)) {
				// Not in stock yet: shown at once, faded, until the crafted items arrive.
				match = new BigItemStack(wanted.copyWithCount(1), 0);
				pendingCrafts.add(match);
			}
			if (match != null)
				found.add(match);
		}
		return found;
	}

	/** Recent crafts not in stock yet, drawn faded (Create draws nothing for an entry with no items). */
	private final Set<BigItemStack> pendingCrafts = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

	private boolean showsPendingCraft(ItemStack stack) {
		if (ClientConfig.recentCraftsIgnoreSearch())
			return true;
		String search = searchBox.getValue();
		if (search.isBlank())
			return true;
		if (stockkeeperplus$filtersSearch()) {
			Predicate<ItemStack> filter = JeiStyleSearch.compile(search);
			return filter == null || filter.test(stack);
		}
		return stack.getHoverName()
			.getString()
			.toLowerCase(java.util.Locale.ROOT)
			.contains(search.toLowerCase(java.util.Locale.ROOT));
	}

	private boolean isPendingCraft(BigItemStack entry) {
		return pendingCrafts.contains(entry);
	}

	private boolean pendingCraftUnderMouse(double mouseX, double mouseY) {
		if (pendingCrafts.isEmpty())
			return false;
		Couple<Integer> hovered = accessor().stockkeeperplus$getHoveredSlot((int) mouseX, (int) mouseY);
		if (hovered == accessor().stockkeeperplus$getNoneHovered() || hovered.getFirst() < 0
			|| hovered.getFirst() >= displayedItems.size())
			return false;
		List<BigItemStack> category = displayedItems.get(hovered.getFirst());
		return hovered.getSecond() < category.size() && isPendingCraft(category.get(hovered.getSecond()));
	}

	private void renderPendingCrafts(GuiGraphics graphics, float scroll) {
		if (pendingCrafts.isEmpty() || tab != TAB_STOCK)
			return;
		int itemsX = accessor().stockkeeperplus$getItemsX();
		int itemsY = accessor().stockkeeperplus$getItemsY();
		int top = getGuiTop();
		for (int c = 0; c < displayedItems.size(); c++) {
			List<BigItemStack> category = displayedItems.get(c);
			CategoryEntryAccessor entry = categories.isEmpty() ? null : (CategoryEntryAccessor) categories.get(c);
			if (category.isEmpty() || entry != null && entry.stockkeeperplus$isHidden())
				continue;
			int categoryY = entry == null ? 0 : entry.stockkeeperplus$getY();
			for (int index = 0; index < category.size(); index++) {
				if (!isPendingCraft(category.get(index)))
					continue;
				// Same position and culling as Create's item loop.
				int pY = itemsY + categoryY + (entry == null ? 4 : ROW_HEIGHT) + (index / COLUMNS) * ROW_HEIGHT;
				float cullY = pY - scroll * ROW_HEIGHT;
				if (cullY < top || cullY > top + imageHeight - 72)
					continue;
				int x = itemsX + (index % COLUMNS) * 20 + 1;
				graphics.renderItem(category.get(index).stack, x, pY + 1);
				graphics.pose()
					.pushPose();
				graphics.pose()
					.translate(0, 0, 200); // over the item: fade it into the panel
				graphics.fill(x, pY + 1, x + 16, pY + 17, PENDING_FADE);
				graphics.pose()
					.popPose();
			}
		}
	}

	private static final int PENDING_FADE = 0x998C5D4B;

	private String tickerKey() {
		BlockPos pos = menu.contentHolder.getBlockPos();
		return menu.contentHolder.getLevel()
			.dimension()
			.location() + "@" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
	}

	/**
	 * Called by the mixin right before Create sends an order: remembers the results of the crafts
	 * in it, and forgets the items it takes out.
	 */
	public void stockkeeperplus$onOrderSent() {
		if (!usesSavedCart())
			return;
		CartStore.recordAddressUse(menu.contentHolder.getLevel()
			.dimension(), menu.contentHolder.getBlockPos(), addressBox.getValue()
				.trim());
		destinationsChanged = true;
		if (ClientConfig.clearSearchOnSend())
			clearSearchAfterSend = true;
		if (ClientConfig.recentCraftsMinutes() <= 0)
			return;
		List<ItemStack> crafted = new ArrayList<>();
		for (CraftableBigItemStack recipe : recipesToOrder)
			if (recipe.count > 0)
				crafted.add(recipe.stack);
		List<ItemStack> ordered = new ArrayList<>();
		for (BigItemStack entry : itemsToOrder)
			ordered.add(entry.stack);
		RecentCrafts.sent(tickerKey(), crafted, ordered);
		recentCraftsChanged = true;
	}

	private boolean recentCraftsChanged;
	/** Set when an order goes out; the search is cleared on the next tick, after Create is done sending. */
	private boolean clearSearchAfterSend;

	private void tickClearSearch() {
		if (!clearSearchAfterSend)
			return;
		clearSearchAfterSend = false;
		if (searchBox.getValue()
			.isEmpty())
			return;
		searchBox.setValue("");
		refreshSearchNextTick = true;
		accessor().stockkeeperplus$syncJEI(false);
	}

	// ---------------------------------------------------------------------------------------------
	// Destinations in the address box menu
	// ---------------------------------------------------------------------------------------------
	// Create's address box already opens a menu with the addresses written on clipboards. Add the
	// most used addresses of this ticker on top, and the loaded Frogports and Postboxes below.
	// Create sorts the menu by priority (lower first) and filters it by what is typed.

	private static final int MOST_USED_PRIORITY = -100;
	private static final int PORT_PRIORITY = 2;

	private void addDestinations() {
		if (!ClientConfig.destinationMenu() || !usesSavedCart())
			return;
		DestinationSuggestions suggestions = ((AddressEditBoxAccessor) addressBox).stockkeeperplus$getDestinationSuggestions();
		if (suggestions == null)
			return;
		List<IntAttached<String>> menu = ((DestinationSuggestionsAccessor) suggestions).stockkeeperplus$getDestinations();
		for (String port : Destinations.loadedPorts())
			if (menu.stream()
				.noneMatch(entry -> entry.getValue()
					.equals(port)))
				menu.add(IntAttached.with(PORT_PRIORITY, port));
		List<String> mostUsed = Destinations.mostUsed(CartStore.loadAddressUses(this.menu.contentHolder.getLevel()
			.dimension(), this.menu.contentHolder.getBlockPos()));
		for (int i = 0; i < mostUsed.size(); i++) {
			String address = mostUsed.get(i);
			menu.removeIf(entry -> entry.getValue()
				.equals(address));
			menu.add(IntAttached.with(MOST_USED_PRIORITY + i, address));
		}
	}

	private boolean destinationMenuOpen() {
		if (!addressBox.isFocused())
			return false;
		DestinationSuggestions suggestions = ((AddressEditBoxAccessor) addressBox).stockkeeperplus$getDestinationSuggestions();
		return suggestions != null && suggestions.isVisible();
	}

	/** A destination was picked from the menu with the mouse: send the order there right away. */
	private void sendAfterMenuPick() {
		if (!ClientConfig.pickDestinationSends() || !usesSavedCart() || itemsToOrder.isEmpty())
			return;
		addressBox.setFocused(false);
		accessor().stockkeeperplus$sendIt();
	}

	// Destination buttons on Create's address label (see DestinationBar). Create's text box stays the
	// place where the address lives; it is only hidden while the buttons are shown.

	private final DestinationBar destinationBar;
	private boolean destinationsChanged;
	/** The address before typing started, put back if the box is left empty. */
	private String addressBeforeTyping = "";

	private boolean usesDestinationBar() {
		return ClientConfig.destinationButtons() && usesSavedCart();
	}

	private void setUpDestinationBar() {
		if (!usesDestinationBar()) {
			addressBox.setVisible(true);
			return;
		}
		destinationBar.refresh(CartStore.loadAddressUses(menu.contentHolder.getLevel()
			.dimension(), menu.contentHolder.getBlockPos()));
		addressBox.setVisible(destinationBar.isTyping());
	}

	String address() {
		return addressBox.getValue()
			.trim();
	}

	/** A destination button or list row was clicked. */
	void destinationPicked(String address) {
		addressBox.setValue(address);
		playUiSound(SoundEvents.UI_BUTTON_CLICK.value(), 1, 1);
		if (ClientConfig.pickDestinationSends() && !itemsToOrder.isEmpty())
			accessor().stockkeeperplus$sendIt();
		destinationsChanged = true;
	}

	/** Shows Create's address box, empty so its menu lists everything, to type an address. */
	void startTypingAddress() {
		addressBeforeTyping = addressBox.getValue();
		addressBox.setValue("");
		addressBox.setVisible(true);
		setFocused(addressBox);
		addressBox.setFocused(true);
	}

	/** Back to the buttons once the address box is left. */
	private void tickDestinationBar() {
		if (!usesDestinationBar())
			return;
		if (destinationBar.isTyping() && destinationBar.hasButtons() && !addressBox.isFocused()) {
			if (addressBox.getValue()
				.isBlank())
				addressBox.setValue(addressBeforeTyping);
			destinationsChanged = true;
			destinationBar.stopTyping();
		}
		if (destinationsChanged) {
			destinationsChanged = false;
			setUpDestinationBar();
		}
	}

	@Override
	public boolean stockkeeperplus$hidesPoint(int x, int y) {
		return usesDestinationBar() && destinationBar.isOverList(x, y);
	}

	private static List<BigItemStack> collectFavorites(List<List<BigItemStack>> lists, SortMode mode) {
		if (Favorites.isEmpty() || !ClientConfig.favorites())
			return List.of();
		List<BigItemStack> favorites = new ArrayList<>();
		for (List<BigItemStack> category : lists)
			for (BigItemStack entry : category)
				if (Favorites.isFavorite(entry.stack))
					favorites.add(entry);
		return mode.sorted(favorites);
	}

	/**
	 * Create drops all headers when only "Unsorted" has items. With a Favorites header on top the
	 * other headers are needed again, so rebuild them the way Create names them.
	 */
	private void createMissingCategoryEntries(int count) {
		List<ItemStack> filters = ((StockTickerBlockEntityAccessor) menu.contentHolder).stockkeeperplus$getCategories();
		for (int i = 0; i < count; i++) {
			boolean unsorted = i == count - 1;
			String name;
			if (unsorted)
				name = Component.translatable("create.gui.stock_keeper.unsorted_category")
					.getString();
			else if (i < filters.size() && !filters.get(i)
				.isEmpty())
				name = filters.get(i)
					.getHoverName()
					.getString();
			else
				name = "";
			categories.add(new CategoryEntry(unsorted ? -1 : i, name, 0));
		}
	}

	/** Same header layout as Create's refreshSearchResults. */
	private void layoutCategories(List<List<BigItemStack>> lists) {
		Set<Integer> hidden = accessor().stockkeeperplus$getHiddenCategories();
		int y = 0;
		for (int i = 0; i < lists.size() && i < categories.size(); i++) {
			CategoryEntryAccessor entry = (CategoryEntryAccessor) categories.get(i);
			entry.stockkeeperplus$setHidden(hidden.contains(entry.stockkeeperplus$getTargetBECategory()));
			entry.stockkeeperplus$setY(y);
			List<BigItemStack> items = lists.get(i);
			if (items.isEmpty())
				continue;
			y += ROW_HEIGHT;
			if (!entry.stockkeeperplus$isHidden())
				y += Mth.ceil(items.size() / (float) COLUMNS) * ROW_HEIGHT;
		}
	}

	private boolean toggleFavoriteUnderMouse(double mouseX, double mouseY) {
		Couple<Integer> hovered = accessor().stockkeeperplus$getHoveredSlot((int) mouseX, (int) mouseY);
		if (hovered == accessor().stockkeeperplus$getNoneHovered() || hovered.getFirst() < 0)
			return false;
		List<BigItemStack> category = displayedItems.get(hovered.getFirst());
		if (hovered.getSecond() >= category.size())
			return false;
		boolean nowFavorite = Favorites.toggle(category.get(hovered.getSecond()).stack, registries());
		rebuildList();
		playUiSound(SoundEvents.ITEM_FRAME_ROTATE_ITEM, 1f, nowFavorite ? 1.5f : 0.675f);
		return true;
	}

	HolderLookup.Provider registries() {
		return menu.player.level()
			.registryAccess();
	}

	@Override
	public void removed() {
		// Remember the Favorites collapse state locally and keep our fake index out of the list
		// of hidden categories that Create sends to the server.
		Set<Integer> hidden = accessor().stockkeeperplus$getHiddenCategories();
		Favorites.setCollapsed(hidden.remove(FAVORITES_CATEGORY), registries());
		hidden.remove(RECENT_CRAFTS_CATEGORY);
		saveCart();
		if (clearSearchAfterSend) // sent and closed within the same tick
			searchBox.setValue("");
		saveSearch();
		GaugeTracker.save(registries());
		StorageTracker.save();
		lastTab = tab;
		super.removed();
	}

	private void renderFavoriteStars(GuiGraphics graphics, float scroll) {
		if (Favorites.isEmpty() || !ClientConfig.favorites())
			return;
		int itemsX = accessor().stockkeeperplus$getItemsX();
		int itemsY = accessor().stockkeeperplus$getItemsY();
		int top = getGuiTop();
		graphics.pose()
			.pushPose();
		graphics.pose()
			.translate(0, 0, 250); // above the item icons and their count numbers
		for (int c = 0; c < displayedItems.size(); c++) {
			List<BigItemStack> category = displayedItems.get(c);
			CategoryEntryAccessor entry = categories.isEmpty() ? null : (CategoryEntryAccessor) categories.get(c);
			if (category.isEmpty() || entry != null && entry.stockkeeperplus$isHidden())
				continue;
			int categoryY = entry == null ? 0 : entry.stockkeeperplus$getY();
			for (int index = 0; index < category.size(); index++) {
				// Same position and culling as Create's item loop.
				int pY = itemsY + categoryY + (entry == null ? 4 : ROW_HEIGHT) + (index / COLUMNS) * ROW_HEIGHT;
				float cullY = pY - scroll * ROW_HEIGHT;
				if (cullY < top)
					continue;
				if (cullY > top + imageHeight - 72)
					break;
				if (Favorites.isFavorite(category.get(index).stack))
					graphics.blit(BUTTONS, itemsX + (index % COLUMNS) * 20 + STAR_OFFSET, pY + STAR_OFFSET, STAR_U,
						STAR_V, STAR_SIZE, STAR_SIZE, BUTTONS_TEXTURE_WIDTH, BUTTONS_TEXTURE_HEIGHT);
			}
		}
		graphics.pose()
			.popPose();
	}

	// Sort button: same 15x16 style and row as Create's search-sync button, placed after the dot to
	// the right of the search bar. That spot belongs to the network lock when the player is an admin;
	// in that case the search bar is drawn 17 px shorter so both buttons fit:
	//   [sync] • [search          ] • [sort] [lock]
	// Like Create's buttons in this row, it scrolls with the item list and only works at the top.

	private static final ResourceLocation BUTTONS =
		ResourceLocation.fromNamespaceAndPath(StockKeeperPlus.MOD_ID, "textures/gui/buttons.png");
	private static final ResourceLocation CREATE_STOCK_KEEPER =
		ResourceLocation.fromNamespaceAndPath("create", "textures/gui/stock_keeper.png");
	private static final int BUTTONS_TEXTURE_WIDTH = 64;
	private static final int BUTTONS_TEXTURE_HEIGHT = 64;
	private static final int STAR_U = 0;
	private static final int STAR_V = 16;
	private static final int STAR_SIZE = 5;
	/** The star sits just inside the slot's top-left corner. */
	private static final int STAR_OFFSET = 1;
	private static final int BUTTON_WIDTH = 15;
	private static final int BUTTON_HEIGHT = 16;

	/** How much shorter the search bar gets when the lock button is shown. */
	private static final int SEARCH_BAR_SHRINK = BUTTON_WIDTH + 2;
	/** Create's search text field is 100 px wide. */
	private static final int SEARCH_BOX_WIDTH = 100;

	// Coordinates in Create's stock_keeper.png. The header is drawn at guiLeft - 15, so a texture
	// column t lands on screen at guiLeft - 15 + t; rows map 1:1 onto guiTop + row.
	private static final int TEX_OFFSET_X = -15;
	private static final int TEX_ROW_TOP = 17; // search bar rows 17..34
	private static final int TEX_ROWS = 18;
	private static final int TEX_BAR_END_FROM = 186; // last 8 columns of the bar, its right edge at 191
	private static final int TEX_BAR_END_WIDTH = 8;
	private static final int TEX_DOT_FROM = 194; // the dot right of the bar, 4 px wide
	private static final int TEX_DOT_WIDTH = 4;
	private static final int TEX_PLAIN_COLUMN = 198; // a plain wood column between dot and lock
	private static final int TEX_PATCH_FROM = 175; // first column that moves when the bar shrinks
	private static final int TEX_PATCH_TO = 200;
	private static final int TEX_LOCK_X = 201; // Create's lock button (lockX = guiLeft + 186)

	private boolean isAdmin() {
		return accessor().stockkeeperplus$isAdmin();
	}

	private int sortButtonX() {
		int texX = isAdmin() ? TEX_LOCK_X - SEARCH_BAR_SHRINK : TEX_LOCK_X;
		return getGuiLeft() + TEX_OFFSET_X + texX;
	}

	/** Same row as Create's sync and lock buttons (besideSearchButtonY = guiTop + 18). */
	private int sortButtonY() {
		return getGuiTop() + 18;
	}

	private void layoutSearchBox() {
		searchBox.setWidth(isAdmin() ? SEARCH_BOX_WIDTH - SEARCH_BAR_SHRINK + 3 : SEARCH_BOX_WIDTH);
	}

	/** Same hit test Create uses for its sync and lock buttons. */
	private boolean isSortButtonHovered(double mouseX, double mouseY) {
		int x = sortButtonX();
		int y = sortButtonY();
		return mouseX > x && mouseX <= x + BUTTON_WIDTH && mouseY > y && mouseY <= y + BUTTON_HEIGHT - 1;
	}

	/** Draws the shortened search bar end, the sort button and the stars inside Create's scrolling item window. */
	private void renderSearchRow(GuiGraphics graphics, float scroll) {
		int x = getGuiLeft();
		int y = getGuiTop();
		// Same scissor and scroll offset Create uses for its search bar and buttons.
		graphics.enableScissor(x + 16, y + 17, x + 215, y + imageHeight - 80);
		graphics.pose()
			.pushPose();
		graphics.pose()
			.translate(0, -scroll * ROW_HEIGHT, 0);

		if (isAdmin())
			renderShortSearchBarEnd(graphics, x, y);
		renderPendingCrafts(graphics, scroll);
		renderFavoriteStars(graphics, scroll);

		if (tab == TAB_STOCK) { // sorting only applies to the item list
			int u = ClientConfig.sortMode()
				.ordinal() * 16;
			graphics.blit(BUTTONS, sortButtonX(), sortButtonY(), u, 0, BUTTON_WIDTH, BUTTON_HEIGHT,
				BUTTONS_TEXTURE_WIDTH, BUTTONS_TEXTURE_HEIGHT);
		}

		graphics.pose()
			.popPose();
		graphics.disableScissor();
	}

	private void renderShortSearchBarEnd(GuiGraphics graphics, int x, int y) {
		int screenY = y + TEX_ROW_TOP;
		// 1. Cover the old bar end and dot with plain wood.
		for (int t = TEX_PATCH_FROM; t <= TEX_PATCH_TO; t++)
			blitCreate(graphics, x + TEX_OFFSET_X + t, screenY, TEX_PLAIN_COLUMN, 1);
		// 2. Redraw the bar's right end and the dot, shifted left.
		blitCreate(graphics, x + TEX_OFFSET_X + TEX_BAR_END_FROM - SEARCH_BAR_SHRINK, screenY, TEX_BAR_END_FROM,
			TEX_BAR_END_WIDTH);
		blitCreate(graphics, x + TEX_OFFSET_X + TEX_DOT_FROM - SEARCH_BAR_SHRINK, screenY, TEX_DOT_FROM, TEX_DOT_WIDTH);
	}

	private void blitCreate(GuiGraphics graphics, int screenX, int screenY, int texX, int width) {
		graphics.blit(CREATE_STOCK_KEEPER, screenX, screenY, texX, TEX_ROW_TOP, width, TEX_ROWS, 256, 256);
	}

	private void renderSortTooltip(GuiGraphics graphics, int mouseX, int mouseY, float scroll) {
		// Create shows its own button tooltips while the scroll is below 1 row.
		if (scroll >= 1 || !isSortButtonHovered(mouseX, mouseY))
			return;
		SortMode mode = ClientConfig.sortMode();
		graphics.renderComponentTooltip(font, List.of(
			Component.translatable("stockkeeperplus.sort.title", Component.translatable(mode.translationKey())),
			Component.translatable("stockkeeperplus.sort.hint")
				.withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC)),
			mouseX, mouseY);
	}

	private boolean clickSortButton(double mouseX, double mouseY, int button) {
		if (itemScroll.getChaseTarget() != 0 || !isSortButtonHovered(mouseX, mouseY))
			return false;
		boolean back = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
		if (!back && button != GLFW.GLFW_MOUSE_BUTTON_LEFT)
			return false;
		SortMode current = ClientConfig.sortMode();
		ClientConfig.setSortMode(back ? current.previous() : current.next());
		rebuildList();
		playUiSound(SoundEvents.UI_BUTTON_CLICK.value(), 1, 1);
		return true;
	}

	// ---------------------------------------------------------------------------------------------
	// Exact counts in tooltips
	// ---------------------------------------------------------------------------------------------

	@Override
	protected void renderForeground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
		if (usesDestinationBar())
			destinationBar.render(graphics, font, mouseX, mouseY);
		findTooltipEntry(mouseX, mouseY);
		try {
			super.renderForeground(graphics, mouseX, mouseY, partialTicks);
		} finally {
			tooltipEntry = null;
		}
		// The destination list lies over the storage bar and the order row: it comes first.
		if (usesDestinationBar()) {
			Component destination = destinationBar.tooltip(font, mouseX, mouseY);
			if (destination != null) {
				graphics.renderTooltip(font, destination, mouseX, mouseY);
				return;
			}
			if (destinationBar.isOverList(mouseX, mouseY))
				return;
		}
		if (renderTabTooltip(graphics, mouseX, mouseY))
			return;
		if (renderShelfBarTooltip(graphics, mouseX, mouseY))
			return;
		if (tab != TAB_STOCK && isOverRecipeRow(mouseX, mouseY))
			return; // Create already drew the recipe's tooltip
		if (tab == TAB_GAUGES) {
			gaugeTab.renderTooltip(graphics, mouseX, mouseY);
			return;
		}
		if (tab == TAB_STORAGE) {
			storageTab.renderTooltip(graphics, mouseX, mouseY);
			return;
		}
		renderCategoryButtonTooltip(graphics, mouseX, mouseY, partialTicks);
		renderSortTooltip(graphics, mouseX, mouseY, itemScroll.getValue(partialTicks));
	}

	private void findTooltipEntry(int mouseX, int mouseY) {
		tooltipEntry = null;
		Couple<Integer> hovered = accessor().stockkeeperplus$getHoveredSlot(mouseX, mouseY);
		if (hovered == accessor().stockkeeperplus$getNoneHovered())
			return;

		int category = hovered.getFirst();
		int slot = hovered.getSecond();
		if (category == -1) {
			if (slot >= 0 && slot < itemsToOrder.size()) {
				tooltipEntry = itemsToOrder.get(slot);
				tooltipEntryIsOrder = true;
			}
		} else if (category >= 0 && category < displayedItems.size()) {
			List<BigItemStack> items = displayedItems.get(category);
			if (slot >= 0 && slot < items.size()) {
				tooltipEntry = items.get(slot);
				tooltipEntryIsOrder = false;
			}
		}
		// category == -2 is the recipe (blueprint) row: Create already shows its own tooltip there.
	}

	/** Called from {@link TooltipHandler} while Create renders the tooltip of a hovered entry. */
	void appendCountTooltip(ItemStack stack, List<Component> lines) {
		BigItemStack entry = tooltipEntry;
		// Create passes entry.stack itself to renderTooltip, so identity tells us it is our entry.
		if (entry == null || entry.stack != stack || lines.isEmpty() || !ClientConfig.countTooltip())
			return;

		int maxStack = stack.getMaxStackSize();
		long inStock = tooltipEntryIsOrder
			? menu.contentHolder.getLastClientsideStockSnapshotAsSummary()
				.getCountOf(stack)
			: entry.count;
		long inCart = tooltipEntryIsOrder ? entry.count : countInCart(stack);

		int insertAt = 1; // right below the item name
		lines.add(insertAt++, countLine("stockkeeperplus.tooltip.in_stock", inStock, maxStack));
		if (inCart > 0)
			lines.add(insertAt, countLine("stockkeeperplus.tooltip.in_cart", inCart, maxStack));
	}

	private long countInCart(ItemStack stack) {
		for (BigItemStack ordered : itemsToOrder)
			if (ItemStack.isSameItemSameComponents(ordered.stack, stack))
				return ordered.count;
		return 0;
	}

	private static Component countLine(String key, long count, int maxStack) {
		Component value = Component.literal(CountFormat.exactWithStacks(count, maxStack))
			.withStyle(ChatFormatting.WHITE);
		return Component.translatable(key, value)
			.withStyle(ChatFormatting.GRAY);
	}

	// ---------------------------------------------------------------------------------------------
	// Keyboard shortcuts
	// ---------------------------------------------------------------------------------------------

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE && usesDestinationBar() && destinationBar.closeList())
			return true;
		// While a group name is being typed in the Storage tab, keys belong to that field.
		if (tab == TAB_STORAGE && storageTab.keyPressed(keyCode, scanCode, modifiers))
			return true;
		// Numpad Enter alone sends the order (Create only reacts to Shift+Enter, which a numpad Enter
		// does not give on every keyboard).
		if (keyCode == GLFW.GLFW_KEY_KP_ENTER && ClientConfig.numpadEnterSends()) {
			accessor().stockkeeperplus$sendIt();
			return true;
		}
		if (KeyBindings.matches(KeyBindings.FOCUS_SEARCH, keyCode, scanCode)) {
			focusSearch();
			return true;
		}

		// Inside a text box Ctrl+Delete deletes a word, so leave it to the text box there.
		if (!searchBox.isFocused() && !addressBox.isFocused()
			&& KeyBindings.matches(KeyBindings.CLEAR_CART, keyCode, scanCode)) {
			clearCart();
			return true;
		}

		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	private void focusSearch() {
		setTab(TAB_STOCK);
		addressBox.setFocused(false);
		searchBox.setFocused(true);
		searchBox.moveCursorToEnd(false);
		searchBox.setHighlightPos(0); // select everything so typing replaces the old search
		accessor().stockkeeperplus$setIgnoreTextInput(true); // swallow a stray 'f' character
	}

	private void clearCart() {
		if (itemsToOrder.isEmpty() && recipesToOrder.isEmpty())
			return;
		itemsToOrder.clear();
		recipesToOrder.clear();
		accessor().stockkeeperplus$updateCraftableAmounts();
		// Same sounds Create plays when an item is removed from the order.
		playUiSound(SoundEvents.WOOL_STEP, 0.75f, 1.8f);
		playUiSound(SoundEvents.BAMBOO_WOOD_STEP, 0.75f, 1.8f);
	}

	// ---------------------------------------------------------------------------------------------
	// Collapse all / expand all categories
	// ---------------------------------------------------------------------------------------------
	// Two small buttons on the right side of the first category header. Like Create's own header
	// buttons (JEI sync, lock), they scroll together with the item list.

	private static final int ROW_HEIGHT = 20; // Create's rowHeight
	private static final int COLUMNS = 9; // Create's cols
	/** Two 8px triangles drawn 3px apart, to read as "all". */
	private static final int DOUBLE_ICON_WIDTH = 11;
	private static final int ICON_HEIGHT = 8;
	private static final int BUTTON_GAP = 3;
	private static final int BUTTON_PADDING = 1;

	private enum CategoryButton {
		COLLAPSE_ALL, EXPAND_ALL
	}

	@Override
	protected void renderBg(GuiGraphics graphics, float partialTicks, int mouseX, int mouseY) {
		if (this == minecraft.screen)
			renderTabs(graphics); // behind the window, so its left edge overlaps the tabs
		if (tab != TAB_STOCK) {
			// The other tabs cover the item grid, so Create must not draw it: item decorations from
			// other mods (drawn far in front) would show through the cover. The recipe row is drawn
			// once, on top, below. Same number of categories, all empty, so Create's loops stay valid.
			List<CraftableBigItemStack> recipes = recipesToOrder;
			List<List<BigItemStack>> items = displayedItems;
			List<List<BigItemStack>> empty = new ArrayList<>(items.size());
			for (int i = 0; i < items.size(); i++)
				empty.add(new ArrayList<>());
			recipesToOrder = new ArrayList<>();
			displayedItems = empty;
			try {
				super.renderBg(graphics, partialTicks, mouseX, mouseY);
			} finally {
				recipesToOrder = recipes;
				displayedItems = items;
			}
		} else
			super.renderBg(graphics, partialTicks, mouseX, mouseY);
		if (this != minecraft.screen)
			return; // same guard as Create: nothing is drawn during the Ponder fade-out
		float scroll = itemScroll.getValue(partialTicks);
		renderCategoryButtons(graphics, mouseX, mouseY, scroll);
		renderSearchRow(graphics, scroll);
		renderShelfBar(graphics);
		if (tab == TAB_GAUGES)
			gaugeTab.render(graphics, mouseX, mouseY);
		else if (tab == TAB_STORAGE)
			storageTab.render(graphics, mouseX, mouseY, partialTicks);
		if (tab != TAB_STOCK)
			renderRecipeRow(graphics, mouseX, mouseY);
	}

	/** True over an entry of the JEI recipe row, which works on every tab. */
	boolean isOverRecipeRow(double mouseX, double mouseY) {
		return accessor().stockkeeperplus$getHoveredSlot((int) mouseX, (int) mouseY)
			.getFirst() == -2;
	}

	/**
	 * Create draws the JEI recipe row (a blueprint above the order row) with the item grid, so the
	 * covering tabs hide it. Draw it again on top, the same way Create does.
	 */
	private void renderRecipeRow(GuiGraphics graphics, int mouseX, int mouseY) {
		if (recipesToOrder.isEmpty())
			return;
		StockKeeperRequestScreenAccessor screen = accessor();
		int colWidth = 20;
		int jeiX = getGuiLeft() + (screen.stockkeeperplus$getWindowWidth() - colWidth * recipesToOrder.size()) / 2 + 1;
		int jeiY = screen.stockkeeperplus$getOrderY() - 31;
		Couple<Integer> hovered = screen.stockkeeperplus$getHoveredSlot(mouseX, mouseY);
		// The covering tab is drawn with depth that would hide parts of the row: start from a clean
		// depth buffer so the row always ends up on top, as in the Stock tab.
		graphics.flush();
		RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
		PoseStack ms = graphics.pose();
		ms.pushPose();
		ms.translate(jeiX, jeiY, 200); // same depth as Create
		int xoffset = -3;
		AllGuiTextures.STOCK_KEEPER_REQUEST_BLUEPRINT_LEFT.render(graphics, xoffset, -3);
		xoffset += 10;
		for (int i = 0; i <= (recipesToOrder.size() - 1) * 5; i++) {
			AllGuiTextures.STOCK_KEEPER_REQUEST_BLUEPRINT_MIDDLE.render(graphics, xoffset, -3);
			xoffset += 4;
		}
		AllGuiTextures.STOCK_KEEPER_REQUEST_BLUEPRINT_RIGHT.render(graphics, xoffset, -3);
		for (int index = 0; index < recipesToOrder.size(); index++) {
			boolean isHovered = hovered.getFirst() == -2 && hovered.getSecond() == index;
			ms.pushPose();
			ms.translate(index * colWidth, 0, 0);
			screen.stockkeeperplus$renderItemEntry(graphics, 1, recipesToOrder.get(index), isHovered, true);
			ms.popPose();
		}
		ms.popPose();
	}

	/**
	 * Screen Y of the first visible category header icon at the given scroll, or null if there are no
	 * categories or the header is scrolled out of the item window.
	 */
	@Nullable
	private Integer firstCategoryHeaderY(float scroll) {
		if (categories.isEmpty())
			return null;
		for (int i = 0; i < displayedItems.size() && i < categories.size(); i++) {
			if (displayedItems.get(i)
				.isEmpty())
				continue;
			CategoryEntryAccessor entry = (CategoryEntryAccessor) categories.get(i);
			// Create draws the header icon at itemsY + categoryY + 6, shifted up by the scroll.
			int y = Math.round(accessor().stockkeeperplus$getItemsY() + entry.stockkeeperplus$getY() + 6
				- scroll * ROW_HEIGHT);
			// Same item window as Create's scissor: from guiTop + 17 to guiTop + windowHeight - 80.
			if (y < getGuiTop() + 17 || y + ICON_HEIGHT > getGuiTop() + imageHeight - 80)
				return null;
			return y;
		}
		return null;
	}

	private int categoryButtonX(CategoryButton button) {
		int right = accessor().stockkeeperplus$getItemsX() + COLUMNS * 20 - 3;
		int expandX = right - DOUBLE_ICON_WIDTH;
		return button == CategoryButton.EXPAND_ALL ? expandX : expandX - BUTTON_GAP - DOUBLE_ICON_WIDTH;
	}

	@Nullable
	private CategoryButton categoryButtonAt(double mouseX, double mouseY, float scroll) {
		Integer y = firstCategoryHeaderY(scroll);
		if (y == null)
			return null;
		if (mouseY < y - BUTTON_PADDING || mouseY >= y + ICON_HEIGHT + BUTTON_PADDING)
			return null;
		for (CategoryButton button : CategoryButton.values()) {
			int x = categoryButtonX(button);
			if (mouseX >= x - BUTTON_PADDING && mouseX < x + DOUBLE_ICON_WIDTH + BUTTON_PADDING)
				return button;
		}
		return null;
	}

	private void renderCategoryButtons(GuiGraphics graphics, int mouseX, int mouseY, float scroll) {
		Integer y = firstCategoryHeaderY(scroll);
		if (y == null)
			return;
		CategoryButton hovered = categoryButtonAt(mouseX, mouseY, scroll);
		for (CategoryButton button : CategoryButton.values()) {
			int x = categoryButtonX(button);
			if (button == hovered)
				graphics.fill(x - BUTTON_PADDING, y - BUTTON_PADDING, x + DOUBLE_ICON_WIDTH + BUTTON_PADDING,
					y + ICON_HEIGHT + BUTTON_PADDING, 0x40FFFFFF);
			AllGuiTextures icon = button == CategoryButton.COLLAPSE_ALL ? AllGuiTextures.STOCK_KEEPER_CATEGORY_HIDDEN
				: AllGuiTextures.STOCK_KEEPER_CATEGORY_SHOWN;
			icon.render(graphics, x, y);
			icon.render(graphics, x + DOUBLE_ICON_WIDTH - 8, y);
		}
	}

	private void renderCategoryButtonTooltip(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
		CategoryButton hovered = categoryButtonAt(mouseX, mouseY, itemScroll.getValue(partialTicks));
		if (hovered == null)
			return;
		String key = hovered == CategoryButton.COLLAPSE_ALL ? "stockkeeperplus.gui.collapse_all"
			: "stockkeeperplus.gui.expand_all";
		graphics.renderComponentTooltip(font, List.of(Component.translatable(key)), mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (usesDestinationBar() && destinationBar.mouseClicked(mouseX, mouseY, button))
			return true;
		// The address menu opens over the other tabs too, so it gets the click first.
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && destinationMenuOpen()) {
			String before = addressBox.getValue();
			if (addressBox.mouseClicked(mouseX, mouseY, button)) {
				if (!addressBox.getValue()
					.equals(before) && !addressBox.isMouseOver(mouseX, mouseY))
					sendAfterMenuPick();
				return true;
			}
		}
		return clickWindow(mouseX, mouseY, button);
	}

	private boolean clickWindow(double mouseX, double mouseY, int button) {
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && clickTab(mouseX, mouseY))
			return true;
		// The search filters the item list, so clicking it from another tab goes back to the list.
		if (tab != TAB_STOCK && searchBox.isMouseOver(mouseX, mouseY))
			setTab(TAB_STOCK);
		if (tab == TAB_STOCK && pendingCraftUnderMouse(mouseX, mouseY))
			return true; // nothing to order yet
		if (tab != TAB_STOCK && isOverRecipeRow(mouseX, mouseY))
			return super.mouseClicked(mouseX, mouseY, button);
		if (tab == TAB_GAUGES) {
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && gaugeTab.mouseClicked(mouseX, mouseY))
				return true;
			if (gaugeTab.isOverPanel(mouseX, mouseY))
				return true; // nothing of the hidden item grid may react
			return super.mouseClicked(mouseX, mouseY, button);
		}
		if (tab == TAB_STORAGE) {
			if (storageTab.mouseClicked(mouseX, mouseY, button))
				return true;
			return super.mouseClicked(mouseX, mouseY, button);
		}
		if (clickSortButton(mouseX, mouseY, button))
			return true;
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && hasAltDown() && ClientConfig.favorites()
			&& toggleFavoriteUnderMouse(mouseX, mouseY))
			return true;
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && itemScroll.settled()) {
			CategoryButton clicked = categoryButtonAt(mouseX, mouseY, itemScroll.getChaseTarget());
			if (clicked != null) {
				setAllCategoriesCollapsed(clicked == CategoryButton.COLLAPSE_ALL);
				return true;
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	private void setAllCategoriesCollapsed(boolean collapse) {
		Set<Integer> hidden = accessor().stockkeeperplus$getHiddenCategories();
		if (collapse) {
			for (CategoryEntry entry : categories)
				hidden.add(((CategoryEntryAccessor) entry).stockkeeperplus$getTargetBECategory());
		} else {
			hidden.clear();
		}
		// Create rebuilds the category list (and saves the hidden set when the screen closes).
		refreshSearchNextTick = true;
		moveToTopNextTick = false;
		// Same sounds Create plays when a single category is collapsed / expanded.
		playUiSound(SoundEvents.ITEM_FRAME_ROTATE_ITEM, 1f, collapse ? 1.5f : 0.675f);
	}

	// ---------------------------------------------------------------------------------------------
	// Side tabs: Stock | Factory Gauges | Storage
	// ---------------------------------------------------------------------------------------------
	// Pixel-art tabs sticking out of the window's left edge, below the title banner. The window is
	// drawn over their right end, so they look attached to it. The last used tab is remembered while
	// the game runs.

	private static final int TAB_STOCK = 0;
	private static final int TAB_GAUGES = 1;
	private static final int TAB_STORAGE = 2;
	private static final String[] TAB_NAMES = { "stockkeeperplus.tab.stock", "stockkeeperplus.tab.gauges",
		"stockkeeperplus.tab.storage" };

	private static final int TAB_WIDTH = 24;
	private static final int TAB_HEIGHT = 22;
	private static final int TAB_SPACING = 24;
	private static final int TAB_V = 32;
	private static final int TAB_INACTIVE_U = 0;
	private static final int TAB_ACTIVE_U = 24;

	private static int lastTab = TAB_STOCK;

	private final GaugeTab gaugeTab;
	private final StorageTab storageTab;
	private int tab;

	private int tabX() {
		return getGuiLeft() - 14;
	}

	/** Top of the tab drawn in the given place (0 = first). */
	private int tabY(int place) {
		return getGuiTop() + 22 + place * TAB_SPACING;
	}

	/** The tabs turned on in the config, top to bottom; none at all when only the Stock tab is left. */
	private static int[] visibleTabs() {
		boolean gauges = ClientConfig.gaugesTab();
		boolean storage = ClientConfig.storageTab();
		if (!gauges && !storage)
			return new int[0];
		if (!gauges)
			return new int[] { TAB_STOCK, TAB_STORAGE };
		if (!storage)
			return new int[] { TAB_STOCK, TAB_GAUGES };
		return new int[] { TAB_STOCK, TAB_GAUGES, TAB_STORAGE };
	}

	/** Goes back to the Stock tab if the open tab was turned off in the config. */
	private void checkTabStillVisible() {
		if (tab == TAB_STOCK)
			return;
		for (int visible : visibleTabs())
			if (visible == tab)
				return;
		tab = TAB_STOCK;
	}

	private static ItemStack tabIcon(int index) {
		return switch (index) {
			case TAB_GAUGES -> AllBlocks.FACTORY_GAUGE.asStack();
			case TAB_STORAGE -> AllBlocks.ITEM_VAULT.asStack();
			default -> AllBlocks.STOCK_TICKER.asStack();
		};
	}

	/** Index of the tab under the mouse, or -1. */
	private int tabAt(double mouseX, double mouseY) {
		// The rightmost column is hidden under the window's edge.
		if (mouseX < tabX() || mouseX >= tabX() + TAB_WIDTH - 1)
			return -1;
		int[] tabs = visibleTabs();
		for (int place = 0; place < tabs.length; place++)
			if (mouseY >= tabY(place) && mouseY < tabY(place) + TAB_HEIGHT)
				return tabs[place];
		return -1;
	}

	private void renderTabs(GuiGraphics graphics) {
		int[] tabs = visibleTabs();
		for (int place = 0; place < tabs.length; place++) {
			int i = tabs[place];
			graphics.blit(BUTTONS, tabX(), tabY(place), i == tab ? TAB_ACTIVE_U : TAB_INACTIVE_U, TAB_V, TAB_WIDTH,
				TAB_HEIGHT, BUTTONS_TEXTURE_WIDTH, BUTTONS_TEXTURE_HEIGHT);
			graphics.renderItem(tabIcon(i), tabX() + 4, tabY(place) + 3);
		}
	}

	private boolean renderTabTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
		int hovered = tabAt(mouseX, mouseY);
		if (hovered < 0)
			return false;
		graphics.renderComponentTooltip(font, List.of(Component.translatable(TAB_NAMES[hovered])), mouseX, mouseY);
		return true;
	}

	private boolean clickTab(double mouseX, double mouseY) {
		int clicked = tabAt(mouseX, mouseY);
		if (clicked < 0)
			return false;
		setTab(clicked);
		return true;
	}

	private void setTab(int newTab) {
		if (tab == newTab)
			return;
		tab = newTab;
		if (tab != TAB_STOCK)
			itemScroll.startWithValue(0);
		if (tab == TAB_GAUGES)
			gaugeTab.refreshNow();
		if (tab == TAB_STORAGE)
			refreshStorage();
		playUiSound(SoundEvents.UI_BUTTON_CLICK.value(), 1, 1);
	}

	@Override
	public boolean stockkeeperplus$coversItemGrid() {
		return tab != TAB_STOCK;
	}

	// ---------------------------------------------------------------------------------------------
	// Storage fill level: bar on the order shelf, and the Storage tab
	// ---------------------------------------------------------------------------------------------
	// The bar is cut into the lip of the shelf below the order slots (rows 109..113 of Create's
	// footer texture, columns 42..211), so it looks like part of the furniture.

	private static final int STORAGE_UPDATE_TICKS = 20;
	private static final int SHELF_BAR_TEX_X = 42;
	private static final int SHELF_BAR_TEX_ROW = 109;
	private static final int SHELF_BAR_WIDTH = 170;
	private static final int SHELF_BAR_HEIGHT = 5;
	private static final int FOOTER_TEX_V = 80; // Create's footer starts at row 80 of stock_keeper.png

	private List<StorageTracker.Entry> storageEntries = List.of();
	private StorageTracker.Summary storageSummary = StorageTracker.summarize(null, List.of());
	private int ticksUntilStorageUpdate;

	private void refreshStorage() {
		ticksUntilStorageUpdate = STORAGE_UPDATE_TICKS;
		UUID network = tickerNetwork();
		storageEntries = network == null ? List.of() : StorageTracker.update(network);
		storageSummary = StorageTracker.summarize(menu.contentHolder.getLastClientsideStockSnapshotAsSummary(),
			storageEntries);
	}

	List<StorageTracker.Entry> storageEntries() {
		return storageEntries;
	}

	StorageTracker.Summary storageSummary() {
		return storageSummary;
	}

	private int shelfBarX() {
		return getGuiLeft() - 15 + SHELF_BAR_TEX_X; // the footer is drawn at guiLeft - 15
	}

	private int shelfBarY() {
		int footerTop = getGuiTop() + imageHeight - 80;
		return footerTop + SHELF_BAR_TEX_ROW - FOOTER_TEX_V;
	}

	private void renderShelfBar(GuiGraphics graphics) {
		if (!ClientConfig.storageBar())
			return;
		FillBar.render(graphics, shelfBarX(), shelfBarY(), SHELF_BAR_WIDTH, SHELF_BAR_HEIGHT, storageSummary.slotFill());
	}

	private boolean renderShelfBarTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
		if (!ClientConfig.storageBar() || mouseX < shelfBarX() || mouseX >= shelfBarX() + SHELF_BAR_WIDTH || mouseY < shelfBarY() - 1
			|| mouseY >= shelfBarY() + SHELF_BAR_HEIGHT + 1)
			return false;
		graphics.renderComponentTooltip(font, StorageTab.summaryTooltip(storageSummary), mouseX, mouseY);
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (tab == TAB_STOCK && pendingCraftUnderMouse(mouseX, mouseY))
			return true;
		if (usesDestinationBar() && destinationBar.mouseScrolled(mouseX, mouseY, scrollY))
			return true;
		if (tab != TAB_STOCK && isOverRecipeRow(mouseX, mouseY))
			return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
		if (tab == TAB_STORAGE && storageTab.mouseScrolled(mouseX, mouseY, scrollY))
			return true;
		if (tab != TAB_STOCK) {
			if (tab == TAB_GAUGES && gaugeTab.mouseScrolled(mouseX, mouseY, scrollY))
				return true;
			// Outside the gauge list only the order row and the address box react to the wheel.
			Couple<Integer> hovered = accessor().stockkeeperplus$getHoveredSlot((int) mouseX, (int) mouseY);
			if (hovered == accessor().stockkeeperplus$getNoneHovered())
				return addressBox.mouseScrolled(mouseX, mouseY, scrollX, scrollY) || true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	// --- Called by GaugeTab ---------------------------------------------------------------------

	String searchText() {
		return searchBox.getValue();
	}

	@Nullable
	UUID tickerNetwork() {
		return menu.contentHolder.behaviour == null ? null : menu.contentHolder.behaviour.freqId;
	}

	int windowWidth() {
		return imageWidth;
	}

	int windowHeight() {
		return imageHeight;
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (tab == TAB_GAUGES && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && gaugeTab.mouseDragged(mouseX, mouseY))
			return true;
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && gaugeTab.mouseReleased())
			return true;
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean charTyped(char codePoint, int modifiers) {
		if (tab == TAB_STORAGE && storageTab.charTyped(codePoint, modifiers))
			return true;
		return super.charTyped(codePoint, modifiers);
	}
}
