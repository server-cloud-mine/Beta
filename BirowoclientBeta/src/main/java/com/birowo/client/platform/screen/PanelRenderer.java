package com.birowo.client.platform.screen;

import java.util.List;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import com.birowo.client.core.gui.GuiHost;
import com.birowo.client.core.gui.GuiColors;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.core.gui.FeatureVisual;
import com.birowo.client.core.feature.Feature;

/**
 * Draws the panels of the interface.
 *
 * <p>The renderer holds no state of its own: everything it needs is passed in, so that a frame is
 * a pure function of the state of the client.
 */
public final class PanelRenderer {
	private static final long CARET_BLINK_NANOS = 530_000_000L;
	private static final String NO_FEATURES = "No features";

	private final DrawContext context;
	private final TextRenderer textRenderer;
	private final GuiHost host;
	private final double mouseX;
	private final double mouseY;

	/**
	 * @param context      the draw context of the current frame
	 * @param textRenderer the font of the client
	 * @param host         the source of the features and of their appearance
	 * @param mouseX       the horizontal position of the cursor, in scaled GUI pixels
	 * @param mouseY       the vertical position of the cursor, in scaled GUI pixels
	 */
	public PanelRenderer(DrawContext context, TextRenderer textRenderer, GuiHost host, double mouseX, double mouseY) {
		this.context = context;
		this.textRenderer = textRenderer;
		this.host = host;
		this.mouseX = mouseX;
		this.mouseY = mouseY;
	}

	/**
	 * Draws the text and item icon over a category panel rendered by NanoVG.
	 *
	 * @param box the panel to draw
	 */
	public void drawCategoryPanelLabels(PanelBox box, Feature settingsFeature) {
		float alpha = box.open();
		int headerHeight = box.sw(GuiTheme.PANEL_HEADER_HEIGHT);

		int iconSize = box.sw(GuiTheme.CATEGORY_ICON_SIZE);
		int iconY = box.y() + (headerHeight - iconSize) / 2;
		int titleColor = headerColor(box, headerHeight);
		int padding = box.sw(GuiTheme.PANEL_PADDING);

		int chevronX = box.x() + box.width() - box.sw(GuiTheme.PANEL_PADDING + GuiTheme.ICON_SIZE);
		int categoryIconX = chevronX - box.sw(GuiTheme.ICON_GAP + GuiTheme.CATEGORY_ICON_SIZE);
		CategoryIcons.draw(context, box.category(), categoryIconX, iconY, box.scale(), alpha);
		int titleX = box.x() + padding;
		int titleRight = categoryIconX - box.sw(GuiTheme.ICON_GAP);
		int titleWidth = Math.max(0, titleRight - titleX);
		String title = textRenderer.trimToWidth(box.category().displayName(), titleWidth);
		if (!title.equals(box.category().displayName()) && titleWidth >= textRenderer.getWidth("...")) {
			title = textRenderer.trimToWidth(box.category().displayName(),
					titleWidth - textRenderer.getWidth("...")) + "...";
		}
		context.drawTextWithShadow(textRenderer, Text.literal(title),
				titleX,
				box.y() + (headerHeight - textRenderer.fontHeight) / 2, titleColor);

		GuiIcon chevron = box.state().collapseAmount() > 0.5F ? GuiIcon.COLLAPSED : GuiIcon.EXPANDED;
		int chevronY = box.y() + (headerHeight - box.sw(GuiTheme.ICON_SIZE)) / 2;
		chevron.draw(context, chevronX, chevronY, titleColor);

		if (box.bodyHeight() <= 0) {
			return;
		}

		int bodyTop = box.y() + headerHeight + 1;
		int bodyBottom = bodyTop + box.sw(box.bodyHeight());
		int rowHeight = box.sw(GuiTheme.ROW_HEIGHT);
		int scroll = Math.round(box.state().scroll() * box.scale());

		context.enableScissor(box.x() + 1, bodyTop, box.x() + box.width() - 1, bodyBottom);

		List<Feature> features = box.features();

		// A row that is scrolled out of sight is not under the cursor any more, so its highlight
		// has to be taken away.
		for (Feature feature : features) {
			host.visualFor(feature).setHovered(false);
		}

		for (int index = 0; index < features.size(); index++) {
			int rowTop = bodyTop + index * rowHeight - scroll;

			if (rowTop + rowHeight <= bodyTop || rowTop >= bodyBottom) {
				continue;
			}

			drawFeatureRowLabel(box, features.get(index), rowTop, rowHeight, alpha, settingsFeature);
		}

		context.disableScissor();

		if (features.isEmpty()) {
			context.drawTextWithShadow(textRenderer, Text.literal(NO_FEATURES),
					box.x() + (box.width() - textRenderer.getWidth(NO_FEATURES)) / 2,
					bodyTop + box.sw(GuiTheme.PANEL_PADDING), GuiColors.withAlpha(GuiTheme.PLACEHOLDER, alpha));
		}
	}

	/**
	 * Draws text and the search glyph over a search panel rendered by NanoVG.
	 *
	 * @param box          the panel to draw
	 * @param query        the text that has been typed into the search field
	 * @param cursor       the position of the caret within the text
	 * @param focused      whether the search field has focus
	 * @param results      the features that match the query
	 * @param resultsAlpha the animated opacity of the result list
	 */
	public void drawSearchPanelLabels(PanelBox box, String query, int cursor, boolean focused, List<Feature> results,
			float resultsAlpha) {
		float alpha = box.open();
		int headerHeight = box.sw(GuiTheme.PANEL_HEADER_HEIGHT);

		int iconSize = box.sw(GuiTheme.ICON_SIZE);
		int titleColor = headerColor(box, headerHeight);

		GuiIcon.SEARCH.draw(context, box.x() + box.sw(GuiTheme.PANEL_PADDING),
				box.y() + (headerHeight - iconSize) / 2, titleColor);
		context.drawTextWithShadow(textRenderer, Text.literal("Search"),
				box.x() + box.sw(GuiTheme.PANEL_PADDING) + iconSize + box.sw(GuiTheme.ICON_GAP),
				box.y() + (headerHeight - textRenderer.fontHeight) / 2, titleColor);

		if (box.bodyHeight() <= 0) {
			return;
		}

		int bodyTop = box.y() + headerHeight + 1;
		int bodyBottom = bodyTop + box.sw(box.bodyHeight());
		int padding = box.sw(GuiTheme.PANEL_PADDING);
		int fieldTop = bodyTop + padding;
		int fieldHeight = box.sw(GuiTheme.SEARCH_FIELD_HEIGHT);

		context.enableScissor(box.x() + 1, bodyTop, box.x() + box.width() - 1, bodyBottom);

		drawSearchField(box.x() + padding, fieldTop, fieldHeight, query, cursor, focused, alpha);

		int listTop = fieldTop + fieldHeight + padding;
		int rowHeight = box.sw(GuiTheme.SEARCH_ROW_HEIGHT);

		for (int index = 0; index < results.size(); index++) {
			int rowTop = listTop + index * rowHeight;

			if (rowTop + rowHeight > bodyBottom) {
				break;
			}

			Feature feature = results.get(index);

			int textColor = GuiColors.lerp(GuiTheme.SECONDARY_TEXT, GuiTheme.ACCENT,
					host.visualFor(feature).toggleAmount());
			textColor = GuiColors.withAlpha(textColor, resultsAlpha * alpha);

			int categoryColor = GuiColors.withAlpha(GuiTheme.PLACEHOLDER, resultsAlpha * alpha);
			int textY = rowTop + (rowHeight - textRenderer.fontHeight) / 2;

			String name = feature.displayName();
			String category = feature.category().displayName();
			int categoryWidth = textRenderer.getWidth(category);
			context.drawTextWithShadow(textRenderer, Text.literal(name),
					box.x() + padding, textY, textColor);
			context.drawTextWithShadow(textRenderer, Text.literal(category),
					box.x() + box.width() - padding - categoryWidth, textY, categoryColor);
		}

		context.disableScissor();
	}

	private int headerColor(PanelBox box, int headerHeight) {
		boolean hovered = box.contains(mouseX, mouseY) && mouseY < box.y() + headerHeight;
		return GuiColors.withAlpha(hovered ? GuiTheme.PRIMARY_TEXT : GuiTheme.SECONDARY_TEXT, box.open());
	}

	private void drawFeatureRowLabel(PanelBox box, Feature feature, int rowTop, int rowHeight, float alpha,
			Feature settingsFeature) {
		FeatureVisual visual = host.visualFor(feature);
		boolean hovered = box.contains(mouseX, mouseY) && mouseY >= rowTop && mouseY < rowTop + rowHeight;

		visual.setHovered(hovered);

		float textProgress = Math.max(visual.toggleAmount() * 0.85F, visual.hoverAmount() * 0.45F);
		int textColor = GuiColors.lerp(GuiTheme.SECONDARY_TEXT, GuiTheme.ACCENT_BRIGHT, textProgress);
		textColor = GuiColors.withAlpha(textColor, alpha);

		int textX = box.x() + box.sw(GuiTheme.PANEL_PADDING + 4);
		int textY = rowTop + (rowHeight - textRenderer.fontHeight) / 2;
		int availableWidth = box.width() - box.sw(GuiTheme.PANEL_PADDING * 2 + 4 + GuiTheme.TOGGLE_WIDTH);
		String name = textRenderer.trimToWidth(feature.displayName(), Math.max(1, availableWidth));
		context.drawTextWithShadow(textRenderer, Text.literal(name), textX, textY, textColor);
	}

	private void drawSearchField(int x, int y, int height, String query, int cursor, boolean focused, float alpha) {
		int textX = x + 5;
		int textY = y + (height - textRenderer.fontHeight) / 2;
		int textColor = GuiColors.withAlpha(focused ? GuiTheme.PRIMARY_TEXT : GuiTheme.SECONDARY_TEXT, alpha);

		if (query.isEmpty()) {
			context.drawTextWithShadow(textRenderer, Text.literal("Search features..."), textX, textY,
					GuiColors.withAlpha(GuiTheme.PLACEHOLDER, alpha));
		} else {
			context.drawTextWithShadow(textRenderer, Text.literal(query), textX, textY, textColor);
		}

		if (!focused || !caretVisible()) {
			return;
		}

		int caretX = textX + textRenderer.getWidth(query.substring(0, Math.min(cursor, query.length())));
		GuiShapes.fillRect(context, caretX, textY, 1, textRenderer.fontHeight, textColor);
	}

	private boolean caretVisible() {
		return (System.nanoTime() / CARET_BLINK_NANOS) % 2L == 0L;
	}
}
