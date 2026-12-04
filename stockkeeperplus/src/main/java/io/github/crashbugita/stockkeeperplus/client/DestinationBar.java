package io.github.crashbugita.stockkeeperplus.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * Destination buttons on Create's address label, in place of its text box.
 * <p>
 * The paper label is split into three sections, like tickets along tear lines: each one holds an
 * address this Stock Ticker sends to most. A small fourth section opens a list of every saved
 * destination (all addresses ever sent to from here, then the loaded Frogports and Postboxes), whose
 * last row switches back to Create's text box to type an address by hand. Clicking a destination
 * sends the order there (or only selects it while the order is empty).
 */
final class DestinationBar {
	// Create's footer (stock_keeper.png from row 80) is drawn at guiLeft - 15, ending at the bottom of
	// the window. Its address label has a black outline on rows 119 and 136 and on column 155; the
	// paper between columns 37 and 154 is free (the punched hole is left of it).
	private static final int TEX_X = -15;
	private static final int TEX_BOTTOM_ROW = 160;
	private static final int PAPER_LEFT = 37;
	private static final int PAPER_RIGHT = 155; // exclusive
	private static final int PAPER_TOP = 121;
	private static final int PAPER_BOTTOM = 135; // exclusive
	private static final int TEXT_ROW = 124; // where Create's text box writes
	private static final int MORE_WIDTH = 10;
	private static final int BUTTONS = Destinations.TOP;

	private static final int ROW_HEIGHT = 12;
	private static final int MAX_ROWS = 8;

	// Colours of Create's label.
	private static final int OUTLINE = 0xFF000000;
	private static final int PAPER = 0xFFF8F8EC;
	private static final int PAPER_SHADE = 0xFFCDBCA8;
	private static final int PAPER_PRESSED = 0xFFE6CBA6;
	private static final int PAPER_HOVER = 0xFFF2E4CC;
	private static final int PENCIL_WOOD = 0xFFE0B27A;
	private static final int PENCIL_ERASER = 0xFFD98A8A;
	private static final int TEAR_LINE = 0xFFB59370;
	private static final int TEXT = 0xFF714A40; // Create's address text colour
	private static final int TEXT_PRESSED = 0xFF3E2812;

	private final StockKeeperPlusScreen screen;

	private List<String> buttons = List.of();
	private List<String> saved = List.of();
	private boolean listOpen;
	private int listScroll;
	/** True while Create's text box is shown, to type an address. */
	private boolean typing;

	DestinationBar(StockKeeperPlusScreen screen) {
		this.screen = screen;
	}

	/** Reloads the destinations; called when the screen is laid out and after every order. */
	void refresh(Map<String, Integer> uses) {
		List<String> mostUsed = Destinations.mostUsed(uses);
		buttons = new ArrayList<>(mostUsed);
		// The current address always has a section, in place of the last one if needed.
		String current = screen.address();
		if (!current.isBlank() && !buttons.contains(current)) {
			if (buttons.size() >= BUTTONS)
				buttons.remove(BUTTONS - 1);
			buttons.add(current);
		}

		Set<String> all = new LinkedHashSet<>(Destinations.byUse(uses));
		all.addAll(Destinations.loadedPorts());
		saved = new ArrayList<>(all);
		listScroll = Mth.clamp(listScroll, 0, Math.max(0, saved.size() + 1 - MAX_ROWS));
		if (buttons.isEmpty())
			typing = true; // nothing to show yet: type the first address
	}

	boolean hasButtons() {
		return !buttons.isEmpty();
	}

	boolean isTyping() {
		return typing;
	}

	void stopTyping() {
		if (!buttons.isEmpty())
			typing = false;
	}

	// --- Layout ---------------------------------------------------------------------------------

	private int x(int column) {
		return screen.getGuiLeft() + TEX_X + column;
	}

	private int y(int row) {
		return screen.getGuiTop() + screen.windowHeight() + row - TEX_BOTTOM_ROW;
	}

	/** Width of one address section, without the tear line after it. */
	private int sectionWidth() {
		return (PAPER_RIGHT - PAPER_LEFT - MORE_WIDTH - BUTTONS) / BUTTONS;
	}

	private int sectionX(int index) {
		return x(PAPER_LEFT) + index * (sectionWidth() + 1);
	}

	/** The tear line before section index (index = BUTTONS is the one before the list button). */
	private int tearX(int index) {
		return sectionX(index) - 1;
	}

	private int moreX() {
		return x(PAPER_RIGHT) - MORE_WIDTH;
	}

	private int paperTop() {
		return y(PAPER_TOP);
	}

	private int paperHeight() {
		return PAPER_BOTTOM - PAPER_TOP;
	}

	private boolean inside(double mx, double my, int left, int top, int width, int height) {
		return mx >= left && mx < left + width && my >= top && my < top + height;
	}

	private int sectionAt(double mx, double my) {
		for (int i = 0; i < buttons.size(); i++)
			if (inside(mx, my, sectionX(i), paperTop(), sectionWidth(), paperHeight()))
				return i;
		return -1;
	}

	private boolean overMore(double mx, double my) {
		return inside(mx, my, moreX(), paperTop(), MORE_WIDTH, paperHeight());
	}

	private int listRows() {
		return Math.min(MAX_ROWS, saved.size() + 1);
	}

	private int listLeft() {
		return x(PAPER_LEFT - 2);
	}

	private int listRight() {
		return x(PAPER_RIGHT + 1);
	}

	/** The list sits on the label's top outline, so the two read as one piece of paper. */
	private int listBottom() {
		return y(PAPER_TOP - 1);
	}

	private int listTop() {
		return listBottom() - listRows() * ROW_HEIGHT - 3;
	}

	boolean isOverList(double mx, double my) {
		return listOpen && mx >= listLeft() && mx < listRight() && my >= listTop() && my < listBottom();
	}

	/** Row of the list under the mouse: an index into saved, saved.size() for "type", or -1. */
	private int listRowAt(double mx, double my) {
		if (!isOverList(mx, my) || my < listTop() + 2)
			return -1;
		int row = (int) ((my - listTop() - 2) / ROW_HEIGHT);
		if (row >= listRows())
			return -1;
		return row + listScroll;
	}

	// --- Drawing --------------------------------------------------------------------------------

	void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
		if (typing && !listOpen)
			return;
		graphics.pose()
			.pushPose();
		graphics.pose()
			.translate(0, 0, 350); // above the items of the order row and the grid
		if (!typing)
			renderSections(graphics, font, mouseX, mouseY);
		if (listOpen)
			renderList(graphics, font, mouseX, mouseY);
		graphics.pose()
			.popPose();
	}

	private void renderSections(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
		String current = screen.address();
		int hovered = listOpen ? -1 : sectionAt(mouseX, mouseY);
		for (int i = 0; i < BUTTONS; i++) {
			if (i > 0)
				drawTearLine(graphics, tearX(i));
			if (i >= buttons.size())
				continue;
			String address = buttons.get(i);
			boolean pressed = address.equals(current);
			drawSection(graphics, sectionX(i), sectionWidth(), pressed, i == hovered);
			String text = fit(font, address, sectionWidth() - 3);
			int textX = sectionX(i) + (sectionWidth() - font.width(text) + 1) / 2;
			graphics.drawString(font, text, textX, y(TEXT_ROW) + (pressed ? 1 : 0), pressed ? TEXT_PRESSED : TEXT,
				false);
		}

		drawTearLine(graphics, moreX() - 1);
		boolean moreActive = listOpen || overMore(mouseX, mouseY);
		drawSection(graphics, moreX(), MORE_WIDTH, listOpen, moreActive && !listOpen);
		// A small triangle pointing up, where the list opens.
		int cx = moreX() + MORE_WIDTH / 2 - 1;
		int cy = y(TEXT_ROW) + 2 + (listOpen ? 1 : 0);
		for (int row = 0; row < 3; row++)
			graphics.fill(cx - row, cy + row, cx + row + 1, cy + row + 1, listOpen ? TEXT_PRESSED : TEXT);
	}

	/**
	 * The paper of one section. Create's label has a shade line under its top edge and two above its
	 * bottom edge: a pressed section shades the top, a hovered one lights up.
	 */
	private void drawSection(GuiGraphics graphics, int left, int width, boolean pressed, boolean hovered) {
		int top = paperTop();
		if (pressed) {
			graphics.fill(left, top, left + width, top + paperHeight(), PAPER_PRESSED);
			graphics.fill(left, top, left + width, top + 2, PAPER_SHADE);
		} else if (hovered) {
			graphics.fill(left, top + 1, left + width, y(PAPER_BOTTOM - 2), PAPER_HOVER);
		}
	}

	/** A dashed line across the paper, like the perforation between tickets. */
	private void drawTearLine(GuiGraphics graphics, int x) {
		for (int row = PAPER_TOP + 1; row < PAPER_BOTTOM - 1; row += 2)
			graphics.fill(x, y(row), x + 1, y(row) + 1, TEAR_LINE);
	}

	private void renderList(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
		int left = listLeft();
		int right = listRight();
		int top = listTop();
		int bottom = listBottom();
		graphics.fill(left, top, right, bottom + 1, OUTLINE);
		graphics.fill(left + 1, top + 1, right - 1, bottom, PAPER);
		graphics.fill(left + 1, top + 1, right - 1, top + 2, PAPER_SHADE);

		int hovered = listRowAt(mouseX, mouseY);
		String current = screen.address();
		for (int row = 0; row < listRows(); row++) {
			int index = row + listScroll;
			int rowY = top + 2 + row * ROW_HEIGHT;
			if (index == hovered)
				graphics.fill(left + 1, rowY, right - 1, rowY + ROW_HEIGHT - 1, PAPER_HOVER);
			if (index < saved.size()) {
				String address = saved.get(index);
				boolean selected = address.equals(current);
				graphics.drawString(font, fit(font, address, right - left - 12), left + 6, rowY + 2,
					selected ? TEXT_PRESSED : TEXT, false);
				if (selected) // a small mark, like the one on Create's lists
					graphics.fill(left + 3, rowY + 4, left + 5, rowY + 6, TEXT_PRESSED);
			} else {
				drawPencil(graphics, left + 6, rowY + 1);
			}
			if (row < listRows() - 1)
				for (int x = left + 3; x < right - 3; x += 2)
					graphics.fill(x, rowY + ROW_HEIGHT - 1, x + 1, rowY + ROW_HEIGHT, TEAR_LINE);
		}

		// Scroll position, when the list does not fit.
		int total = saved.size() + 1;
		if (total > MAX_ROWS) {
			int trackTop = top + 2;
			int trackHeight = bottom - 1 - trackTop;
			int thumb = Math.max(4, trackHeight * MAX_ROWS / total);
			int thumbTop = trackTop + (trackHeight - thumb) * listScroll / (total - MAX_ROWS);
			graphics.fill(right - 3, thumbTop, right - 2, thumbTop + thumb, PAPER_SHADE);
		}
	}

	/** A small pencil (9x9, pointing down-left): the row that switches to typing an address. */
	private void drawPencil(GuiGraphics graphics, int x, int y) {
		for (int i = 0; i < 9; i++) {
			int px = x + 8 - i; // along the diagonal, from the eraser (top right) to the tip (bottom left)
			int py = y + i;
			int colour = i < 2 ? PENCIL_ERASER : i < 6 ? TEXT : i < 8 ? PENCIL_WOOD : TEXT_PRESSED;
			if (i < 8) // the body is two pixels thick, the tip one
				graphics.fill(px - 1, py, px + 1, py + 1, colour);
			else
				graphics.fill(px, py, px + 1, py + 1, colour);
		}
	}

	@Nullable
	Component tooltip(Font font, int mouseX, int mouseY) {
		if (typing)
			return null;
		int section = listOpen ? -1 : sectionAt(mouseX, mouseY);
		if (section >= 0) {
			String address = buttons.get(section);
			return font.width(address) > sectionWidth() - 3 ? Component.literal(address) : null;
		}
		int row = listRowAt(mouseX, mouseY);
		if (row == saved.size())
			return Component.translatable("stockkeeperplus.gui.type_address");
		if (row >= 0 && row < saved.size()) {
			String address = saved.get(row);
			return font.width(address) > listRight() - listLeft() - 12 ? Component.literal(address) : null;
		}
		return null;
	}

	private static String fit(Font font, String text, int width) {
		if (font.width(text) <= width)
			return text;
		return font.plainSubstrByWidth(text, width - font.width(".")) + ".";
	}

	// --- Input ----------------------------------------------------------------------------------

	/** Handles a click on the sections or the list. Returns true if the click was used. */
	boolean mouseClicked(double mx, double my, int mouseButton) {
		if (mouseButton != GLFW.GLFW_MOUSE_BUTTON_LEFT)
			return listOpen && isOverList(mx, my);
		if (listOpen) {
			int row = listRowAt(mx, my);
			if (row >= 0) {
				listOpen = false;
				if (row < saved.size())
					screen.destinationPicked(saved.get(row));
				else {
					typing = true;
					screen.startTypingAddress();
				}
				return true;
			}
			if (isOverList(mx, my))
				return true;
			listOpen = false; // a click anywhere else closes the list
			if (overMore(mx, my))
				return true;
		}
		if (typing)
			return false;
		int section = sectionAt(mx, my);
		if (section >= 0) {
			screen.destinationPicked(buttons.get(section));
			return true;
		}
		if (overMore(mx, my)) {
			listOpen = true;
			listScroll = 0;
			return true;
		}
		return false;
	}

	boolean mouseScrolled(double mx, double my, double amount) {
		if (!isOverList(mx, my))
			return false;
		int max = Math.max(0, saved.size() + 1 - MAX_ROWS);
		listScroll = Mth.clamp(listScroll - (int) Math.signum(amount), 0, max);
		return true;
	}

	boolean closeList() {
		if (!listOpen)
			return false;
		listOpen = false;
		return true;
	}
}
