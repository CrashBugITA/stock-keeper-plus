package io.github.crashbugita.stockkeeperplus.client;

import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestMenu;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Create only asks for the stock while its own screen ticks, so it goes stale as soon as a JEI recipe
 * opens on top. This keeps asking meanwhile: JEI checks its {@code +} button against that stock every
 * tick, so the button turns on as soon as the missing ingredients arrive.
 */
final class BackgroundStockRefresh {
	/** Same interval as StockKeeperRequestScreen.containerTick. */
	private static final int REFRESH_TICKS = 15;

	private BackgroundStockRefresh() {}

	static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.screen == null || mc.screen instanceof StockKeeperRequestScreen)
			return;
		// The menu stays open under JEI's screen, and is closed with the Stock Keeper.
		if (!(mc.player.containerMenu instanceof StockKeeperRequestMenu menu))
			return;
		StockTickerBlockEntity ticker = menu.contentHolder;
		if (ticker != null && !ticker.isRemoved() && ticker.getTicksSinceLastUpdate() > REFRESH_TICKS)
			ticker.refreshClientStockSnapshot();
	}
}
