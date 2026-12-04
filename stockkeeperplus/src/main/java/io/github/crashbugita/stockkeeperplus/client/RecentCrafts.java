package io.github.crashbugita.stockkeeperplus.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.minecraft.world.item.ItemStack;

/**
 * Items recently sent to be crafted from the Stock Keeper (with JEI's recipe row), per Stock Ticker.
 * Requests that Factory Gauges send on their own never go through the screen, so they are not here.
 * <p>
 * An item stays for the time set in the config, or until it is ordered (taken out, or used as an
 * ingredient of the next craft). Kept in memory only: it is meant for the next few minutes.
 */
public final class RecentCrafts {
	private record Entry(ItemStack stack, long sentAt) {}

	/** Ticker key to entries, most recent first. */
	private static final Map<String, List<Entry>> BY_TICKER = new HashMap<>();

	private RecentCrafts() {}

	/** Records the results of the crafts just sent, and forgets the items just ordered. */
	public static void sent(String ticker, List<ItemStack> crafted, List<ItemStack> ordered) {
		List<Entry> entries = BY_TICKER.computeIfAbsent(ticker, t -> new ArrayList<>());
		for (ItemStack stack : ordered)
			entries.removeIf(entry -> ItemStack.isSameItemSameComponents(entry.stack, stack));
		long now = System.currentTimeMillis();
		for (ItemStack stack : crafted) {
			entries.removeIf(entry -> ItemStack.isSameItemSameComponents(entry.stack, stack));
			entries.add(0, new Entry(stack.copyWithCount(1), now));
		}
		if (entries.isEmpty())
			BY_TICKER.remove(ticker);
	}

	/** The recent crafts of a ticker, most recent first. */
	public static List<ItemStack> of(String ticker) {
		List<Entry> entries = BY_TICKER.get(ticker);
		if (entries == null)
			return List.of();
		List<ItemStack> stacks = new ArrayList<>(entries.size());
		for (Entry entry : entries)
			stacks.add(entry.stack);
		return stacks;
	}

	/** Drops entries older than the configured time. Returns true if any was dropped. */
	public static boolean expire(String ticker) {
		List<Entry> entries = BY_TICKER.get(ticker);
		if (entries == null)
			return false;
		long keepMs = ClientConfig.recentCraftsMinutes() * 60_000L;
		long now = System.currentTimeMillis();
		boolean changed = false;
		for (Iterator<Entry> it = entries.iterator(); it.hasNext();) {
			if (now - it.next().sentAt >= keepMs) {
				it.remove();
				changed = true;
			}
		}
		if (entries.isEmpty())
			BY_TICKER.remove(ticker);
		return changed;
	}
}
