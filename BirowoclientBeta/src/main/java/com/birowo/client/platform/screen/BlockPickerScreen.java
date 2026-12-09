package com.birowo.client.platform.screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import org.lwjgl.glfw.GLFW;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import com.birowo.client.core.config.ItemListSetting;
import com.birowo.client.core.gui.GuiColors;
import com.birowo.client.core.gui.GuiTheme;

/**
 * Chooses the blocks BlockESP highlights.
 */
public final class BlockPickerScreen extends Screen {
	private static final int WIDTH = 360;
	private static final int HEADER_HEIGHT = 26;
	private static final int SEARCH_HEIGHT = 20;
	private static final int FILTER_HEIGHT = 20;
	private static final int FOOTER_HEIGHT = 42;
	private static final int PADDING = 8;
	private static final int CELL_SIZE = 32;
	private static final int BUTTON_HEIGHT = 18;

	private final Screen previous;
	private final ItemListSetting setting;
	private final Set<String> selected = new TreeSet<>();
	private final List<BlockEntry> all = new ArrayList<>();
	private final List<BlockEntry> matches = new ArrayList<>();
	private final StringBuilder query = new StringBuilder();
	private boolean queryFocused = true;
	private boolean selectedOnly;
	private boolean dirty = true;
	private int scrollRow;

	public BlockPickerScreen(Screen previous, ItemListSetting setting) {
		super(Text.literal("Select blocks"));
		this.previous = previous;
		this.setting = setting;
		selected.addAll(setting.items());

		Set<String> available = new HashSet<>();
		for (Identifier id : Registries.ITEM.getIds()) {
			Item item = Registries.ITEM.get(id);
			if (Block.getBlockFromItem(item) == Blocks.AIR) {
				continue;
			}

			String identifier = id.toString();
			available.add(identifier);
			all.add(new BlockEntry(identifier, item.getName().getString(), item));
		}
		selected.retainAll(available);
		all.sort((first, second) -> {
			int byName = first.name().compareToIgnoreCase(second.name());
			return byName != 0 ? byName : first.identifier().compareTo(second.identifier());
		});
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		if (dirty) {
			refreshMatches();
		}

		int panelWidth = panelWidth();
		int panelHeight = panelHeight();
		int x = (width - panelWidth) / 2;
		int y = (height - panelHeight) / 2;
		int searchY = y + HEADER_HEIGHT + 4;
		int filterY = searchY + SEARCH_HEIGHT + 4;
		int listTop = filterY + FILTER_HEIGHT + 4;
		int listHeight = Math.max(CELL_SIZE, y + panelHeight - FOOTER_HEIGHT - listTop);

		GuiShapes.fillRounded(context, 0, 0, width, height, 0,
				GuiColors.withAlpha(GuiTheme.BACKDROP, 0.85F));
		GuiShapes.softShadow(context, x, y, panelWidth, panelHeight, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_SHADOW, GuiShapes.SHADOW_LAYERS, 2);
		GuiShapes.fillRounded(context, x, y, panelWidth, panelHeight, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_BACKGROUND);
		GuiShapes.fillRoundedTopGradient(context, x, y, panelWidth, HEADER_HEIGHT, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_HEADER_TOP, GuiTheme.PANEL_HEADER_BOTTOM);
		GuiShapes.strokeRounded(context, x, y, panelWidth, panelHeight, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_BORDER);

		context.drawTextWithShadow(textRenderer, Text.literal("BlockESP blocks"), x + PADDING,
				y + (HEADER_HEIGHT - textRenderer.fontHeight) / 2, GuiTheme.PRIMARY_TEXT);
		String count = selected.size() + " selected";
		context.drawTextWithShadow(textRenderer, Text.literal(count),
				x + panelWidth - PADDING - textRenderer.getWidth(count),
				y + (HEADER_HEIGHT - textRenderer.fontHeight) / 2, GuiTheme.ACCENT);

		drawSearch(context, x, searchY, panelWidth);
		drawFilters(context, x, filterY, panelWidth);
		drawBlocks(context, x, listTop, listHeight, panelWidth, mouseX, mouseY);
		drawFooter(context, x, y, panelWidth, panelHeight);
	}

	private void drawSearch(DrawContext context, int x, int y, int panelWidth) {
		int fieldX = x + PADDING;
		int fieldWidth = panelWidth - PADDING * 2;
		GuiShapes.fillRoundedGradient(context, fieldX, y, fieldWidth, SEARCH_HEIGHT, GuiTheme.CORNER_RADIUS,
				GuiTheme.TOGGLE_OFF_TRACK, GuiTheme.PANEL_BACKGROUND);
		GuiShapes.strokeRounded(context, fieldX, y, fieldWidth, SEARCH_HEIGHT, GuiTheme.CORNER_RADIUS,
				queryFocused ? GuiTheme.FOCUS_BORDER : GuiTheme.PANEL_BORDER);
		String shown = query.isEmpty() ? "Search blocks..." : query.toString();
		int textY = y + (SEARCH_HEIGHT - textRenderer.fontHeight) / 2;
		context.drawTextWithShadow(textRenderer, Text.literal(shown), fieldX + 5, textY,
				query.isEmpty() ? GuiTheme.PLACEHOLDER : GuiTheme.PRIMARY_TEXT);
		if (queryFocused) {
			int caretX = fieldX + 5 + textRenderer.getWidth(query.toString());
			GuiShapes.fillRect(context, caretX, textY, 1, textRenderer.fontHeight, GuiTheme.ACCENT);
		}
	}

	private void drawFilters(DrawContext context, int x, int y, int panelWidth) {
		int gap = 4;
		int half = (panelWidth - PADDING * 2 - gap) / 2;
		drawFilter(context, x + PADDING, y, half, "All", !selectedOnly);
		drawFilter(context, x + PADDING + half + gap, y, half, "Selected", selectedOnly);
	}

	private void drawFilter(DrawContext context, int x, int y, int width, String label, boolean active) {
		int background = active
				? GuiColors.withAlpha(GuiTheme.ACCENT, 0.25F)
				: GuiTheme.TOGGLE_OFF_TRACK;
		GuiShapes.fillRounded(context, x, y, width, FILTER_HEIGHT, 4, background);
		GuiShapes.strokeRounded(context, x, y, width, FILTER_HEIGHT, 4,
				active ? GuiTheme.FOCUS_BORDER : GuiTheme.PANEL_BORDER);
		context.drawCenteredTextWithShadow(textRenderer, Text.literal(label), x + width / 2,
				y + (FILTER_HEIGHT - textRenderer.fontHeight) / 2,
				active ? GuiTheme.ACCENT_BRIGHT : GuiTheme.SECONDARY_TEXT);
	}

	private void drawBlocks(DrawContext context, int x, int listTop, int listHeight,
			int panelWidth, int mouseX, int mouseY) {
		int columns = columns(panelWidth);
		int gridX = gridX(x, panelWidth, columns);
		context.enableScissor(x + PADDING, listTop, x + panelWidth - PADDING, listTop + listHeight);
		int first = scrollRow * columns;
		int visibleRows = listHeight / CELL_SIZE + 1;
		BlockEntry hovered = null;

		for (int row = 0; row < visibleRows; row++) {
			for (int column = 0; column < columns; column++) {
				int index = first + row * columns + column;
				if (index >= matches.size()) {
					break;
				}

				BlockEntry block = matches.get(index);
				int cellX = gridX + column * CELL_SIZE;
				int cellY = listTop + row * CELL_SIZE;
				boolean chosen = selected.contains(block.identifier());
				boolean isHovered = mouseX >= cellX && mouseX < cellX + CELL_SIZE
						&& mouseY >= cellY && mouseY < cellY + CELL_SIZE;

				if (chosen || isHovered) {
					GuiShapes.fillRounded(context, cellX + 1, cellY + 1,
							CELL_SIZE - 2, CELL_SIZE - 2, 4,
							chosen ? GuiColors.withAlpha(GuiTheme.ACCENT, 0.24F)
									: GuiTheme.ROW_HOVER);
				}
				if (chosen) {
					GuiShapes.strokeRounded(context, cellX + 1, cellY + 1,
							CELL_SIZE - 2, CELL_SIZE - 2, 4, GuiTheme.ACCENT);
				}

				context.drawItem(new ItemStack(block.item()),
						cellX + (CELL_SIZE - 16) / 2, cellY + (CELL_SIZE - 16) / 2);
				if (isHovered) {
					hovered = block;
				}
			}
		}

		context.disableScissor();
		if (matches.isEmpty()) {
			String empty = selectedOnly ? "No blocks selected" : "No blocks found";
			context.drawCenteredTextWithShadow(textRenderer, Text.literal(empty),
					x + panelWidth / 2, listTop + (listHeight - textRenderer.fontHeight) / 2,
					GuiTheme.PLACEHOLDER);
		}
		if (hovered != null) {
			String hint = textRenderer.trimToWidth(hovered.name() + " · " + hovered.identifier(),
					panelWidth - PADDING * 2);
			context.drawTextWithShadow(textRenderer, Text.literal(hint), x + PADDING,
					listTop + listHeight - textRenderer.fontHeight, GuiTheme.SECONDARY_TEXT);
		}
	}

	private void drawFooter(DrawContext context, int x, int y, int panelWidth, int panelHeight) {
		int buttonY = y + panelHeight - FOOTER_HEIGHT + 5;
		int clearX = x + PADDING;
		int cancelX = clearX + 62;
		int saveX = x + panelWidth - PADDING - 60;
		drawButton(context, clearX, buttonY, 56, "Clear", false);
		drawButton(context, cancelX, buttonY, 56, "Cancel", false);
		drawButton(context, saveX, buttonY, 60, "Save", true);
		String hint = "Click blocks to toggle · Esc cancels";
		context.drawCenteredTextWithShadow(textRenderer, Text.literal(hint), x + panelWidth / 2,
				buttonY + BUTTON_HEIGHT + 3, GuiTheme.PLACEHOLDER);
	}

	private void drawButton(DrawContext context, int x, int y, int width, String label, boolean primary) {
		int fill = primary ? GuiTheme.TOGGLE_ON_TRACK : GuiTheme.TOGGLE_OFF_TRACK;
		GuiShapes.fillRounded(context, x, y, width, BUTTON_HEIGHT, 4, fill);
		GuiShapes.strokeRounded(context, x, y, width, BUTTON_HEIGHT, 4, GuiTheme.PANEL_BORDER);
		context.drawCenteredTextWithShadow(textRenderer, Text.literal(label), x + width / 2,
				y + (BUTTON_HEIGHT - textRenderer.fontHeight) / 2,
				primary ? GuiTheme.PRIMARY_TEXT : GuiTheme.SECONDARY_TEXT);
	}

	private void refreshMatches() {
		String needle = query.toString().toLowerCase(Locale.ROOT);
		matches.clear();
		for (BlockEntry block : all) {
			if (selectedOnly && !selected.contains(block.identifier())) {
				continue;
			}
			if (needle.isEmpty() || block.identifier().toLowerCase(Locale.ROOT).contains(needle)
					|| block.name().toLowerCase(Locale.ROOT).contains(needle)) {
				matches.add(block);
			}
		}
		dirty = false;
		scrollRow = Math.min(scrollRow, maxScrollRow());
	}

	private int panelWidth() {
		return Math.min(WIDTH, width - 16);
	}

	private int panelHeight() {
		return Math.min(380, height - 16);
	}

	private int searchTop() {
		return (height - panelHeight()) / 2 + HEADER_HEIGHT + 4;
	}

	private int filterTop() {
		return searchTop() + SEARCH_HEIGHT + 4;
	}

	private int listTop() {
		return filterTop() + FILTER_HEIGHT + 4;
	}

	private int listHeight() {
		int y = (height - panelHeight()) / 2;
		return Math.max(CELL_SIZE, y + panelHeight() - FOOTER_HEIGHT - listTop());
	}

	private int columns(int panelWidth) {
		return Math.max(1, (panelWidth - PADDING * 2) / CELL_SIZE);
	}

	private int gridX(int x, int panelWidth, int columns) {
		return x + PADDING + (panelWidth - PADDING * 2 - columns * CELL_SIZE) / 2;
	}

	private int maxScrollRow() {
		int columns = columns(panelWidth());
		int totalRows = (matches.size() + columns - 1) / columns;
		int visibleRows = Math.max(1, listHeight() / CELL_SIZE);
		return Math.max(0, totalRows - visibleRows);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (doubled) {
			return true;
		}

		int x = (width - panelWidth()) / 2;
		int y = (height - panelHeight()) / 2;
		int searchY = searchTop();
		int filterY = filterTop();
		int listTop = listTop();
		int listHeight = listHeight();
		int panelWidth = panelWidth();

		if (inside(click, x + PADDING, searchY, panelWidth - PADDING * 2, SEARCH_HEIGHT)) {
			queryFocused = true;
			return true;
		}
		queryFocused = false;

		int gap = 4;
		int half = (panelWidth - PADDING * 2 - gap) / 2;
		if (inside(click, x + PADDING, filterY, half, FILTER_HEIGHT)) {
			selectedOnly = false;
			dirty = true;
			return true;
		}
		if (inside(click, x + PADDING + half + gap, filterY, half, FILTER_HEIGHT)) {
			selectedOnly = true;
			dirty = true;
			return true;
		}

		int buttonY = y + panelHeight() - FOOTER_HEIGHT + 5;
		if (inside(click, x + PADDING, buttonY, 56, BUTTON_HEIGHT)) {
			selected.clear();
			dirty = true;
			return true;
		}
		if (inside(click, x + PADDING + 62, buttonY, 56, BUTTON_HEIGHT)) {
			close();
			return true;
		}
		if (inside(click, x + panelWidth - PADDING - 60, buttonY, 60, BUTTON_HEIGHT)) {
			save();
			return true;
		}

		if (inside(click, x + PADDING, listTop, panelWidth - PADDING * 2, listHeight)) {
			int columns = columns(panelWidth);
			int gridX = gridX(x, panelWidth, columns);
			if (click.x() < gridX || click.x() >= gridX + columns * CELL_SIZE) {
				return true;
			}
			int column = (int) (click.x() - gridX) / CELL_SIZE;
			int row = (int) (click.y() - listTop) / CELL_SIZE + scrollRow;
			int index = row * columns + column;
			if (column >= 0 && column < columns && index >= 0 && index < matches.size()) {
				String identifier = matches.get(index).identifier();
				if (!selected.remove(identifier)) {
					selected.add(identifier);
				}
				dirty = true;
			}
		}
		return true;
	}

	private static boolean inside(Click click, int x, int y, int width, int height) {
		return click.x() >= x && click.x() < x + width
				&& click.y() >= y && click.y() < y + height;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		if (mouseY >= listTop() && mouseY < listTop() + listHeight()) {
			scrollRow = Math.max(0, Math.min(maxScrollRow(),
					scrollRow - (int) Math.signum(vertical)));
		}
		return true;
	}

	@Override
	public boolean charTyped(CharInput charInput) {
		if (!queryFocused || !charInput.isValidChar()) {
			return false;
		}
		query.append(charInput.asString());
		dirty = true;
		return true;
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (key.isEscape()) {
			close();
			return true;
		}
		if (key.getKeycode() == GLFW.GLFW_KEY_ENTER || key.getKeycode() == GLFW.GLFW_KEY_KP_ENTER) {
			save();
			return true;
		}
		if (key.isPaste()) {
			String clipboard = client.keyboard.getClipboard();
			if (clipboard != null) {
				query.append(clipboard);
				dirty = true;
			}
			return true;
		}
		if (key.getKeycode() == GLFW.GLFW_KEY_BACKSPACE) {
			if (!query.isEmpty()) {
				query.deleteCharAt(query.length() - 1);
				dirty = true;
			}
			return true;
		}
		return true;
	}

	private void save() {
		setting.items(List.copyOf(selected));
		if (client != null) {
			client.setScreen(previous);
		}
	}

	@Override
	public void close() {
		if (client != null) {
			client.setScreen(previous);
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	private record BlockEntry(String identifier, String name, Item item) {
	}
}
