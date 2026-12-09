package com.birowo.client.platform.screen;

import java.util.List;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.gui.GuiColors;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.features.misc.AntiVanishFeature;
import com.birowo.client.platform.render.HudRenderable;

/**
 * The settings of a feature, drawn over the interface.
 *
 * <p>The panel is part of the interface rather than a screen of its own, so that opening it never
 * takes the interface down and the position of the panels is not disturbed.
 *
 * <p>The panel fades in and slides into place rather than appearing at once, so that it is clear
 * where it came from.
 */
public final class SettingsPanel {
	/**
	 * The width of the panel, in scaled GUI pixels.
	 */
	public static final int WIDTH = 240;

	/**
	 * The height of the header of the panel, in scaled GUI pixels.
	 */
	public static final int HEADER_HEIGHT = 26;

	/**
	 * The height of a setting row, in scaled GUI pixels.
	 */
	public static final int ROW_HEIGHT = 20;

	/**
	 * The height reserved for the hint at the bottom of the panel, in scaled GUI pixels.
	 */
	public static final int FOOTER_HEIGHT = 26;

	/**
	 * The padding inside the panel, in scaled GUI pixels.
	 */
	public static final int PADDING = 8;

	/**
	 * The width of the switch of a setting, in scaled GUI pixels.
	 */
	private static final int SWITCH_WIDTH = 24;

	/**
	 * The height of the switch of a setting, in scaled GUI pixels.
	 */
	private static final int SWITCH_HEIGHT = 12;
	private static final int COLOR_SWATCH_SIZE = 8;
	private static final int COLOR_SWATCH_GAP = 3;
	private static final int[] COLOR_PALETTE = {
			0x35C8E8, 0x4D9BFF, 0x8B6CFF, 0xE56CFF, 0xFF657A, 0xF4B942
	};

	/**
	 * How far the panel slides into place, in scaled GUI pixels.
	 */
	private static final int SLIDE = 10;

	/**
	 * The height of the track of a slider, in scaled GUI pixels.
	 */
	public static final int SLIDER_HEIGHT = 3;

	/**
	 * The diameter of the knob of a slider, in scaled GUI pixels.
	 */
	public static final int SLIDER_KNOB = 5;

	private static final String KEYBIND_HINT = "Click Keybind, then press a key";

	private SettingsPanel() {
	}

	/**
	 * @param rows       the number of settings the panel shows
	 * @param fontHeight the height of the font of the client
	 * @return the height of the panel, in scaled GUI pixels
	 */
	public static int height(int rows, int fontHeight) {
		return HEADER_HEIGHT + PADDING + fontHeight + PADDING + (rows + 1) * ROW_HEIGHT + FOOTER_HEIGHT;
	}

	public static int rowCount(Feature feature, int settingCount) {
		return settingCount + (feature instanceof HudRenderable ? 1 : 0);
	}

	public static int height(int rows, int fontHeight, int maximumHeight) {
		return Math.min(height(rows, fontHeight), Math.max(HEADER_HEIGHT + FOOTER_HEIGHT, maximumHeight));
	}

	/**
	 * @param y          the top edge of the panel, in scaled GUI pixels
	 * @param fontHeight the height of the font of the client
	 * @return the top edge of the first setting row, in scaled GUI pixels
	 */
	public static int listTop(int y, int fontHeight) {
		return y + HEADER_HEIGHT + PADDING + fontHeight + PADDING;
	}

	/**
	 * @param x the left edge of the panel, in scaled GUI pixels
	 * @return the left end of the track of a slider, in scaled GUI pixels
	 */
	public static int sliderLeft(int x) {
		return x + PADDING;
	}

	/**
	 * @param x the left edge of the panel, in scaled GUI pixels
	 * @return the right end of the track of a slider, in scaled GUI pixels
	 */
	public static int sliderRight(int x) {
		return x + WIDTH - PADDING;
	}

	public static int sliderRight(int x, int panelWidth) {
		return x + panelWidth - PADDING;
	}

	/**
	 * @param rowTop the top edge of the row the slider is in, in scaled GUI pixels
	 * @return the top edge of the track of a slider, in scaled GUI pixels
	 */
	public static int sliderTop(int rowTop) {
		return rowTop + ROW_HEIGHT - SLIDER_HEIGHT - 2;
	}

	/**
	 * @param x      the left edge of the panel, in scaled GUI pixels
	 * @param rowTop the top edge of the row the slider is in, in scaled GUI pixels
	 * @param mouseX the horizontal position of the cursor, in scaled GUI pixels
	 * @param mouseY the vertical position of the cursor, in scaled GUI pixels
	 * @return whether the cursor is on the track of a slider
	 */
	public static boolean onSlider(int x, int rowTop, double mouseX, double mouseY) {
		return onSlider(x, rowTop, mouseX, mouseY, WIDTH);
	}

	public static boolean onSlider(int x, int rowTop, double mouseX, double mouseY, int panelWidth) {
		int top = sliderTop(rowTop);
		int bottom = top + SLIDER_HEIGHT;

		return mouseX >= sliderLeft(x) && mouseX <= sliderRight(x, panelWidth)
				&& mouseY >= top - 1 && mouseY <= bottom + 1;
	}

	/**
	 * @param x      the left edge of the panel, in scaled GUI pixels
	 * @param mouseX the horizontal position of the cursor, in scaled GUI pixels
	 * @return where along the track of a slider the cursor is, between zero and one
	 */
	public static double sliderFraction(int x, double mouseX) {
		return sliderFraction(x, mouseX, WIDTH);
	}

	public static double sliderFraction(int x, double mouseX, int panelWidth) {
		int left = sliderLeft(x);
		int right = sliderRight(x, panelWidth);

		if (right <= left) {
			return 0.0D;
		}

		return Math.min(1.0D, Math.max(0.0D, (mouseX - left) / (double) (right - left)));
	}

	public static int colorSwatchX(int x, int panelWidth, int index) {
		int paletteWidth = COLOR_PALETTE.length * COLOR_SWATCH_SIZE
				+ (COLOR_PALETTE.length - 1) * COLOR_SWATCH_GAP;
		return x + panelWidth - PADDING - paletteWidth
				+ index * (COLOR_SWATCH_SIZE + COLOR_SWATCH_GAP);
	}

	public static int colorSwatchCount() {
		return COLOR_PALETTE.length;
	}

	public static int colorAt(int index) {
		return COLOR_PALETTE[index];
	}

	public static int dropdownHeight(int optionCount) {
		return optionCount * ROW_HEIGHT;
	}

	public static int dropdownTop(int rowTop, int panelTop, int panelHeight, int optionCount) {
		int bottom = panelTop + panelHeight - FOOTER_HEIGHT;
		int menuHeight = dropdownHeight(optionCount);
		return rowTop + ROW_HEIGHT + menuHeight <= bottom
				? rowTop + ROW_HEIGHT
				: Math.max(panelTop + HEADER_HEIGHT, rowTop - menuHeight);
	}

	/**
	 * @param alpha the opacity of the panel, from {@code 0} to {@code 1}
	 * @return how far the panel is still to slide into place, in scaled GUI pixels
	 */
	public static int slideOffset(float alpha) {
		return Math.round((1.0F - alpha) * SLIDE);
	}

	/**
	 * Draws the panel.
	 *
	 * @param context      the draw context of the current frame
	 * @param textRenderer the font of the client
	 * @param feature      the feature whose settings are shown
	 * @param settings     the settings of that feature
	 * @param x            the left edge of the panel, in scaled GUI pixels
	 * @param y            the top edge of the panel, in scaled GUI pixels
	 * @param mouseX       the horizontal position of the cursor, in scaled GUI pixels
	 * @param mouseY       the vertical position of the cursor, in scaled GUI pixels
	 * @param alpha        the opacity of the panel, from {@code 0} to {@code 1}
	 */
	public static void draw(DrawContext context, TextRenderer textRenderer, Feature feature,
			List<ConfigValue<?>> settings, String keyBinding, boolean listeningForKey,
			ConfigValue<?> editingSetting, String editingText, ConfigValue<?> dropdownSetting,
			int x, int y, int panelWidth, int maximumHeight, int scroll,
			double mouseX, double mouseY, float alpha) {
		int panelHeight = height(rowCount(feature, settings.size()), textRenderer.fontHeight, maximumHeight);

		// The panel slides up into place as it fades in.
		int offset = slideOffset(alpha);
		int top = y - offset;

		GuiShapes.softShadow(context, x, top, panelWidth, panelHeight, GuiTheme.CORNER_RADIUS,
				GuiColors.withAlpha(GuiTheme.PANEL_SHADOW, alpha), GuiShapes.SHADOW_LAYERS, 2);
		GuiShapes.fillRounded(context, x, top, panelWidth, panelHeight, GuiTheme.CORNER_RADIUS,
				GuiColors.withAlpha(GuiTheme.PANEL_BACKGROUND, alpha));
		GuiShapes.fillRoundedTopGradient(context, x, top, panelWidth, HEADER_HEIGHT, GuiTheme.CORNER_RADIUS,
				GuiColors.withAlpha(GuiTheme.PANEL_HEADER_TOP, alpha),
				GuiColors.withAlpha(GuiTheme.PANEL_HEADER_BOTTOM, alpha));
		GuiShapes.strokeRounded(context, x, top, panelWidth, panelHeight, GuiTheme.CORNER_RADIUS,
				GuiColors.withAlpha(GuiTheme.PANEL_BORDER, alpha));
		GuiShapes.fillRounded(context, x + 2, top + 5, 2, HEADER_HEIGHT - 10, 1,
				GuiColors.withAlpha(GuiTheme.ACCENT, alpha));

		int closeX = x + panelWidth - PADDING - 5;
		String category = feature.category().displayName();
		int categoryWidth = textRenderer.getWidth(category) + 8;
		int categoryX = closeX - categoryWidth - 10;
		int titleRight = panelWidth >= 180 ? categoryX - 6 : closeX - 8;
		String title = textRenderer.trimToWidth(feature.displayName(),
				Math.max(0, titleRight - x - PADDING));
		context.drawTextWithShadow(textRenderer, Text.literal(title), x + PADDING,
				top + (HEADER_HEIGHT - textRenderer.fontHeight) / 2, GuiColors.withAlpha(GuiTheme.PRIMARY_TEXT, alpha));
		if (panelWidth >= 180) {
			GuiShapes.fillRounded(context, categoryX, top + 6, categoryWidth, HEADER_HEIGHT - 12, 4,
					GuiColors.withAlpha(GuiTheme.TOGGLE_OFF_TRACK, alpha));
			context.drawCenteredTextWithShadow(textRenderer, Text.literal(category),
					categoryX + categoryWidth / 2,
					top + (HEADER_HEIGHT - textRenderer.fontHeight) / 2,
					GuiColors.withAlpha(GuiTheme.ACCENT, alpha));
		}
		context.drawTextWithShadow(textRenderer, Text.literal("x"), closeX,
				top + (HEADER_HEIGHT - textRenderer.fontHeight) / 2,
				GuiColors.withAlpha(GuiTheme.SECONDARY_TEXT, alpha));

		int descriptionY = top + HEADER_HEIGHT + PADDING;
		String description = textRenderer.trimToWidth(feature.description(), panelWidth - PADDING * 2);
		context.drawTextWithShadow(textRenderer, Text.literal(description), x + PADDING, descriptionY,
				GuiColors.withAlpha(GuiTheme.SECONDARY_TEXT, alpha));

		int listTop = listTop(top, textRenderer.fontHeight);
		int listBottom = top + panelHeight - FOOTER_HEIGHT;
		context.enableScissor(x + 1, listTop, x + panelWidth - 1, listBottom);

		for (int index = 0; index < settings.size(); index++) {
			ConfigValue<?> setting = settings.get(index);
			int rowTop = listTop + index * ROW_HEIGHT - scroll;

			if (mouseY >= rowTop && mouseY < rowTop + ROW_HEIGHT && mouseX >= x && mouseX < x + panelWidth) {
				GuiShapes.fillRounded(context, x + 3, rowTop + 1, panelWidth - 6, ROW_HEIGHT - 2,
						GuiTheme.CORNER_RADIUS,
						GuiColors.withAlpha(GuiTheme.ROW_HOVER, alpha));
			}

			int textY = rowTop + (ROW_HEIGHT - textRenderer.fontHeight) / 2;
			String value = setting == editingSetting ? editingText : setting.display();
			String label = settingLabel(feature, setting.key());
			int availableValueWidth = Math.max(24,
					panelWidth - PADDING * 3 - textRenderer.getWidth(label) - 12);
			value = textRenderer.trimToWidth(value, availableValueWidth);

			context.drawTextWithShadow(textRenderer, Text.literal(label), x + PADDING, textY,
					GuiColors.withAlpha(GuiTheme.SECONDARY_TEXT, alpha));

			if (setting.colorSetting() && setting.value() instanceof Integer colour) {
				String shownColour = String.format("#%06X", colour & 0xFFFFFF);
				int paletteWidth = colorSwatchCount() * COLOR_SWATCH_SIZE
						+ (colorSwatchCount() - 1) * COLOR_SWATCH_GAP;
				int paletteLeft = x + panelWidth - PADDING - paletteWidth;
				context.drawTextWithShadow(textRenderer, Text.literal(shownColour),
						paletteLeft - textRenderer.getWidth(shownColour) - 5, textY,
						GuiColors.withAlpha(GuiTheme.SECONDARY_TEXT, alpha));
				for (int swatch = 0; swatch < colorSwatchCount(); swatch++) {
					int swatchX = colorSwatchX(x, panelWidth, swatch);
					int swatchY = rowTop + (ROW_HEIGHT - COLOR_SWATCH_SIZE) / 2;
					if (colour == colorAt(swatch)) {
						GuiShapes.strokeRounded(context, swatchX - 1, swatchY - 1,
								COLOR_SWATCH_SIZE + 2, COLOR_SWATCH_SIZE + 2, 2,
								GuiColors.withAlpha(GuiTheme.PRIMARY_TEXT, alpha));
					}
					GuiShapes.fillRounded(context, swatchX, swatchY, COLOR_SWATCH_SIZE,
							COLOR_SWATCH_SIZE, 2, GuiColors.withAlpha(0xFF000000 | colorAt(swatch), alpha));
				}
				continue;
			}

			if (setting.enumSetting()) {
				int valueWidth = textRenderer.getWidth(value);
				int valueX = x + panelWidth - PADDING - valueWidth - 10;
				GuiShapes.fillRounded(context, valueX - 4, rowTop + 3, valueWidth + 18, ROW_HEIGHT - 6,
						GuiTheme.CORNER_RADIUS, GuiColors.withAlpha(GuiTheme.TOGGLE_OFF_TRACK, alpha));
				context.drawTextWithShadow(textRenderer, Text.literal(value), valueX, textY,
						GuiColors.withAlpha(GuiTheme.ACCENT, alpha));
				GuiIcon.EXPANDED.draw(context, x + panelWidth - PADDING - 7,
						rowTop + (ROW_HEIGHT - GuiTheme.ICON_SIZE) / 2,
						GuiColors.withAlpha(GuiTheme.SECONDARY_TEXT, alpha));
				continue;
			}

			// A setting that is either on or off is shown as a switch, because a word cannot say
			// as clearly at a glance as a switch can.
			if (setting.value() instanceof Boolean flag) {
				int switchWidth = SWITCH_WIDTH;
				int switchHeight = SWITCH_HEIGHT;
				int switchX = x + panelWidth - PADDING - switchWidth;
				int switchY = rowTop + (ROW_HEIGHT - switchHeight) / 2;

				ToggleSwitch.draw(context, switchX, switchY, flag ? 1.0F : 0.0F, switchWidth, switchHeight, alpha);
				continue;
			}

			int valueWidth = textRenderer.getWidth(value);
			int valueX = x + panelWidth - PADDING - valueWidth;
			GuiShapes.fillRounded(context, valueX - 4, rowTop + 3, valueWidth + 8, ROW_HEIGHT - 6,
					GuiTheme.CORNER_RADIUS, GuiColors.withAlpha(GuiTheme.TOGGLE_OFF_TRACK, alpha));
			context.drawTextWithShadow(textRenderer, Text.literal(value), valueX, textY,
					GuiColors.withAlpha(GuiTheme.ACCENT, alpha));

			// A setting with a range is moved with a slider, so that it may be set to the exact
			// value it is to have rather than to the nearest whole step.
			if (setting.slider()) {
				drawSlider(context, setting, x, panelWidth, rowTop, alpha);
			}
		}

		int actionRowTop = listTop + settings.size() * ROW_HEIGHT - scroll;
		if (feature instanceof HudRenderable) {
			if (mouseY >= actionRowTop && mouseY < actionRowTop + ROW_HEIGHT
					&& mouseX >= x && mouseX < x + panelWidth) {
				GuiShapes.fillRounded(context, x + 3, actionRowTop + 1, panelWidth - 6, ROW_HEIGHT - 2,
						GuiTheme.CORNER_RADIUS, GuiColors.withAlpha(GuiTheme.ROW_HOVER, alpha));
			}
			context.drawTextWithShadow(textRenderer, Text.literal("Drag HUD"), x + PADDING,
					actionRowTop + (ROW_HEIGHT - textRenderer.fontHeight) / 2,
					GuiColors.withAlpha(GuiTheme.SECONDARY_TEXT, alpha));
			int buttonWidth = textRenderer.getWidth("OPEN") + 12;
			int buttonX = x + panelWidth - PADDING - buttonWidth;
			GuiShapes.fillRounded(context, buttonX, actionRowTop + 3, buttonWidth, ROW_HEIGHT - 6,
					GuiTheme.CORNER_RADIUS, GuiColors.withAlpha(GuiTheme.TOGGLE_OFF_TRACK, alpha));
			context.drawCenteredTextWithShadow(textRenderer, Text.literal("OPEN"),
					buttonX + buttonWidth / 2,
					actionRowTop + (ROW_HEIGHT - textRenderer.fontHeight) / 2,
					GuiColors.withAlpha(GuiTheme.ACCENT_BRIGHT, alpha));
		}

		int keyRowTop = actionRowTop + (feature instanceof HudRenderable ? ROW_HEIGHT : 0);
		if (mouseY >= keyRowTop && mouseY < keyRowTop + ROW_HEIGHT
				&& mouseX >= x && mouseX < x + panelWidth) {
			GuiShapes.fillRect(context, x + 1, keyRowTop, panelWidth - 2, ROW_HEIGHT,
					GuiColors.withAlpha(GuiTheme.ROW_HOVER, alpha));
		}

		int keyTextY = keyRowTop + (ROW_HEIGHT - textRenderer.fontHeight) / 2;
		context.drawTextWithShadow(textRenderer, Text.literal("Keybind"), x + PADDING, keyTextY,
				GuiColors.withAlpha(GuiTheme.SECONDARY_TEXT, alpha));
		String shownBinding = listeningForKey ? "Press a key..." : keyBinding;
		shownBinding = textRenderer.trimToWidth(shownBinding,
				panelWidth - PADDING * 3 - textRenderer.getWidth("Keybind"));
		int keyWidth = textRenderer.getWidth(shownBinding);
		int keyX = x + panelWidth - PADDING - keyWidth;
		GuiShapes.fillRounded(context, keyX - 4, keyRowTop + 3, keyWidth + 8, ROW_HEIGHT - 6,
				GuiTheme.CORNER_RADIUS, GuiColors.withAlpha(GuiTheme.TOGGLE_OFF_TRACK, alpha));
		context.drawTextWithShadow(textRenderer, Text.literal(shownBinding),
				keyX, keyTextY,
				GuiColors.withAlpha(listeningForKey ? GuiTheme.PRIMARY_TEXT : GuiTheme.ACCENT, alpha));

		context.disableScissor();

		drawEnumDropdown(context, textRenderer, settings, dropdownSetting, x, top, panelWidth, panelHeight,
				listTop, scroll, mouseX, mouseY, alpha);

		int footerY = top + panelHeight - FOOTER_HEIGHT + 6;
		GuiShapes.fillRect(context, x + PADDING, footerY - 5, panelWidth - PADDING * 2, 1,
				GuiColors.withAlpha(GuiTheme.SEPARATOR, alpha));
		String hint = listeningForKey ? "Esc cancels · Backspace clears"
				: editingSetting != null ? "Type names, separated by commas · Enter saves"
				: KEYBIND_HINT;
		if (!listeningForKey && feature instanceof AntiVanishFeature) {
			hint = "Click player list to search and choose";
		}

		hint = textRenderer.trimToWidth(hint, panelWidth - PADDING * 2);
		context.drawTextWithShadow(textRenderer, Text.literal(hint), x + PADDING, footerY,
				GuiColors.withAlpha(GuiTheme.PLACEHOLDER, alpha));
	}

	private static void drawEnumDropdown(DrawContext context, TextRenderer textRenderer,
			List<ConfigValue<?>> settings, ConfigValue<?> dropdownSetting, int x, int panelTop,
			int panelWidth, int panelHeight, int listTop, int scroll, double mouseX, double mouseY, float alpha) {
		if (dropdownSetting == null || !dropdownSetting.enumSetting()) {
			return;
		}
		int index = settings.indexOf(dropdownSetting);
		if (index < 0 || !(dropdownSetting.value() instanceof Enum<?> selected)) {
			return;
		}
		Object[] options = selected.getDeclaringClass().getEnumConstants();
		int rowTop = listTop + index * ROW_HEIGHT - scroll;
		if (rowTop + ROW_HEIGHT <= listTop || rowTop >= panelTop + panelHeight - FOOTER_HEIGHT) {
			return;
		}
		int menuTop = dropdownTop(rowTop, panelTop, panelHeight, options.length);
		int menuHeight = dropdownHeight(options.length);
		GuiShapes.softShadow(context, x + PADDING, menuTop, panelWidth - PADDING * 2, menuHeight,
				GuiTheme.CORNER_RADIUS, GuiTheme.PANEL_SHADOW, 2, 1);
		GuiShapes.fillRounded(context, x + PADDING, menuTop, panelWidth - PADDING * 2, menuHeight,
				GuiTheme.CORNER_RADIUS, GuiTheme.PANEL_BACKGROUND);
		GuiShapes.strokeRounded(context, x + PADDING, menuTop, panelWidth - PADDING * 2, menuHeight,
				GuiTheme.CORNER_RADIUS, GuiColors.withAlpha(GuiTheme.PANEL_BORDER_ACTIVE, alpha));
		for (int option = 0; option < options.length; option++) {
			int optionTop = menuTop + option * ROW_HEIGHT;
			boolean hovered = mouseX >= x + PADDING && mouseX < x + panelWidth - PADDING
					&& mouseY >= optionTop && mouseY < optionTop + ROW_HEIGHT;
			Enum<?> value = (Enum<?>) options[option];
			if (value == selected || hovered) {
				GuiShapes.fillRounded(context, x + PADDING + 2, optionTop + 1,
						panelWidth - PADDING * 2 - 4, ROW_HEIGHT - 2, GuiTheme.CORNER_RADIUS,
						GuiColors.withAlpha(GuiTheme.ROW_HOVER, value == selected ? 1.0F : 0.6F));
			}
			String label = value.name().replace('_', ' ');
			context.drawTextWithShadow(textRenderer, Text.literal(label),
					x + PADDING + 7, optionTop + (ROW_HEIGHT - textRenderer.fontHeight) / 2,
					GuiColors.withAlpha(value == selected ? GuiTheme.ACCENT_BRIGHT
							: GuiTheme.PRIMARY_TEXT, alpha));
		}
	}

	private static String settingLabel(Feature feature, String key) {
		return settingLabel(key);
	}

	private static String settingLabel(String key) {
		StringBuilder label = new StringBuilder(key.length());
		boolean capitalize = true;

		for (int index = 0; index < key.length(); index++) {
			char character = key.charAt(index);
			if (character == '_' || character == '-') {
				label.append(' ');
				capitalize = true;
			} else {
				label.append(capitalize ? Character.toUpperCase(character) : character);
				capitalize = false;
			}
		}

		return label.toString();
	}

	/**
	 * Draws the slider of a setting that has a range.
	 *
	 * <p>The track is a line, the part of it that is already set is filled with the accent
	 * colour, and the knob shows where the value sits.
	 *
	 * @param context      the draw context of the current frame
	 * @param setting      the setting the slider belongs to
	 * @param x            the left edge of the panel, in scaled GUI pixels
	 * @param rowTop       the top edge of the row the slider is in, in scaled GUI pixels
	 * @param alpha        the opacity of the panel, from {@code 0} to {@code 1}
	 */
	private static void drawSlider(DrawContext context, ConfigValue<?> setting, int x, int panelWidth,
			int rowTop, float alpha) {
		int left = sliderLeft(x);
		int right = sliderRight(x, panelWidth);
		int top = sliderTop(rowTop);
		int middle = top + SLIDER_HEIGHT / 2;

		GuiShapes.fillRounded(context, left, middle - 1, right - left, 2, 1,
				GuiColors.withAlpha(GuiTheme.TOGGLE_OFF_TRACK, alpha));

		double fraction = setting.sliderFraction();
		int filled = left + (int) Math.round((right - left) * fraction);

		if (filled > left) {
			GuiShapes.fillRounded(context, left, middle - 1, filled - left, 2, 1,
					GuiColors.withAlpha(GuiTheme.ACCENT, alpha));
		}

		int knobX = left + (int) Math.round((right - left) * fraction);
		int knobY = middle - SLIDER_KNOB / 2;

		GuiShapes.fillRounded(context, knobX - SLIDER_KNOB / 2, knobY, SLIDER_KNOB, SLIDER_KNOB,
				SLIDER_KNOB / 2, GuiColors.withAlpha(GuiTheme.PRIMARY_TEXT, alpha));
	}
}
