package com.birowo.client.platform.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import com.birowo.client.core.gui.GuiColors;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.features.misc.AntiVanishFeature;

/**
 * Chooses the player names Anti-Vanish watches.
 */
public final class PlayerPickerScreen extends Screen {
	private static final int WIDTH = 320;
	private static final int HEADER_HEIGHT = 26;
	private static final int SEARCH_HEIGHT = 20;
	private static final int ROW_HEIGHT = 18;
	private static final int FOOTER_HEIGHT = 42;
	private static final int PADDING = 8;
	private static final int BUTTON_HEIGHT = 20;

	private final Screen previous;
	private final AntiVanishFeature feature;
	private final StringBuilder query = new StringBuilder();
	private final Map<String, PlayerEntry> players = new TreeMap<>();
	private final Set<String> selected = new TreeSet<>();
	private final List<PlayerEntry> matches = new ArrayList<>();

	private boolean queryFocused = true;
	private boolean dirty = true;
	private float scroll;

	public PlayerPickerScreen(Screen previous, AntiVanishFeature feature) {
		super(Text.literal("Select players"));
		this.previous = previous;
		this.feature = feature;

		for (String name : feature.configuredPlayerNames().split("[,;\\r\\n]")) {
			String clean = name.trim();
			if (!clean.isEmpty()) {
				String key = clean.toLowerCase(Locale.ROOT);
				selected.add(key);
				players.put(key, new PlayerEntry(clean, false));
			}
		}

		if (client != null && client.getNetworkHandler() != null) {
			client.getNetworkHandler().getPlayerList().forEach(entry -> {
				if (client.player != null && client.player.getUuid().equals(entry.getProfile().id())) {
					return;
				}

				String name = entry.getProfile().name();
				if (name != null && !name.isBlank()) {
					String key = name.toLowerCase(Locale.ROOT);
					players.put(key, new PlayerEntry(name, true));
				}
			});
		}
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		if (dirty) {
			refreshMatches();
		}

		int panelWidth = Math.min(WIDTH, width - 16);
		int panelHeight = Math.min(360, height - 16);
		int x = (width - panelWidth) / 2;
		int y = (height - panelHeight) / 2;
		int listTop = y + HEADER_HEIGHT + PADDING / 2 + SEARCH_HEIGHT + 5;
		int listBottom = y + panelHeight - FOOTER_HEIGHT;
		int listHeight = Math.max(ROW_HEIGHT, listBottom - listTop);

		GuiShapes.fillRounded(context, 0, 0, width, height, 0, GuiColors.withAlpha(GuiTheme.BACKDROP, 0.85F));
		GuiShapes.softShadow(context, x, y, panelWidth, panelHeight, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_SHADOW, GuiShapes.SHADOW_LAYERS, 2);
		GuiShapes.fillRounded(context, x, y, panelWidth, panelHeight, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_BACKGROUND);
		GuiShapes.fillRoundedTopGradient(context, x, y, panelWidth, HEADER_HEIGHT, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_HEADER_TOP, GuiTheme.PANEL_HEADER_BOTTOM);
		GuiShapes.strokeRounded(context, x, y, panelWidth, panelHeight, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_BORDER);

		context.drawTextWithShadow(textRenderer, Text.literal("Select players to watch"), x + PADDING,
				y + (HEADER_HEIGHT - textRenderer.fontHeight) / 2, GuiTheme.PRIMARY_TEXT);
		String count = selected.size() + " selected";
		context.drawTextWithShadow(textRenderer, Text.literal(count),
				x + panelWidth - PADDING - textRenderer.getWidth(count),
				y + (HEADER_HEIGHT - textRenderer.fontHeight) / 2, GuiTheme.ACCENT);

		drawSearch(context, x, y, panelWidth);
		drawPlayerList(context, x, listTop, listHeight, panelWidth, mouseX, mouseY);
		drawFooter(context, x, y, panelWidth, panelHeight);
	}

	private void drawSearch(DrawContext context, int x, int y, int panelWidth) {
		int fieldX = x + PADDING;
		int fieldY = y + HEADER_HEIGHT + PADDING / 2;
		int fieldWidth = panelWidth - PADDING * 2;
		GuiShapes.fillRoundedGradient(context, fieldX, fieldY, fieldWidth, SEARCH_HEIGHT, GuiTheme.CORNER_RADIUS,
				GuiTheme.TOGGLE_OFF_TRACK, GuiTheme.PANEL_BACKGROUND);
		GuiShapes.strokeRounded(context, fieldX, fieldY, fieldWidth, SEARCH_HEIGHT, GuiTheme.CORNER_RADIUS,
				queryFocused ? GuiTheme.FOCUS_BORDER : GuiTheme.PANEL_BORDER);
		String shown = query.isEmpty() ? "Search players..." : query.toString();
		int textY = fieldY + (SEARCH_HEIGHT - textRenderer.fontHeight) / 2;
		context.drawTextWithShadow(textRenderer, Text.literal(shown), fieldX + 5, textY,
				query.isEmpty() ? GuiTheme.PLACEHOLDER : GuiTheme.PRIMARY_TEXT);
		if (queryFocused) {
			int caretX = fieldX + 5 + textRenderer.getWidth(query.toString());
			GuiShapes.fillRect(context, caretX, textY, 1, textRenderer.fontHeight, GuiTheme.ACCENT);
		}
	}

	private void drawPlayerList(DrawContext context, int x, int listTop, int listHeight,
			int panelWidth, int mouseX, int mouseY) {
		int listX = x + PADDING;
		int listWidth = panelWidth - PADDING * 2;
		context.enableScissor(listX, listTop, listX + listWidth, listTop + listHeight);
		int first = Math.max(0, (int) scroll);
		int offset = Math.round((scroll - first) * ROW_HEIGHT);
		int visible = listHeight / ROW_HEIGHT + 1;

		for (int row = 0; row < visible; row++) {
			int index = first + row;
			if (index >= matches.size()) {
				break;
			}

			PlayerEntry player = matches.get(index);
			int rowY = listTop + row * ROW_HEIGHT - offset;
			String key = player.name().toLowerCase(Locale.ROOT);
			boolean chosen = selected.contains(key);
			boolean hovered = mouseX >= listX && mouseX < listX + listWidth
					&& mouseY >= rowY && mouseY < rowY + ROW_HEIGHT;

			if (hovered || chosen) {
				int background = chosen ? GuiColors.withAlpha(GuiTheme.ACCENT, hovered ? 0.35F : 0.2F)
						: GuiColors.withAlpha(GuiTheme.ROW_HOVER, 1.0F);
				GuiShapes.fillRounded(context, listX, rowY, listWidth, ROW_HEIGHT - 1, 3, background);
			}

			String marker = chosen ? "[x] " : "[ ] ";
			context.drawTextWithShadow(textRenderer, Text.literal(marker + player.name()),
					listX + 4, rowY + (ROW_HEIGHT - textRenderer.fontHeight) / 2,
					chosen ? GuiTheme.ACCENT : GuiTheme.PRIMARY_TEXT);
			String status = player.online() ? "online" : "saved";
			context.drawTextWithShadow(textRenderer, Text.literal(status),
					listX + listWidth - 4 - textRenderer.getWidth(status),
					rowY + (ROW_HEIGHT - textRenderer.fontHeight) / 2,
					player.online() ? GuiTheme.SECONDARY_TEXT : GuiTheme.PLACEHOLDER);
		}

		context.disableScissor();
		if (matches.isEmpty()) {
			String empty = "No players found";
			context.drawTextWithShadow(textRenderer, Text.literal(empty),
					x + (panelWidth - textRenderer.getWidth(empty)) / 2,
					listTop + (listHeight - textRenderer.fontHeight) / 2, GuiTheme.PLACEHOLDER);
		}
	}

	private void drawFooter(DrawContext context, int x, int y, int panelWidth, int panelHeight) {
		int buttonY = y + panelHeight - FOOTER_HEIGHT + 10;
		int clearWidth = 66;
		int saveWidth = 66;
		int clearX = x + PADDING;
		int saveX = x + panelWidth - PADDING - saveWidth;
		drawButton(context, clearX, buttonY, clearWidth, "Clear", false);
		drawButton(context, saveX, buttonY, saveWidth, "Save", true);
		String hint = "Click names to toggle · Esc cancels";
		context.drawTextWithShadow(textRenderer, Text.literal(hint),
				x + (panelWidth - textRenderer.getWidth(hint)) / 2,
				buttonY + BUTTON_HEIGHT + 3, GuiTheme.PLACEHOLDER);
	}

	private void drawButton(DrawContext context, int x, int y, int buttonWidth, String label, boolean primary) {
		int fill = primary ? GuiTheme.TOGGLE_ON_TRACK : GuiTheme.TOGGLE_OFF_TRACK;
		GuiShapes.fillRounded(context, x, y, buttonWidth, BUTTON_HEIGHT, 4, fill);
		GuiShapes.strokeRounded(context, x, y, buttonWidth, BUTTON_HEIGHT, 4, GuiTheme.PANEL_BORDER);
		context.drawTextWithShadow(textRenderer, Text.literal(label),
				x + (buttonWidth - textRenderer.getWidth(label)) / 2,
				y + (BUTTON_HEIGHT - textRenderer.fontHeight) / 2,
				primary ? GuiTheme.PRIMARY_TEXT : GuiTheme.SECONDARY_TEXT);
	}

	private void refreshMatches() {
		String needle = query.toString().toLowerCase(Locale.ROOT);
		matches.clear();
		for (PlayerEntry entry : players.values()) {
			if (entry.name().toLowerCase(Locale.ROOT).contains(needle)) {
				matches.add(entry);
			}
		}
		dirty = false;
		scroll = Math.min(scroll, maxScroll());
	}

	private int listTop() {
		int panelHeight = Math.min(360, height - 16);
		return (height - panelHeight) / 2 + HEADER_HEIGHT + PADDING / 2 + SEARCH_HEIGHT + 5;
	}

	private int listHeight() {
		int panelHeight = Math.min(360, height - 16);
		return Math.max(ROW_HEIGHT, panelHeight - HEADER_HEIGHT - PADDING / 2 - SEARCH_HEIGHT - 5 - FOOTER_HEIGHT);
	}

	private int maxScroll() {
		return Math.max(0, matches.size() - Math.max(1, listHeight() / ROW_HEIGHT));
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		int panelWidth = Math.min(WIDTH, width - 16);
		int panelHeight = Math.min(360, height - 16);
		int x = (width - panelWidth) / 2;
		int y = (height - panelHeight) / 2;
		int fieldTop = y + HEADER_HEIGHT + PADDING / 2;
		if (click.y() >= fieldTop && click.y() < fieldTop + SEARCH_HEIGHT
				&& click.x() >= x + PADDING && click.x() < x + panelWidth - PADDING) {
			queryFocused = true;
			return true;
		}

		int buttonY = y + panelHeight - FOOTER_HEIGHT + 10;
		if (click.y() >= buttonY && click.y() < buttonY + BUTTON_HEIGHT) {
			if (click.x() >= x + PADDING && click.x() < x + PADDING + 66) {
				selected.clear();
				return true;
			}
			if (click.x() >= x + panelWidth - PADDING - 66 && click.x() < x + panelWidth - PADDING) {
				save();
				return true;
			}
		}

		int listTop = listTop();
		int listBottom = listTop + listHeight();
		if (click.y() >= listTop && click.y() < listBottom
				&& click.x() >= x + PADDING && click.x() < x + panelWidth - PADDING) {
			int first = Math.max(0, (int) scroll);
			int offset = Math.round((scroll - first) * ROW_HEIGHT);
			int index = first + (int) ((click.y() - listTop + offset) / ROW_HEIGHT);
			if (index >= 0 && index < matches.size()) {
				String key = matches.get(index).name().toLowerCase(Locale.ROOT);
				if (!selected.remove(key)) {
					selected.add(key);
				}
			}
			queryFocused = false;
			return true;
		}

		queryFocused = false;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		scroll = Math.max(0.0F, Math.min(maxScroll(), scroll - (float) vertical));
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
		List<String> names = new ArrayList<>();
		for (PlayerEntry player : players.values()) {
			if (selected.contains(player.name().toLowerCase(Locale.ROOT))) {
				names.add(player.name());
			}
		}
		feature.setConfiguredPlayerNames(String.join(",", names));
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

	private record PlayerEntry(String name, boolean online) {
	}
}
