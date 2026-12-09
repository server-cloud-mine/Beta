package com.birowo.client.platform.screen;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.GameOptions;
import net.minecraft.text.Text;

import com.birowo.client.core.config.ItemListSetting;
import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.gui.GuiHost;
import com.birowo.client.core.gui.GuiColors;
import com.birowo.client.core.gui.GuiPanelIds;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.core.gui.FeatureVisual;
import com.birowo.client.core.gui.PanelState;
import com.birowo.client.core.gui.Tween;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.features.client.ClientHudFeature;
import com.birowo.client.features.misc.AntiVanishFeature;
import com.birowo.client.platform.keybind.KeyBindManager;
import com.birowo.client.platform.render.HudRenderable;
import com.birowo.client.platform.sound.FeatureToggleSound;

/**
 * The interface of the client.
 *
 * <p>The screen owns nothing that must outlive it: the category expansion state and features are
 * reached through the host. Every animation is driven by elapsed time, so the interface looks the
 * same at any frame rate.
 */
public final class ClickGuiScreen extends Screen {
	private static final String TITLE = "Birowo";

	/**
	 * The longest frame the animations may be advanced by, in seconds. A long stall must not make
	 * the interface jump.
	 */
	private static final float MAX_FRAME_SECONDS = 0.1F;

	/**
	 * The narrowest dropdown used when the available screen width is unusually small.
	 */
	private static final int MIN_PANEL_WIDTH = 88;
	private static final int MAX_PANEL_WIDTH = GuiTheme.PANEL_WIDTH;

	/**
	 * The gap between two dropdowns.
	 */
	private static final int DROPDOWN_GAP = 6;

	private static final int SIDEBAR_X = 8;
	private static final int SIDEBAR_Y = 8;
	private static final int SIDEBAR_WIDTH = 96;
	private static final int MAIN_LEFT = SIDEBAR_X + SIDEBAR_WIDTH + 12;

	/**
	 * How close a panel has to be to invisible before the interface is taken down.
	 */
	private static final float CLOSED_THRESHOLD = 0.001F;

	/**
	 * The padding inside the tooltip, in scaled GUI pixels.
	 */
	private static final int TOOLTIP_PADDING = 5;

	private final GuiHost host;
	private final KeyBindManager keyBindManager;
	private final ClientHudFeature clientHud;
	private final Map<FeatureCategory, PanelBox> categoryBoxes = new EnumMap<>(FeatureCategory.class);
	private final List<PanelBox> panelOrder = new ArrayList<>();
	private final Map<PanelBox, Integer> rowBodyLimits = new java.util.IdentityHashMap<>();
	private final PanelBox searchBox;
	private final PanelState settingsPanelState;
	private final NanoVGPanelRenderer nanoVGPanelRenderer = new NanoVGPanelRenderer();

	private final StringBuilder query = new StringBuilder();
	private final List<Feature> results = new ArrayList<>();
	private final List<Feature> matches = new ArrayList<>();
	private final Tween resultsAlpha = new Tween(0.0F);
	private final Tween settingsAlpha = new Tween(0.0F);

	private boolean queryFocused;
	private boolean searchOpen;
	private int queryCursor;
	private boolean resultsDirty = true;
	private Feature settingsFeature;
	private Feature listeningForKey;
	private ConfigValue<?> dropdownSetting;
	private ConfigValue<?> editingSetting;
	private final StringBuilder editingText = new StringBuilder();
	private float settingsScroll;

	/**
	 * The setting whose slider is being dragged, if one is.
	 */
	private ConfigValue<?> draggedSlider;

	private double mouseX;
	private double mouseY;
	private Feature hoveredModule;
	private PanelBox draggingPanel;
	private double dragOffsetX;
	private double dragOffsetY;
	private boolean draggingSettingsPanel;
	private double settingsDragOffsetX;
	private double settingsDragOffsetY;
	private boolean settingsPanelMoved;
	private boolean panelMoved;
	private long previousFrameNanos;
	private boolean closing;
	private boolean opened;

	private final Tween menuScroll = new Tween(0.0F);
	private int menuWidth;
	private int menuContentHeight;
	private int searchBodyLimit = Integer.MAX_VALUE;

	/**
	 * @param client the client the interface is drawn for
	 * @param host   the source of the features and of the panel layout
	 */
	public ClickGuiScreen(MinecraftClient client, GuiHost host, KeyBindManager keyBindManager) {
		super(client, client.textRenderer, Text.literal(TITLE));
		this.host = host;
		this.keyBindManager = keyBindManager;
		this.settingsPanelState = panelFor(GuiPanelIds.SETTINGS);
		this.clientHud = host.features().stream()
				.filter(ClientHudFeature.class::isInstance)
				.map(ClientHudFeature.class::cast)
				.findFirst()
				.orElse(null);

		for (FeatureCategory category : FeatureCategory.values()) {
			PanelBox box = new PanelBox(panelFor(GuiPanelIds.forCategory(category)), category);
			categoryBoxes.put(category, box);
			panelOrder.add(box);
			if (!box.state().visible()) {
				box.state().setCollapsed(true);
			}
			box.state().setVisible(true);
		}

		searchBox = new PanelBox(panelFor(GuiPanelIds.SEARCH), null);

		for (Feature feature : host.features()) {
			PanelBox box = categoryBoxes.get(feature.category());

			if (box != null) {
				box.features().add(feature);
			}
		}
	}

	private PanelState panelFor(String id) {
		for (PanelState panel : host.panels()) {
			if (panel.id().equals(id)) {
				return panel;
			}
		}

		throw new IllegalStateException("The interface has no panel with the identifier " + id);
	}

	@Override
	public void init() {
		releaseMovementKeys();
		layout();
		for (PanelBox box : categoryBoxes.values()) {
			box.state().restartOpen();
		}
		searchBox.state().close();
		host.onGuiLayoutChanged();
	}

	/**
	 * Uses a lightweight in-world tint instead of Minecraft's menu blur.
	 *
	 * <p>Minecraft 1.21.11 permits one blur operation per frame. Some HUD and screen mixins can
	 * already request that operation, so calling the inherited menu-background implementation
	 * here may throw or break a different screen. The panels draw their own backdrop and shadow,
	 * therefore this screen does not need the global blur pass.
	 */
	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		if (client.world == null) {
			renderPanoramaBackground(context, delta);
		} else {
			renderInGameBackground(context);
		}
	}

	/**
	 * Lets go of the keys that move the player.
	 *
	 * <p>The game keeps running while the interface is open, so a key that is held down would
	 * walk the player away while they are looking at the interface.
	 */
	private void releaseMovementKeys() {
		GameOptions options = client.options;

		options.forwardKey.setPressed(false);
		options.backKey.setPressed(false);
		options.leftKey.setPressed(false);
		options.rightKey.setPressed(false);
		options.jumpKey.setPressed(false);
		options.sneakKey.setPressed(false);
		options.sprintKey.setPressed(false);
	}

	/**
	 * Arranges unplaced categories as a responsive, scrollable grid.
	 *
	 * <p>Panels with a saved or dragged position remain independent of the default layout.
	 */
	private void layout() {
		int availableWidth = Math.max(MIN_PANEL_WIDTH, width - MAIN_LEFT - GuiTheme.EDGE_MARGIN);
		int longestFeatureName = host.features().stream()
				.mapToInt(feature -> textRenderer.getWidth(feature.displayName()))
				.max()
				.orElse(0);
		int widthForFeatureNames = longestFeatureName
				+ GuiTheme.PANEL_PADDING * 2 + 4 + GuiTheme.TOGGLE_WIDTH + 8;
		menuWidth = Math.max(MIN_PANEL_WIDTH,
				Math.min(Math.min(Math.max(GuiTheme.PANEL_WIDTH, widthForFeatureNames), MAX_PANEL_WIDTH),
						availableWidth));
		rowBodyLimits.clear();

		if (searchOpen) {
			int top = GuiTheme.EDGE_MARGIN;
			searchBodyLimit = Math.max(0, height - GuiTheme.EDGE_MARGIN * 2 - GuiTheme.PANEL_HEADER_HEIGHT);
			searchBox.state().snapTo(MAIN_LEFT, top - Math.round(menuScroll.value()));
			menuContentHeight = GuiTheme.PANEL_HEADER_HEIGHT + searchBodyLimit;
		} else {
			int panelCount = categoryBoxes.size();
			int panelsPerRow = Math.max(1, Math.min(panelCount,
					(availableWidth + GuiTheme.PANEL_GAP) / (menuWidth + GuiTheme.PANEL_GAP)));
			int rowCount = (panelCount + panelsPerRow - 1) / panelsPerRow;
			int[] rowHeights = new int[rowCount];
			List<PanelBox> boxes = new ArrayList<>(categoryBoxes.values());

			for (int index = 0; index < boxes.size(); index++) {
				PanelBox box = boxes.get(index);
				int bodyContentHeight = Math.max(0, contentHeight(box) - GuiTheme.PANEL_HEADER_HEIGHT);
				int visibleHeight = bodyContentHeight;
				rowBodyLimits.put(box, visibleHeight);
				int animatedBodyHeight = Math.round(visibleHeight * (1.0F - box.state().collapseAmount()));
				int row = index / panelsPerRow;
				rowHeights[row] = Math.max(rowHeights[row], GuiTheme.PANEL_HEADER_HEIGHT + animatedBodyHeight);
			}

			int top = GuiTheme.EDGE_MARGIN;
			for (int row = 0; row < rowCount; row++) {
				for (int column = 0; column < panelsPerRow; column++) {
					int index = row * panelsPerRow + column;
					if (index >= boxes.size()) {
						break;
					}

					PanelBox box = boxes.get(index);
					box.state().layoutToDefault(
							MAIN_LEFT + column * (menuWidth + GuiTheme.PANEL_GAP),
							top - Math.round(menuScroll.value()));
				}

				top += rowHeights[row] + GuiTheme.PANEL_GAP;
			}

			menuContentHeight = Math.max(0, top - GuiTheme.EDGE_MARGIN - GuiTheme.PANEL_GAP);
		}

		int viewportHeight = Math.max(0, height - GuiTheme.EDGE_MARGIN * 2);
		float maximumScroll = Math.max(0, menuContentHeight - viewportHeight);
		menuScroll.target(clamp(menuScroll.target(), 0.0F, maximumScroll));
		layoutSettingsPanel();

		// The panels are only seen to appear when the interface is opened for the first time. A
		// window that is resized later keeps its expanded categories.
		if (!opened) {
			opened = true;

			for (PanelBox box : categoryBoxes.values()) {
				box.state().restartOpen();
			}
		}
	}

	/**
	 * @param box the panel to measure
	 * @return the height of the content of the panel, in scaled GUI pixels
	 */
	private int contentHeight(PanelBox box) {
		if (box == searchBox) {
			return GuiTheme.PANEL_HEADER_HEIGHT + GuiTheme.PANEL_PADDING * 2 + GuiTheme.SEARCH_FIELD_HEIGHT;
		}

		return GuiTheme.PANEL_HEADER_HEIGHT + GuiTheme.PANEL_PADDING * 2 + box.features().size() * GuiTheme.ROW_HEIGHT;
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		long now = System.nanoTime();
		float elapsed = previousFrameNanos == 0L ? 0.0F : (now - previousFrameNanos) / 1_000_000_000.0F;
		previousFrameNanos = now;

		this.mouseX = mouseX;
		this.mouseY = mouseY;

		advance(Math.min(elapsed, MAX_FRAME_SECONDS));
		layout();

		drawPanels(context);
		if (settingsFeature != null) {
			drawSettings(context);
		}
		drawSidebar(context);

		if (closing && allClosed()) {
			host.onGuiClosed();
			super.close();
		}
	}

	private void drawPanels(DrawContext context) {
		GuiShapes.fillRect(context, 0, 0, width, height, GuiTheme.BACKDROP);

		List<PanelBox> visiblePanels = new ArrayList<>();

		for (PanelBox box : panelOrder) {
			if (searchOpen) {
				continue;
			}
			prepareCategory(box);
			visiblePanels.add(box);
		}

		nanoVGPanelRenderer.render(visiblePanels, host, clientHud, settingsFeature, mouseX, mouseY,
				width, height, (float) client.getWindow().getScaleFactor());

		PanelRenderer renderer = new PanelRenderer(context, textRenderer, host, mouseX, mouseY);
		for (PanelBox box : visiblePanels) {
			renderer.drawCategoryPanelLabels(box, settingsFeature);
		}

		if (searchOpen) {
			prepareSearch();
			nanoVGPanelRenderer.renderSearch(searchBox, results, resultsAlpha.value(), queryFocused,
					mouseX, mouseY, width, height, (float) client.getWindow().getScaleFactor());
			renderer.drawSearchPanelLabels(searchBox, query.toString(), queryCursor, queryFocused, results,
					resultsAlpha.value());
		}

		updateHoveredModule();
		drawTooltip(context);
	}

	private void updateHoveredModule() {
		Feature hovered = null;
		if (searchOpen) {
			hovered = searchResultAt(searchBox, mouseX, mouseY);
		} else if (settingsFeature == null) {
			PanelBox box = boxAt(mouseX, mouseY);
			if (box != null) {
				hovered = featureAt(box, mouseX, mouseY);
			}
		}

		if (hovered != hoveredModule && hovered != null) {
			FeatureToggleSound.playModuleHover();
		}
		hoveredModule = hovered;
	}

	private void drawSettings(DrawContext context) {
		int maximumHeight = settingsMaximumHeight();
		int x = settingsPanelX();
		int y = settingsPanelY();
		int panelWidth = settingsPanelWidth();

		SettingsPanel.draw(context, textRenderer, settingsFeature, settingsFeature.visibleSettingValues(),
				keyBindManager.featureBindingName(settingsFeature), listeningForKey == settingsFeature,
				editingSetting, editingText.toString(), dropdownSetting,
				x, y, panelWidth, maximumHeight, Math.round(settingsScroll),
				mouseX, mouseY, settingsAlpha.value());
	}

	private void drawSidebar(DrawContext context) {
		int sidebarHeight = Math.max(1, height - SIDEBAR_Y * 2);
		int logoY = SIDEBAR_Y + (height < 240 ? 6 : 14);
		int logoSize = height < 240 ? 20 : 24;

		int searchY = searchNavigationY();
		int categoriesY = categoriesHeaderY();
		int rowHeight = navigationRowHeight();
		int allY = allNavigationY();
		int settingsY = settingsNavigationY();
		List<NanoVGPanelRenderer.NavigationRow> rows = new ArrayList<>();
		rows.add(new NanoVGPanelRenderer.NavigationRow(searchY, rowHeight, searchOpen));
		for (FeatureCategory category : FeatureCategory.values()) {
			rows.add(new NanoVGPanelRenderer.NavigationRow(categoryNavigationY(category), rowHeight,
					!categoryBoxes.get(category).state().collapsed() && !searchOpen));
		}
		rows.add(new NanoVGPanelRenderer.NavigationRow(allY, rowHeight,
				allCategoriesExpanded() && !searchOpen));
		rows.add(new NanoVGPanelRenderer.NavigationRow(settingsY, rowHeight,
				!categoryBoxes.get(FeatureCategory.CLIENT).state().collapsed() && !searchOpen));
		rows.add(new NanoVGPanelRenderer.NavigationRow(settingsY + rowHeight, rowHeight, false));
		List<Integer> separators = List.of(searchY + rowHeight + 3, settingsY - 5);
		nanoVGPanelRenderer.renderSidebar(SIDEBAR_X, SIDEBAR_Y, SIDEBAR_WIDTH, sidebarHeight,
				rows, separators, mouseX, mouseY, width, height, (float) client.getWindow().getScaleFactor());

		float logoScale = (SIDEBAR_WIDTH - 24.0F) / LogoPainter.LOGO_WIDTH;
		int logoHeight = Math.round(LogoPainter.LOGO_HEIGHT * logoScale);
		LogoPainter.draw(context, SIDEBAR_X + 12, logoY + (logoSize - logoHeight) / 2, logoScale, 1.0F);

		drawNavigationRow(context, searchY, "Search", GuiIcon.SEARCH, searchOpen);

		context.drawTextWithShadow(textRenderer, Text.literal("CATEGORIES"),
				SIDEBAR_X + 12, categoriesY, GuiTheme.PLACEHOLDER);
		int rowY = categoryNavigationY(FeatureCategory.values()[0]);
		for (FeatureCategory category : FeatureCategory.values()) {
			drawCategoryNavigationRow(context, rowY, category);
			rowY += navigationRowHeight();
		}
		drawNavigationRow(context, allNavigationY(), "All", GuiIcon.ALL,
				allCategoriesExpanded());

		drawNavigationRow(context, settingsY, "Settings", GuiIcon.SETTINGS,
				!categoryBoxes.get(FeatureCategory.CLIENT).state().collapsed() && !searchOpen);
		drawNavigationRow(context, settingsY + rowHeight, "Reset", GuiIcon.REFRESH, false);
	}

	private int searchNavigationY() {
		return SIDEBAR_Y + (height < 240 ? 32 : height < 360 ? 38 : 50);
	}

	private int categoriesHeaderY() {
		return searchNavigationY() + navigationRowHeight() + (height < 240 ? 4 : height < 360 ? 7 : 14);
	}

	private int categoryNavigationY(FeatureCategory category) {
		return categoriesHeaderY() + (height < 240 ? 5 : 9) + category.ordinal() * navigationRowHeight();
	}

	private int allNavigationY() {
		return categoriesHeaderY() + (height < 240 ? 5 : 9)
				+ FeatureCategory.values().length * navigationRowHeight() + 1;
	}

	private int settingsNavigationY() {
		int sidebarHeight = Math.max(1, height - SIDEBAR_Y * 2);
		return SIDEBAR_Y + sidebarHeight - 2 * navigationRowHeight() - (height < 240 ? 2 : 7);
	}

	private int navigationRowHeight() {
		return height < 240 ? 12 : height < 360 ? 17 : 23;
	}

	private void handleSidebarClick(double y) {
		if (y >= searchNavigationY() && y < searchNavigationY() + navigationRowHeight()) {
			searchOpen = true;
			queryFocused = true;
			searchBox.state().open();
			layout();
			return;
		}

		int settingsY = settingsNavigationY();
		if (y >= settingsY && y < settingsY + navigationRowHeight()) {
			showCategory(FeatureCategory.CLIENT);
			return;
		}
		if (y >= settingsY + navigationRowHeight()
				&& y < settingsY + navigationRowHeight() * 2) {
			resetLayout();
			return;
		}

		for (FeatureCategory category : FeatureCategory.values()) {
			int rowY = categoryNavigationY(category);
			if (y >= rowY && y < rowY + navigationRowHeight()) {
				selectCategory(category);
				return;
			}
		}

		int allY = allNavigationY();
		if (y >= allY && y < allY + navigationRowHeight()) {
			showAllCategories();
			return;
		}
	}

	private void selectCategory(FeatureCategory category) {
		searchOpen = false;
		queryFocused = false;
		searchBox.state().close();
		PanelBox box = categoryBoxes.get(category);
		box.state().toggleCollapsed();
		layout();
		host.onGuiLayoutChanged();
	}

	private void showCategory(FeatureCategory category) {
		searchOpen = false;
		queryFocused = false;
		searchBox.state().close();
		PanelState state = categoryBoxes.get(category).state();
		state.setVisible(true);
		state.setCollapsed(false);
		state.open();
		layout();
		host.onGuiLayoutChanged();
	}

	private void showAllCategories() {
		searchOpen = false;
		queryFocused = false;
		searchBox.state().close();
		for (PanelBox box : categoryBoxes.values()) {
			box.state().setVisible(true);
			box.state().setCollapsed(false);
			box.state().open();
		}
		layout();
		host.onGuiLayoutChanged();
	}

	private void resetLayout() {
		for (PanelBox box : categoryBoxes.values()) {
			box.state().clearPlacement();
			box.state().setVisible(true);
			box.state().setCollapsed(false);
			box.state().restartOpen();
		}
		searchBox.state().clearPlacement();
		settingsPanelState.clearPlacement();
		searchOpen = false;
		queryFocused = false;
		searchBox.state().close();
		opened = false;
		layout();
		host.onGuiLayoutChanged();
	}

	private void drawCategoryNavigationRow(DrawContext context, int y, FeatureCategory category) {
		boolean selected = !categoryBoxes.get(category).state().collapsed() && !searchOpen;
		boolean hovered = isNavigationHovered(y);
		int iconSize = Math.round(CategoryIcons.ITEM_SIZE * 0.7F);
		CategoryIcons.draw(context, category, SIDEBAR_X + 10, y + (navigationRowHeight() - iconSize) / 2,
				0.7F, 1.0F);
		String label = textRenderer.trimToWidth(category.displayName(), SIDEBAR_WIDTH - 44);
		context.drawTextWithShadow(textRenderer, Text.literal(label),
				SIDEBAR_X + 34, y + (navigationRowHeight() - textRenderer.fontHeight) / 2,
				selected || hovered ? GuiTheme.PRIMARY_TEXT : GuiTheme.SECONDARY_TEXT);
	}

	private void drawNavigationRow(DrawContext context, int y, String label, GuiIcon icon, boolean selected) {
		boolean hovered = isNavigationHovered(y);
		icon.draw(context, SIDEBAR_X + 12, y + (navigationRowHeight() - GuiTheme.ICON_SIZE) / 2,
				selected || hovered ? GuiTheme.ACCENT_BRIGHT : GuiTheme.SECONDARY_TEXT);
		context.drawTextWithShadow(textRenderer, Text.literal(label),
				SIDEBAR_X + 31, y + (navigationRowHeight() - textRenderer.fontHeight) / 2,
				selected || hovered ? GuiTheme.PRIMARY_TEXT : GuiTheme.SECONDARY_TEXT);
	}

	private boolean isNavigationHovered(int y) {
		return mouseX >= SIDEBAR_X + 4 && mouseX < SIDEBAR_X + SIDEBAR_WIDTH - 4
				&& mouseY >= y && mouseY < y + navigationRowHeight();
	}

	private boolean allCategoriesExpanded() {
		for (PanelBox box : categoryBoxes.values()) {
			if (box.state().collapsed()) {
				return false;
			}
		}
		return true;
	}

	private int settingsPanelX() {
		return settingsPanelState.x();
	}

	private int settingsPanelWidth() {
		return Math.max(1, Math.min(SettingsPanel.WIDTH, width - GuiTheme.EDGE_MARGIN * 2));
	}

	private int settingsMaximumHeight() {
		return Math.max(SettingsPanel.HEADER_HEIGHT + SettingsPanel.FOOTER_HEIGHT + 24,
				height - GuiTheme.EDGE_MARGIN * 2);
	}

	private int settingsPanelY() {
		return settingsPanelState.y();
	}

	private int settingsPanelHeight() {
		int rows = SettingsPanel.rowCount(settingsFeature, settingsFeature.visibleSettingValues().size());
		return SettingsPanel.height(rows, textRenderer.fontHeight, settingsMaximumHeight());
	}

	private void layoutSettingsPanel() {
		if (settingsFeature == null) {
			return;
		}

		int maxX = Math.max(GuiTheme.EDGE_MARGIN, width - settingsPanelWidth() - GuiTheme.EDGE_MARGIN);
		int maxY = Math.max(GuiTheme.EDGE_MARGIN, height - settingsPanelHeight() - GuiTheme.EDGE_MARGIN);
		if (!settingsPanelState.placed()) {
			settingsPanelState.layoutToDefault(
					Math.max(GuiTheme.EDGE_MARGIN, (width - settingsPanelWidth()) / 2),
					Math.max(GuiTheme.EDGE_MARGIN, (height - settingsPanelHeight()) / 2));
			return;
		}

		int x = clamp(settingsPanelState.restingX(), GuiTheme.EDGE_MARGIN, maxX);
		int y = clamp(settingsPanelState.restingY(), GuiTheme.EDGE_MARGIN, maxY);
		if (x != settingsPanelState.restingX() || y != settingsPanelState.restingY()) {
			settingsPanelState.moveTo(x, y);
		}
	}

	/**
	 * Draws the description of the feature the cursor is over, next to the cursor.
	 *
	 * @param context the draw context of the current frame
	 */
	private void drawTooltip(DrawContext context) {
		Feature feature = hoveredFeature();

		if (feature == null) {
			return;
		}

		float alpha = host.visualFor(feature).hoverAmount();

		if (alpha < 0.05F) {
			return;
		}

		String description = feature.description();

		if (description.isEmpty()) {
			return;
		}

		int textWidth = textRenderer.getWidth(description);
		int boxWidth = textWidth + TOOLTIP_PADDING * 2;
		int boxHeight = textRenderer.fontHeight + TOOLTIP_PADDING;
		int x = (int) mouseX + 12;
		int y = (int) mouseY + 12;

		if (x + boxWidth > width - GuiTheme.EDGE_MARGIN) {
			x = (int) mouseX - boxWidth - 8;
		}

		if (y + boxHeight > height - GuiTheme.EDGE_MARGIN) {
			y = (int) mouseY - boxHeight - 8;
		}

		x = Math.max(GuiTheme.EDGE_MARGIN, x);
		y = Math.max(GuiTheme.EDGE_MARGIN, y);

		GuiShapes.fillRounded(context, x, y, boxWidth, boxHeight, 4,
				GuiColors.withAlpha(GuiTheme.TOOLTIP_BACKGROUND, alpha));
		GuiShapes.strokeRounded(context, x, y, boxWidth, boxHeight, 4,
				GuiColors.withAlpha(GuiTheme.TOOLTIP_BORDER, alpha));
		context.drawTextWithShadow(textRenderer, Text.literal(description), x + TOOLTIP_PADDING,
				y + TOOLTIP_PADDING / 2, GuiColors.withAlpha(GuiTheme.SECONDARY_TEXT, alpha));
	}

	/**
	 * @return the feature the cursor is over, or {@code null} if the cursor is over nothing
	 */
	private Feature hoveredFeature() {
		for (int index = panelOrder.size() - 1; index >= 0; index--) {
			PanelBox box = panelOrder.get(index);
			if (searchOpen) {
				continue;
			}

			Feature feature = featureAt(box, mouseX, mouseY);

			if (feature != null) {
				return feature;
			}
		}

		return searchResultAt(searchBox, mouseX, mouseY);
	}

	private void prepareCategory(PanelBox box) {
		int rows = box.features().size();
		int contentHeight = GuiTheme.PANEL_PADDING + rows * GuiTheme.ROW_HEIGHT + GuiTheme.PANEL_PADDING;
		int visibleHeight = Math.min(contentHeight, rowBodyLimits.getOrDefault(box, GuiTheme.MAX_BODY_HEIGHT));
		int bodyHeight = Math.round(visibleHeight * (1.0F - box.state().collapseAmount()));

		box.prepare(menuWidth, GuiTheme.PANEL_HEADER_HEIGHT + bodyHeight, contentHeight, visibleHeight,
				bodyHeight, box.state().openAmount());
	}

	private void prepareSearch() {
		int resultsHeight = results.isEmpty() ? 0 : results.size() * GuiTheme.SEARCH_ROW_HEIGHT;
		int contentHeight = GuiTheme.PANEL_PADDING + GuiTheme.SEARCH_FIELD_HEIGHT + GuiTheme.PANEL_PADDING
				+ resultsHeight + GuiTheme.PANEL_PADDING;
		int limit = searchBodyLimit;
		int visibleHeight = Math.min(contentHeight, limit);
		int bodyHeight = Math.round(visibleHeight * (1.0F - searchBox.state().collapseAmount()));

		searchBox.prepare(menuWidth, GuiTheme.PANEL_HEADER_HEIGHT + bodyHeight, contentHeight,
				visibleHeight, bodyHeight, searchBox.state().openAmount());
	}

	private void advance(float elapsed) {
		menuScroll.update(elapsed, 14.0F);

		for (PanelBox box : categoryBoxes.values()) {
			box.state().update(elapsed);
		}

		searchBox.state().update(elapsed);

		for (Feature feature : host.features()) {
			FeatureVisual visual = host.visualFor(feature);
			visual.setEnabled(feature.enabled());
			visual.update(elapsed);
		}

		resultsAlpha.update(elapsed);
		settingsAlpha.update(elapsed);
		settingsPanelState.update(elapsed);

		// The panel of the settings stays open until it has faded away.
		if (settingsFeature != null && settingsAlpha.target() <= 0.0F && settingsAlpha.settled()) {
			settingsFeature = null;
		}

		if (resultsDirty && resultsAlpha.settled()) {
			refreshResults();
		}

		if (resultsAlpha.settled() && resultsAlpha.value() <= 0.0F && !results.isEmpty()) {
			results.clear();
		}
	}

	private boolean allClosed() {
		for (PanelBox box : categoryBoxes.values()) {
			if (!box.state().openSettled() || box.state().openAmount() > CLOSED_THRESHOLD) {
				return false;
			}
		}

		return searchBox.state().openSettled() && searchBox.state().openAmount() <= CLOSED_THRESHOLD;
	}

	private void refreshResults() {
		matches.clear();

		String needle = query.toString().toLowerCase(Locale.ROOT);

		if (!needle.isEmpty()) {
			for (Feature feature : host.features()) {
				if (feature.displayName().toLowerCase(Locale.ROOT).contains(needle)
						|| feature.id().toLowerCase(Locale.ROOT).contains(needle)) {
					matches.add(feature);
				}
			}
		}

		resultsDirty = false;

		if (matches.isEmpty()) {
			// The list that is on screen fades away before it is taken down.
			resultsAlpha.target(0.0F);
			return;
		}

		results.clear();
		results.addAll(matches);
		resultsAlpha.set(0.0F);
		resultsAlpha.target(1.0F);
	}

	// Input ------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		double x = click.x();
		double y = click.y();

		if (x >= SIDEBAR_X && x < SIDEBAR_X + SIDEBAR_WIDTH
				&& y >= SIDEBAR_Y && y < height - SIDEBAR_Y) {
			handleSidebarClick(y);
			return true;
		}

		if (settingsFeature != null) {
			if (listeningForKey == settingsFeature) {
				keyBindManager.bindFeatureMouse(settingsFeature, click.button());
				listeningForKey = null;
				return true;
			}

			int visualTop = settingsPanelY() - SettingsPanel.slideOffset(settingsAlpha.value());
			if (click.x() >= settingsPanelX() && click.x() < settingsPanelX() + settingsPanelWidth()
					&& click.y() >= visualTop && click.y() < visualTop + SettingsPanel.HEADER_HEIGHT
					&& click.x() < settingsPanelX() + settingsPanelWidth() - 20
					&& click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
				draggingSettingsPanel = true;
				settingsPanelMoved = false;
				settingsDragOffsetX = settingsPanelX() - click.x();
				settingsDragOffsetY = settingsPanelY() - click.y();
				return true;
			}

			return clickSetting(click);
		}

		PanelBox box = boxAt(x, y);

		if (box == null) {
			queryFocused = false;

			// The interface covers the whole screen, so a click that lands on nothing is still
			// a click on the interface and not on the game.
			return true;
		}

		if (box == searchBox) {
			if (inSearchField(box, x, y)) {
				queryFocused = true;
				queryCursor = cursorAt(box, x);
				return true;
			}

			Feature result = searchResultAt(box, x, y);

			if (result != null) {
				handleFeatureClick(result, click.button(), doubled);
				return true;
			}
			if (inHeader(box, y)) {
				box.state().toggleCollapsed();
				layout();
				host.onGuiLayoutChanged();
				return true;
			}
		} else {
			if (inHeader(box, y)) {
				if (click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
					draggingPanel = box;
					dragOffsetX = box.state().x() - x;
					dragOffsetY = box.state().y() - y;
					panelMoved = false;
					panelOrder.remove(box);
					panelOrder.add(box);
				} else if (click.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
					box.state().toggleCollapsed();
					layout();
					host.onGuiLayoutChanged();
				}
				return true;
			}

			Feature feature = featureAt(box, x, y);

			if (feature != null) {
				if (click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && featureOptionsAt(box, x, y)) {
					openSettings(feature);
					return true;
				}
				handleFeatureClick(feature, click.button(), doubled);
				return true;
			}
		}

		queryFocused = false;
		return true;
	}

	@Override
	public boolean mouseReleased(Click click) {
		draggedSlider = null;
		if (draggingSettingsPanel && click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			if (settingsPanelMoved) {
				host.onGuiLayoutChanged();
			}
			draggingSettingsPanel = false;
			settingsPanelMoved = false;
			return true;
		}
		if (draggingPanel != null && click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			if (panelMoved) {
				host.onGuiLayoutChanged();
			}
			draggingPanel = null;
			panelMoved = false;
		}
		return true;
	}

	@Override
	public boolean mouseDragged(Click click, double deltaX, double deltaY) {
		if (draggingSettingsPanel && click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			int maxX = Math.max(GuiTheme.EDGE_MARGIN, width - settingsPanelWidth() - GuiTheme.EDGE_MARGIN);
			int maxY = Math.max(GuiTheme.EDGE_MARGIN, height - settingsPanelHeight() - GuiTheme.EDGE_MARGIN);
			int x = clamp((int) Math.round(click.x() + settingsDragOffsetX), GuiTheme.EDGE_MARGIN, maxX);
			int y = clamp((int) Math.round(click.y() + settingsDragOffsetY), GuiTheme.EDGE_MARGIN, maxY);
			settingsPanelState.moveTo(x, y);
			settingsPanelMoved = true;
			return true;
		}

		if (draggingPanel != null && click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			int maxX = Math.max(GuiTheme.EDGE_MARGIN, width - draggingPanel.width() - GuiTheme.EDGE_MARGIN);
			int panelHeight = GuiTheme.PANEL_HEADER_HEIGHT + draggingPanel.visibleHeight();
			int maxY = Math.max(GuiTheme.EDGE_MARGIN, height - panelHeight - GuiTheme.EDGE_MARGIN);
			int x = clamp((int) Math.round(click.x() + dragOffsetX), GuiTheme.EDGE_MARGIN, maxX);
			int y = clamp((int) Math.round(click.y() + dragOffsetY), GuiTheme.EDGE_MARGIN, maxY);
			draggingPanel.state().moveTo(x, y);
			panelMoved = true;
			return true;
		}

		// A slider that is being dragged follows the cursor.
		if (draggedSlider != null) {
			slideTo(draggedSlider, settingsPanelX(), click.x());
			return true;
		}

		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		if (settingsFeature != null && mouseX >= settingsPanelX()
				&& mouseX < settingsPanelX() + settingsPanelWidth()
				&& mouseY >= settingsPanelY()) {
			settingsScroll = clamp(settingsScroll - (float) vertical * SettingsPanel.ROW_HEIGHT,
					0.0F, maxSettingsScroll());
			return true;
		}

		float maximumScroll = Math.max(0, menuContentHeight - Math.max(0, height - GuiTheme.EDGE_MARGIN * 2));
		menuScroll.target(clamp(menuScroll.target() - (float) vertical * GuiTheme.ROW_HEIGHT,
				0.0F, maximumScroll));
		return true;
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (key.isEscape()) {
			if (editingSetting != null) {
				cancelTextEdit();
				return true;
			}

			if (listeningForKey != null) {
				listeningForKey = null;
				return true;
			}

			if (settingsFeature != null) {
				closeSettings();
				return true;
			}

			requestClose();
			return true;
		}

		if (listeningForKey != null) {
			if (key.getKeycode() == GLFW.GLFW_KEY_BACKSPACE) {
				keyBindManager.clearFeatureBinding(listeningForKey);
			} else {
				keyBindManager.bindFeatureKey(listeningForKey, key);
			}
			listeningForKey = null;
			return true;
		}

		if (editingSetting != null) {
			int code = key.getKeycode();
			if (code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER) {
				commitTextEdit();
			} else if (code == GLFW.GLFW_KEY_BACKSPACE) {
				if (!editingText.isEmpty()) {
					editingText.deleteCharAt(editingText.length() - 1);
				}
			} else if (key.isPaste()) {
				String clipboard = client.keyboard.getClipboard();
				if (clipboard != null) {
					editingText.append(clipboard.replace('\n', ',').replace('\r', ','));
				}
			}
			return true;
		}

		if (!queryFocused) {
			// The keys that move the player are swallowed while the interface is open, so that
			// the player does not walk away while they are looking at it.
			return swallowsMovement(key);
		}

		int code = key.getKeycode();

		if (code == GLFW.GLFW_KEY_BACKSPACE) {
			deleteBeforeCursor();
			return true;
		}

		if (code == GLFW.GLFW_KEY_DELETE) {
			deleteAtCursor();
			return true;
		}

		if (code == GLFW.GLFW_KEY_LEFT) {
			queryCursor = Math.max(0, queryCursor - 1);
			return true;
		}

		if (code == GLFW.GLFW_KEY_RIGHT) {
			queryCursor = Math.min(query.length(), queryCursor + 1);
			return true;
		}

		if (code == GLFW.GLFW_KEY_HOME) {
			queryCursor = 0;
			return true;
		}

		if (code == GLFW.GLFW_KEY_END) {
			queryCursor = query.length();
			return true;
		}

		if (key.isPaste()) {
			paste();
			return true;
		}

		// Every other key belongs to the search field while it has focus.
		return true;
	}

	/**
	 * @param key the key that was pressed
	 * @return whether the key is one of the keys that move the player
	 */
	private boolean swallowsMovement(KeyInput key) {
		GameOptions options = client.options;

		return options.forwardKey.matchesKey(key) || options.backKey.matchesKey(key)
				|| options.leftKey.matchesKey(key) || options.rightKey.matchesKey(key)
				|| options.jumpKey.matchesKey(key) || options.sneakKey.matchesKey(key)
				|| options.sprintKey.matchesKey(key);
	}

	@Override
	public boolean charTyped(CharInput charInput) {
		if (editingSetting != null) {
			if (charInput.isValidChar()) {
				editingText.append(charInput.asString());
			}
			return true;
		}

		if (!queryFocused || !charInput.isValidChar()) {
			return false;
		}

		String typed = charInput.asString();

		if (typed.isEmpty()) {
			return false;
		}

		query.insert(queryCursor, typed);
		queryCursor += typed.length();
		resultsDirty = true;
		return true;
	}

	@Override
	public void close() {
		requestClose();
	}

	@Override
	public void removed() {
		nanoVGPanelRenderer.close();
		super.removed();
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	/**
	 * Starts the closing animation. The interface is taken down once every panel has faded out.
	 */
	public void requestClose() {
		if (closing) {
			return;
		}

		closing = true;

		for (PanelBox box : categoryBoxes.values()) {
			box.state().close();
		}

		searchBox.state().close();
	}

	// Hit testing ------------------------------------------------------------------------------

	private PanelBox boxAt(double x, double y) {
		if (searchOpen && searchBox.contains(x, y)) {
			return searchBox;
		}

		for (int index = panelOrder.size() - 1; index >= 0; index--) {
			PanelBox box = panelOrder.get(index);
			if (box.contains(x, y)) {
				if (!searchOpen) {
					return box;
				}
			}
		}

		return null;
	}

	private boolean inHeader(PanelBox box, double y) {
		return box.localY(y) < GuiTheme.PANEL_HEADER_HEIGHT;
	}

	private boolean inSearchField(PanelBox box, double x, double y) {
		int localY = box.localY(y);
		int fieldTop = GuiTheme.PANEL_HEADER_HEIGHT + 1 + GuiTheme.PANEL_PADDING;

		if (localY < fieldTop || localY > fieldTop + GuiTheme.SEARCH_FIELD_HEIGHT) {
			return false;
		}

		int localX = box.localX(x);
		return localX >= GuiTheme.PANEL_PADDING && localX <= box.width() - GuiTheme.PANEL_PADDING;
	}

	private Feature featureAt(PanelBox box, double x, double y) {
		if (!box.contains(x, y)) {
			return null;
		}

		int localY = box.localY(y);
		int bodyTop = GuiTheme.PANEL_HEADER_HEIGHT + 1;

		if (localY < bodyTop || localY > bodyTop + box.visibleHeight()) {
			return null;
		}

		int index = (localY - bodyTop + Math.round(box.state().scroll())) / GuiTheme.ROW_HEIGHT;

		if (index < 0 || index >= box.features().size()) {
			return null;
		}

		return box.features().get(index);
	}

	private boolean featureOptionsAt(PanelBox box, double x, double y) {
		int toggleStart = box.width() - GuiTheme.PANEL_PADDING - GuiTheme.TOGGLE_WIDTH;
		int optionsStart = toggleStart - 16;
		int localX = box.localX(x);
		return localX >= optionsStart && localX < toggleStart - 2;
	}

	private Feature searchResultAt(PanelBox box, double x, double y) {
		if (!box.contains(x, y)) {
			return null;
		}

		int localY = box.localY(y);
		int bodyTop = GuiTheme.PANEL_HEADER_HEIGHT + 1;
		int listTop = bodyTop + GuiTheme.PANEL_PADDING + GuiTheme.SEARCH_FIELD_HEIGHT + GuiTheme.PANEL_PADDING;

		if (localY < listTop || localY > bodyTop + box.visibleHeight()) {
			return null;
		}

		int index = (localY - listTop) / GuiTheme.SEARCH_ROW_HEIGHT;

		if (index < 0 || index >= results.size()) {
			return null;
		}

		return results.get(index);
	}

	private int cursorAt(PanelBox box, double x) {
		int offset = box.localX(x) - GuiTheme.PANEL_PADDING - 5;

		if (offset <= 0) {
			return 0;
		}

		int index = 0;
		int width = 0;

		while (index < query.length()) {
			int next = width + textRenderer.getWidth(String.valueOf(query.charAt(index)));

			if (next > offset) {
				break;
			}

			width = next;
			index++;
		}

		return index;
	}

	// Actions ----------------------------------------------------------------------------------

	private void handleFeatureClick(Feature feature, int button, boolean doubled) {
		if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			openSettings(feature);
			return;
		}

		// The second click of a double click is ignored, so that the feature is switched once and
		// not twice.
		if (doubled) {
			return;
		}

		host.toggleFeature(feature);
	}

	/**
	 * Handles a click while the settings of a feature are open.
	 *
	 * @param click the click that was made
	 * @return always {@code true}, because the click belongs to the interface
	 */
	private boolean clickSetting(Click click) {
		if (editingSetting != null) {
			commitTextEdit();
		}

		int rowCount = SettingsPanel.rowCount(settingsFeature, settingsFeature.visibleSettingValues().size());
		int panelHeight = SettingsPanel.height(rowCount, textRenderer.fontHeight, settingsMaximumHeight());
		int x = settingsPanelX();
		int y = settingsPanelY() - SettingsPanel.slideOffset(settingsAlpha.value());
		int listTop = SettingsPanel.listTop(y, textRenderer.fontHeight);
		int panelWidth = settingsPanelWidth();
		List<ConfigValue<?>> settings = settingsFeature.visibleSettingValues();

		if (click.x() >= x + panelWidth - 20 && click.x() < x + panelWidth
				&& click.y() >= y && click.y() < y + SettingsPanel.HEADER_HEIGHT) {
			closeSettings();
			return true;
		}

		if (dropdownSetting != null && dropdownSetting.value() instanceof Enum<?> selected) {
			int settingIndex = settings.indexOf(dropdownSetting);
			Object[] options = selected.getDeclaringClass().getEnumConstants();
			if (settingIndex >= 0) {
				int rowTop = listTop + settingIndex * SettingsPanel.ROW_HEIGHT - Math.round(settingsScroll);
				int menuTop = SettingsPanel.dropdownTop(rowTop, y, panelHeight, options.length);
				if (click.x() >= x + SettingsPanel.PADDING
						&& click.x() < x + panelWidth - SettingsPanel.PADDING
						&& click.y() >= menuTop
						&& click.y() < menuTop + SettingsPanel.dropdownHeight(options.length)) {
					int optionIndex = (int) (click.y() - menuTop) / SettingsPanel.ROW_HEIGHT;
					if (optionIndex >= 0 && optionIndex < options.length) {
						dropdownSetting.selectEnum((Enum<?>) options[optionIndex]);
					}
					dropdownSetting = null;
					return true;
				}
			}
			dropdownSetting = null;
		}

		for (int index = 0; index < settings.size(); index++) {
			int rowTop = listTop + index * SettingsPanel.ROW_HEIGHT - Math.round(settingsScroll);

			if (click.y() < rowTop || click.y() >= rowTop + SettingsPanel.ROW_HEIGHT) {
				continue;
			}

			if (click.x() < x || click.x() >= x + panelWidth) {
				break;
			}

			ConfigValue<?> setting = settings.get(index);

			if (setting instanceof ItemListSetting itemList) {
				client.setScreen(new BlockPickerScreen(this, itemList));
				return true;
			}

			if (settingsFeature instanceof AntiVanishFeature antiVanish
					&& setting == antiVanish.playerNamesSetting()) {
				client.setScreen(new PlayerPickerScreen(this, antiVanish));
				return true;
			}

			if (setting.colorSetting()) {
				for (int swatch = 0; swatch < SettingsPanel.colorSwatchCount(); swatch++) {
					int swatchX = SettingsPanel.colorSwatchX(x, panelWidth, swatch);
					if (click.x() >= swatchX && click.x() < swatchX + 8) {
						setting.setColor(SettingsPanel.colorAt(swatch));
						return true;
					}
				}
				return true;
			}

			if (setting.enumSetting() && click.button() != GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
				dropdownSetting = setting;
				return true;
			}

			if (setting.value() instanceof String text) {
				editingSetting = setting;
				editingText.setLength(0);
				editingText.append(text);
				return true;
			}

			// A setting with a range is moved by its slider: a press on the track puts the knob
			// where the cursor is, and the knob follows the cursor from then on.
			if (setting.slider() && SettingsPanel.onSlider(x, rowTop, click.x(), click.y(), panelWidth)) {
				draggedSlider = setting;
				slideTo(setting, x, click.x());
				return true;
			}

			int direction = click.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? -1 : 1;
			int steps = (click.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0 ? 5 : 1;

			setting.shift(direction, steps);
			return true;
		}

		int actionRowTop = listTop + settings.size() * SettingsPanel.ROW_HEIGHT - Math.round(settingsScroll);
		if (settingsFeature instanceof HudRenderable
				&& click.x() >= x && click.x() < x + panelWidth
				&& click.y() >= actionRowTop && click.y() < actionRowTop + SettingsPanel.ROW_HEIGHT
				&& click.y() < y + panelHeight - SettingsPanel.FOOTER_HEIGHT) {
			client.setScreen(new HudLayoutScreen(this, settingsFeature, host.features()));
			return true;
		}

		int keybindTop = actionRowTop
				+ (settingsFeature instanceof HudRenderable ? SettingsPanel.ROW_HEIGHT : 0);
		if (click.x() >= x && click.x() < x + panelWidth
				&& click.y() >= keybindTop && click.y() < keybindTop + SettingsPanel.ROW_HEIGHT) {
			if (keyBindManager.hasFeatureBinding(settingsFeature)) {
				listeningForKey = settingsFeature;
			}
			return true;
		}

		// A click outside the rows goes back to the feature list.
		closeSettings();
		return true;
	}

	/**
	 * Puts the knob of a slider where the cursor is.
	 *
	 * @param setting the setting the slider belongs to
	 * @param x       the left edge of the panel, in scaled GUI pixels
	 * @param mouseX  the horizontal position of the cursor, in scaled GUI pixels
	 */
	private void slideTo(ConfigValue<?> setting, int x, double mouseX) {
		setting.slideTo(SettingsPanel.sliderFraction(x, mouseX, settingsPanelWidth()));
	}

	/**
	 * Opens the settings of a feature.
	 *
	 * @param feature the feature whose settings are shown
	 */
	private void openSettings(Feature feature) {
		listeningForKey = null;
		dropdownSetting = null;
		cancelTextEdit();
		settingsFeature = feature;
		settingsScroll = 0.0F;
		settingsAlpha.set(0.0F);
		settingsAlpha.target(1.0F);
		layoutSettingsPanel();
	}

	/**
	 * Closes the settings of a feature. The panel fades away first and is taken down afterwards.
	 */
	private void closeSettings() {
		listeningForKey = null;
		dropdownSetting = null;
		draggingSettingsPanel = false;
		cancelTextEdit();
		settingsAlpha.target(0.0F);
	}

	private float maxSettingsScroll() {
		if (settingsFeature == null) {
			return 0.0F;
		}
		int rows = SettingsPanel.rowCount(settingsFeature, settingsFeature.visibleSettingValues().size());
		int contentHeight = (rows + 1) * SettingsPanel.ROW_HEIGHT;
		int visibleHeight = Math.max(SettingsPanel.ROW_HEIGHT,
				SettingsPanel.height(rows, textRenderer.fontHeight, settingsMaximumHeight())
						- SettingsPanel.FOOTER_HEIGHT - SettingsPanel.HEADER_HEIGHT
						- SettingsPanel.PADDING * 2 - textRenderer.fontHeight);
		return Math.max(0, contentHeight - visibleHeight);
	}

	private void commitTextEdit() {
		if (editingSetting != null) {
			editingSetting.setText(editingText.toString());
		}
		cancelTextEdit();
	}

	private void cancelTextEdit() {
		editingSetting = null;
		editingText.setLength(0);
	}

	private void deleteBeforeCursor() {
		if (queryCursor <= 0) {
			return;
		}

		query.deleteCharAt(queryCursor - 1);
		queryCursor--;
		resultsDirty = true;
	}

	private void deleteAtCursor() {
		if (queryCursor >= query.length()) {
			return;
		}

		query.deleteCharAt(queryCursor);
		resultsDirty = true;
	}

	private void paste() {
		String clipboard = client.keyboard.getClipboard();

		if (clipboard == null || clipboard.isEmpty()) {
			return;
		}

		query.insert(queryCursor, clipboard);
		queryCursor += clipboard.length();
		resultsDirty = true;
	}

	private static int clamp(int value, int minimum, int maximum) {
		return Math.max(minimum, Math.min(value, maximum));
	}

	private static float clamp(float value, float minimum, float maximum) {
		return Math.max(minimum, Math.min(value, maximum));
	}
}
