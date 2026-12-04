package io.github.crashbugita.stockkeeperplus.client;

/**
 * Implemented by a Stock Keeper screen that can draw something over Create's item grid
 * (the Factory Gauges tab). While it does, Create must not treat the grid as hovered.
 */
public interface ItemGridCover {
	boolean stockkeeperplus$coversItemGrid();

	/** True when the screen filters the search results itself, after Create listed everything. */
	default boolean stockkeeperplus$filtersSearch() {
		return false;
	}

	/** True where something drawn on top (a popup) hides whatever Create has under it. */
	default boolean stockkeeperplus$hidesPoint(int x, int y) {
		return false;
	}
}
