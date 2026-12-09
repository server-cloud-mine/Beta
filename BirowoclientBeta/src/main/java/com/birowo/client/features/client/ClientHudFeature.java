package com.birowo.client.features.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.joml.Matrix3x2fStack;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.event.EventBus;
import com.birowo.client.core.event.FeatureToggleEvent;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.feature.FeatureRegistry;
import com.birowo.client.core.gui.GuiColors;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.core.gui.Tween;
import com.birowo.client.platform.screen.GuiShapes;
import com.birowo.client.platform.render.HudRenderable;

/**
 * Draws the compact client status and active-module list.
 */
public final class ClientHudFeature extends Feature implements HudRenderable {
	private static final long NOTICE_LIFETIME_NANOS = 2_400_000_000L;
	private static final int MAX_NOTICES = 4;
	private static final float ANIMATION_RATE = 14.0F;
	private static final Identifier HUD_BRAND_TEXTURE = Identifier.of("birowo", "textures/gui/bw.png");
	private static final int HUD_BRAND_TEXTURE_WIDTH = 2138;
	private static final int HUD_BRAND_TEXTURE_HEIGHT = 736;
	private static final float HUD_BRAND_BASE_HEIGHT = 18.0F;
	private static final int HUD_BRAND_VISIBLE_X = 21;
	private static final int HUD_BRAND_VISIBLE_Y = 85;
	private static final int HUD_BRAND_VISIBLE_WIDTH = 2109;
	private static final int HUD_BRAND_VISIBLE_HEIGHT = 554;
	private static final int BRAND_MODULE_GAP = 2;
	private static final int MODULE_RULE_WIDTH = 2;
	private static final int MODULE_RULE_GAP = 4;

	private final ConfigValue<Boolean> showStatus = setting(ConfigValues.ofBoolean("show_status", true));
	private final ConfigValue<Boolean> showModuleList = setting(ConfigValues.ofBoolean("show_module_list", true));
	private final ConfigValue<Boolean> moduleRowGlow = setting(ConfigValues.ofBoolean("module_row_glow", true));
	private final ConfigValue<Integer> moduleRowGlowColour = setting(
			ConfigValues.ofColor("module_row_glow_colour", 0x35C8E8));
	private final ConfigValue<Boolean> showBrand = setting(ConfigValues.ofBoolean("show_brand", true));
	private final ConfigValue<Double> logoSize = setting(ConfigValues.ofDouble("logo_size", 1.25D, 0.5D, 3.0D, 0.1D));
	private final ConfigValue<Integer> xPosition = setting(
			ConfigValues.ofInt("x_position", 8, 0, 4096).hideFromSettings());
	private final ConfigValue<Integer> yPosition = setting(
			ConfigValues.ofInt("y_position", 8, 0, 4096).hideFromSettings());
	private final ConfigValue<Double> fontSize = setting(ConfigValues.ofDouble("font_size", 1.0D, 0.75D, 1.6D, 0.05D));
	private final ConfigValue<Integer> textColor = setting(ConfigValues.ofColor("text_color", 0xFFFFFF));
	private final ConfigValue<Boolean> rainbowText = setting(ConfigValues.ofBoolean("rainbow_text", false));
	private final ConfigValue<Integer> backgroundOpacity = setting(ConfigValues.ofInt("background_opacity", 160, 0, 255));
	private final ConfigValue<Integer> moduleSpacing = setting(ConfigValues.ofInt("module_spacing", 1, 0, 10));
	private final ConfigValue<Boolean> textShadow = setting(ConfigValues.ofBoolean("text_shadow", true));
	private final ConfigValue<Boolean> animation = setting(ConfigValues.ofBoolean("animation", true));

	private final Deque<Notice> notices = new ArrayDeque<>();
	private final Map<String, ModuleState> moduleStates = new HashMap<>();
	private final FeatureRegistry featureRegistry;
	private final EnumMap<LayoutPart, HudPartPosition> layoutPositions = new EnumMap<>(LayoutPart.class);
	private boolean notificationsEnabled;
	private long lastFrameNanos;
	private long lastLayoutFrameNanos;

	public ClientHudFeature(EventBus eventBus, FeatureRegistry featureRegistry) {
		super("clienthud", "Client HUD", "Shows FPS, coordinates and active modules.", FeatureCategory.CLIENT);
		this.featureRegistry = featureRegistry;
		for (LayoutPart part : LayoutPart.values()) {
			layoutPositions.put(part, new HudPartPosition(
					setting(ConfigValues.ofInt("layout_" + part.key + "_x", 0).hideFromSettings()),
					setting(ConfigValues.ofInt("layout_" + part.key + "_y", 0).hideFromSettings())));
		}
		eventBus.subscribe(FeatureToggleEvent.class, this::onFeatureToggle);
	}

	public enum LayoutPart {
		LOGO("logo", "Logo"),
		MODULE_LIST("module_list", "Module HUD"),
		FPS("fps", "FPS HUD"),
		XYZ("xyz", "XYZ HUD"),
		NOTIFICATIONS("notifications", "Notifications");

		private final String key;
		private final String label;

		LayoutPart(String key, String label) {
			this.key = key;
			this.label = label;
		}

		public String label() {
			return label;
		}
	}

	public int layoutOffsetX(LayoutPart part) {
		return layoutPositions.get(part).targetX();
	}

	public int layoutOffsetY(LayoutPart part) {
		return layoutPositions.get(part).targetY();
	}

	public void setLayoutOffset(LayoutPart part, int x, int y) {
		layoutPositions.get(part).setTarget(x, y);
	}

	public void setLayoutOffsetImmediately(LayoutPart part, int x, int y) {
		layoutPositions.get(part).setImmediately(x, y);
	}

	public void resetLayoutOffset(LayoutPart part) {
		setLayoutOffset(part, 0, 0);
	}

	/**
	 * Starts notifications only after the saved feature states have been restored.
	 */
	public void enableNotifications() {
		notificationsEnabled = true;
		notices.clear();
		moduleStates.clear();
	}

	public boolean moduleRowGlow() {
		return moduleRowGlow.value();
	}

	public int moduleRowGlowColour() {
		return moduleRowGlowColour.value();
	}

	@Override
	public void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
		updateLayoutPositions();
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			return;
		}

		int screenWidth = context.getScaledWindowWidth();
		int screenHeight = context.getScaledWindowHeight();

		if (showStatus.value()) {
			drawAtLayoutOffset(context, LayoutPart.FPS,
					() -> renderFps(context, client, screenWidth, screenHeight));
			drawAtLayoutOffset(context, LayoutPart.XYZ,
					() -> renderCoordinates(context, client, screenWidth, screenHeight));
		}
		if (showModuleList.value()) {
			renderModules(context, client, screenWidth, screenHeight);
		}
		drawAtLayoutOffset(context, LayoutPart.NOTIFICATIONS,
				() -> renderNotices(context, client, screenWidth, screenHeight));
	}

	@Override
	public boolean usesFeatureLayoutOffset() {
		return false;
	}

	private void updateLayoutPositions() {
		long now = System.nanoTime();
		float elapsed = lastLayoutFrameNanos == 0L ? 0.0F
				: Math.min(0.1F, (now - lastLayoutFrameNanos) / 1_000_000_000.0F);
		lastLayoutFrameNanos = now;
		for (HudPartPosition position : layoutPositions.values()) {
			position.update(elapsed);
		}
	}

	private void drawAtLayoutOffset(DrawContext context, LayoutPart part, Runnable draw) {
		Matrix3x2fStack matrices = context.getMatrices();
		matrices.pushMatrix();
		try {
			matrices.translate(layoutPositions.get(part).currentX(), layoutPositions.get(part).currentY());
			draw.run();
		} finally {
			matrices.popMatrix();
		}
	}

	private void renderFps(DrawContext context, MinecraftClient client, int screenWidth, int screenHeight) {
		if (screenWidth < 72 || screenHeight < 24) {
			return;
		}
		String fps = Integer.toString(client.getCurrentFps());
		Text fpsText = Text.literal("[" + fps + " FPS]").formatted(Formatting.BOLD);
		context.drawCenteredTextWithShadow(client.textRenderer, fpsText, screenWidth / 2, 8,
				GuiColors.withAlpha(GuiTheme.PRIMARY_TEXT, 1.0F));
	}

	private void renderCoordinates(DrawContext context, MinecraftClient client, int screenWidth, int screenHeight) {
		BlockPos position = client.player.getBlockPos();
		if (screenWidth < 72 || screenHeight < 24) {
			return;
		}
		String coords = position.getX() + " " + position.getY() + " " + position.getZ();
		String coordsLabel = "XYZ";
		int height = client.textRenderer.fontHeight + 8;
		int availableCoordsWidth = screenWidth - 24;
		int coordsLabelWidth = client.textRenderer.getWidth(coordsLabel);
		while (!coords.isEmpty()
				&& coordsLabelWidth + client.textRenderer.getWidth(coords) + 22 > availableCoordsWidth) {
			coords = client.textRenderer.trimToWidth(coords,
					Math.max(0, client.textRenderer.getWidth(coords) - 1));
		}
		int coordsWidth = client.textRenderer.getWidth(coordsLabel) + client.textRenderer.getWidth(coords) + 22;
		int x = 8;
		int y = Math.max(2, screenHeight - height - 8);
		if (availableCoordsWidth >= coordsLabelWidth + 22) {
			drawBackground(context, x, y, coordsWidth, height, backgroundOpacity.value());
			context.fill(x + 2, y + 4, x + 4, y + height - 4, GuiTheme.ACCENT);
			context.drawTextWithShadow(client.textRenderer, Text.literal(coordsLabel).formatted(Formatting.BOLD),
					x + 8, y + 4, GuiColors.withAlpha(GuiTheme.ACCENT_BRIGHT, 1.0F));
			context.drawTextWithShadow(client.textRenderer, coords,
					x + 8 + client.textRenderer.getWidth(coordsLabel) + 5, y + 4, opaqueTextColor(1.0F));
		}
	}

	private void renderModules(DrawContext context, MinecraftClient client, int screenWidth, int screenHeight) {
		long now = System.nanoTime();
		float deltaSeconds = lastFrameNanos == 0L
				? 0.0F
				: Math.min(0.1F, (now - lastFrameNanos) / 1_000_000_000.0F);
		lastFrameNanos = now;

		List<Feature> enabled = new ArrayList<>();
		for (Feature feature : featureRegistry.enabledFeatures()) {
			enabled.add(feature);
		}
		enabled.sort(Comparator.comparing((Feature feature) -> feature.displayName().toUpperCase(Locale.ROOT))
				.thenComparing(Feature::id));

		if (!animation.value()) {
			moduleStates.clear();
			renderModuleRows(context, client, enabled.stream()
					.map(feature -> new ModuleRow(feature.displayName(), 1.0F))
					.toList(), screenWidth, screenHeight);
			return;
		}

		for (Feature feature : enabled) {
			moduleStates.computeIfAbsent(feature.id(), key -> new ModuleState(feature)).enabled = true;
		}

		List<String> expired = new ArrayList<>();
		for (Map.Entry<String, ModuleState> entry : moduleStates.entrySet()) {
			ModuleState state = entry.getValue();
			float target = state.enabled ? 1.0F : 0.0F;
			state.visibility += (target - state.visibility) * Math.min(1.0F, deltaSeconds * ANIMATION_RATE);
			if (!state.enabled && state.visibility < 0.02F) {
				expired.add(entry.getKey());
			}
		}
		expired.forEach(moduleStates::remove);

		List<ModuleRow> rows = moduleStates.values().stream()
				.filter(state -> state.visibility >= 0.02F)
				.sorted(Comparator.comparing((ModuleState state) ->
						state.feature.displayName().toUpperCase(Locale.ROOT))
						.thenComparing(state -> state.feature.id()))
				.map(state -> new ModuleRow(state.feature.displayName(), state.visibility))
				.toList();
		renderModuleRows(context, client, rows, screenWidth, screenHeight);
	}

	private void renderModuleRows(DrawContext context, MinecraftClient client, List<ModuleRow> rows,
			int screenWidth, int screenHeight) {
		if (screenWidth <= 0 || screenHeight <= 0 || rows.isEmpty() && !showBrand.value()) {
			return;
		}

		float scale = hudScale();
		int lineHeight = Math.max(1, (int) Math.ceil(client.textRenderer.fontHeight * scale));
		int rowHeight = Math.max(11, lineHeight + Math.max(0, Math.min(10, moduleSpacing.value())));
		int headerHeight = showBrand.value() ? brandHeight() : 0;
		int headerWidth = showBrand.value() ? brandWidth() : 0;
		int maxModuleWidth = rows.stream()
				.mapToInt(row -> (int) Math.ceil(moduleTextWidth(client, row.name) * scale))
				.max()
				.orElse(0);
		int widgetWidth = Math.max(headerWidth,
				maxModuleWidth + MODULE_RULE_WIDTH + MODULE_RULE_GAP);
		int moduleGap = showBrand.value() ? BRAND_MODULE_GAP : 0;
		int availableRows = Math.max(0,
				(screenHeight - 8 - headerHeight - moduleGap - (showBrand.value() ? 4 : 0))
						/ rowHeight);
		int visibleRows = Math.min(rows.size(), availableRows);
		int widgetHeight = headerHeight + moduleGap + visibleRows * rowHeight;
		int startY = Math.max(4, Math.min(yPosition.value(), screenHeight - widgetHeight - 4));
		int left = Math.max(4, Math.min(xPosition.value(), screenWidth - widgetWidth - 4));
		boolean alignRight = left + widgetWidth / 2 > screenWidth / 2;
		int headerY = startY;
		HudPartPosition modulePosition = layoutPositions.get(LayoutPart.MODULE_LIST);

		if (showBrand.value()) {
			int brandX = alignRight ? left + widgetWidth - headerWidth : left;
			renderBrand(context, brandX + modulePosition.currentX(),
					headerY + modulePosition.currentY(), headerHeight);
		}

		int moduleRowsY = startY + headerHeight + moduleGap;
		Matrix3x2fStack moduleMatrices = context.getMatrices();
		moduleMatrices.pushMatrix();
		moduleMatrices.translate(modulePosition.currentX(), modulePosition.currentY());
		if (visibleRows > 0) {
			int ruleX = alignRight ? left + widgetWidth - MODULE_RULE_WIDTH : left;
			context.fill(ruleX, moduleRowsY, ruleX + MODULE_RULE_WIDTH,
					moduleRowsY + visibleRows * rowHeight - Math.max(0, moduleSpacing.value()),
					GuiColors.withAlpha(moduleRowGlowColour.value(), 0.9F));
		}

		for (int index = 0; index < visibleRows; index++) {
			ModuleRow row = rows.get(index);
			String name = row.name;
			int scaledWidth = (int) Math.ceil(moduleTextWidth(client, name) * scale);
			int x = alignRight
					? left + widgetWidth - MODULE_RULE_WIDTH - MODULE_RULE_GAP - scaledWidth
					: left + MODULE_RULE_WIDTH + MODULE_RULE_GAP;
			int rowY = moduleRowsY + index * rowHeight;

			Matrix3x2fStack matrices = context.getMatrices();
			matrices.pushMatrix();
			matrices.translate(x, rowY);
			float entranceScale = animation.value() ? 0.97F + 0.03F * row.visibility : 1.0F;
			matrices.scale(scale * entranceScale, scale * entranceScale);
			Text label = Text.literal(name);
			int labelColor = moduleTextColor(index, row.visibility);
			if (textShadow.value()) {
				context.drawTextWithShadow(client.textRenderer, label, 0, 0,
						labelColor);
			} else {
				context.drawText(client.textRenderer, label, 0, 0,
						labelColor, false);
			}
			matrices.popMatrix();
		}
		moduleMatrices.popMatrix();
	}

	/**
	 * Draws a preview of the movable module widget in the layout editor.
	 *
	 * @param context     the screen being drawn
	 * @param screenWidth the width of the screen
	 * @param screenHeight the height of the screen
	 */
	public void renderLayoutPreview(DrawContext context, int screenWidth, int screenHeight) {
		MinecraftClient client = MinecraftClient.getInstance();
		List<ModuleRow> rows = featureRegistry.enabledFeatures().stream()
				.filter(feature -> feature != this)
				.sorted(Comparator.comparing((Feature feature) -> feature.displayName().toUpperCase(Locale.ROOT))
						.thenComparing(Feature::id))
				.map(feature -> new ModuleRow(feature.displayName(), 1.0F))
				.toList();
		if (rows.isEmpty()) {
			rows = List.of(new ModuleRow("PLAYERESP", 1.0F),
					new ModuleRow("KNOCKBACKDELAY", 1.0F),
					new ModuleRow("TARGETESP", 1.0F));
		}

		renderModuleRows(context, client, rows, screenWidth, screenHeight);
	}

	public void renderLayoutPreview(DrawContext context, int screenWidth, int screenHeight, LayoutPart part) {
		MinecraftClient client = MinecraftClient.getInstance();
		updateLayoutPositions();

		switch (part) {
			case MODULE_LIST -> renderLayoutPreview(context, screenWidth, screenHeight);
			case FPS -> {
				if (showStatus.value() && client.player != null && client.world != null) {
					drawAtLayoutOffset(context, LayoutPart.FPS,
							() -> renderFps(context, client, screenWidth, screenHeight));
				}
			}
			case XYZ -> {
				if (showStatus.value() && client.player != null && client.world != null) {
					drawAtLayoutOffset(context, LayoutPart.XYZ,
							() -> renderCoordinates(context, client, screenWidth, screenHeight));
				}
			}
			default -> {
			}
		}
	}

	/**
	 * @param screenWidth the width of the screen
	 * @param screenHeight the height of the screen
	 * @return the bounds of the HUD widget as {@code [x, y, width, height]}
	 */
	public int[] layoutBounds(int screenWidth, int screenHeight) {
		MinecraftClient client = MinecraftClient.getInstance();
		List<Feature> enabled = featureRegistry.enabledFeatures().stream()
				.filter(feature -> feature != this)
				.sorted(Comparator.comparing((Feature feature) -> feature.displayName().toUpperCase(Locale.ROOT))
						.thenComparing(Feature::id))
				.toList();
		List<String> moduleNames = enabled.stream().map(Feature::displayName)
				.toList();
		if (moduleNames.isEmpty()) {
			moduleNames = List.of("KNOCKBACKDELAY", "PLAYERESP", "TARGET");
		}
		float scale = hudScale();
		int lineHeight = Math.max(1, (int) Math.ceil(client.textRenderer.fontHeight * scale));
		int rowHeight = Math.max(11, lineHeight + Math.max(0, Math.min(10, moduleSpacing.value())));
		int maxModuleWidth = moduleNames.stream()
				.mapToInt(name -> (int) Math.ceil(client.textRenderer.getWidth(name) * scale))
				.max()
				.orElse(0);
		int headerHeight = showBrand.value() ? brandHeight() : 0;
		int headerWidth = showBrand.value() ? brandWidth() : 0;
		int width = Math.max(headerWidth, maxModuleWidth + MODULE_RULE_WIDTH + MODULE_RULE_GAP);
		int moduleGap = showBrand.value() ? BRAND_MODULE_GAP : 0;
		int availableRows = Math.max(0,
				(screenHeight - 8 - headerHeight - moduleGap - (showBrand.value() ? 4 : 0)) / rowHeight);
		int height = headerHeight + moduleGap + Math.min(moduleNames.size(), availableRows) * rowHeight;
		int left = Math.max(4, Math.min(xPosition.value(), Math.max(4, screenWidth - width - 4)));
		int top = Math.max(4, Math.min(yPosition.value(), Math.max(4, screenHeight - height - 4)));
		return new int[] { left, top, width, height };
	}

	/**
	 * Moves the HUD widget to a screen position, keeping it inside the scaled screen.
	 */
	public void setLayoutPosition(int x, int y, int screenWidth, int screenHeight) {
		int[] bounds = layoutBounds(screenWidth, screenHeight);
		int left = Math.max(4, Math.min(x, screenWidth - bounds[2] - 4));
		int top = Math.max(4, Math.min(y, screenHeight - Math.max(bounds[3], 16) - 4));
		xPosition.set(left);
		yPosition.set(top);
	}

	public void resetLayout() {
		xPosition.set(8);
		yPosition.set(8);
	}

	private void renderNotices(DrawContext context, MinecraftClient client, int screenWidth, int screenHeight) {
		long now = System.nanoTime();
		while (!notices.isEmpty() && now - notices.peekFirst().createdAt >= NOTICE_LIFETIME_NANOS) {
			notices.removeFirst();
		}
		if (notices.isEmpty() || screenWidth < 120 || screenHeight < 60) {
			return;
		}

		int count = Math.min(3, notices.size());
		int y = screenHeight - 12 - count * 22;
		int width = Math.min(180, screenWidth - 16);
		int x = screenWidth - width - 8;
		int index = 0;
		for (Notice notice : notices) {
			if (index >= count) {
				break;
			}
			float fade = Math.max(0.0F, Math.min(1.0F,
					1.0F - (now - notice.createdAt) / (float) NOTICE_LIFETIME_NANOS));
			int rowY = y + index * 22;
			drawBackground(context, x, rowY, width, 19, backgroundOpacity.value(), fade);
			int color = GuiColors.withAlpha(notice.enabled ? GuiTheme.ACCENT_BRIGHT : GuiTheme.SECONDARY_TEXT, fade);
			context.drawTextWithShadow(client.textRenderer,
					Text.literal(notice.featureName + (notice.enabled ? " enabled" : " disabled")),
					x + 5, rowY + 5, color);
			index++;
		}
	}

	private void onFeatureToggle(FeatureToggleEvent event) {
		if (event.feature() == this) {
			return;
		}
		ModuleState state = moduleStates.get(event.feature().id());
		if (state != null) {
			state.enabled = event.enabled();
		}
		if (!notificationsEnabled) {
			return;
		}

		notices.addLast(new Notice(event.feature().displayName(), event.enabled(), System.nanoTime()));
		while (notices.size() > MAX_NOTICES) {
			notices.removeFirst();
		}
	}

	private static void drawBackground(DrawContext context, int x, int y, int width, int height, int opacity) {
		drawBackground(context, x, y, width, height, opacity, 1.0F);
	}

	private static void drawBackground(DrawContext context, int x, int y, int width, int height, int opacity,
			float visibility) {
		if (opacity <= 0 || visibility <= 0.01F) {
			return;
		}
		int alpha = Math.round(Math.max(0, Math.min(255, opacity)) * Math.min(1.0F, visibility));
		GuiShapes.fillRounded(context, x, y, width, height, Math.min(5, height / 2),
				alpha << 24 | 0x000B1018);
	}

	private int opaqueTextColor(float visibility) {
		return GuiColors.withAlpha(0xFF000000 | textColor.value() & 0x00FFFFFF, visibility);
	}

	private int moduleTextColor(int index, float visibility) {
		if (!rainbowText.value()) {
			return opaqueTextColor(visibility);
		}

		float hue = (System.nanoTime() % 4_000_000_000L) / 4_000_000_000.0F + index * 0.075F;
		hue -= (float) Math.floor(hue);
		int color = java.awt.Color.HSBtoRGB(hue, 0.85F, 1.0F);
		return GuiColors.withAlpha(color, visibility);
	}

	private static int moduleTextWidth(MinecraftClient client, String name) {
		return client.textRenderer.getWidth(name);
	}

	private void renderBrand(DrawContext context, int x, int y, int height) {
		int logoHeight = brandHeight();
		int logoWidth = brandWidth();
		int logoY = y + (height - logoHeight) / 2;
		context.drawTexture(RenderPipelines.GUI_TEXTURED, HUD_BRAND_TEXTURE,
				x, logoY, HUD_BRAND_VISIBLE_X, HUD_BRAND_VISIBLE_Y, logoWidth, logoHeight,
				HUD_BRAND_VISIBLE_WIDTH, HUD_BRAND_VISIBLE_HEIGHT,
				HUD_BRAND_TEXTURE_WIDTH, HUD_BRAND_TEXTURE_HEIGHT);
	}

	private int brandWidth() {
		return (int) Math.ceil(HUD_BRAND_BASE_HEIGHT * logoSize.value()
				* HUD_BRAND_VISIBLE_WIDTH / HUD_BRAND_TEXTURE_HEIGHT);
	}

	private int brandHeight() {
		return (int) Math.ceil(HUD_BRAND_BASE_HEIGHT * logoSize.value()
				* HUD_BRAND_VISIBLE_HEIGHT / HUD_BRAND_TEXTURE_HEIGHT);
	}

	private static final class HudPartPosition {
		private final ConfigValue<Integer> x;
		private final ConfigValue<Integer> y;
		private final Tween xAnimation = new Tween(0.0F);
		private final Tween yAnimation = new Tween(0.0F);

		private HudPartPosition(ConfigValue<Integer> x, ConfigValue<Integer> y) {
			this.x = x;
			this.y = y;
		}

		private void update(float elapsed) {
			xAnimation.target(x.value());
			yAnimation.target(y.value());
			xAnimation.update(elapsed);
			yAnimation.update(elapsed);
		}

		private void setTarget(int x, int y) {
			this.x.set(x);
			this.y.set(y);
			xAnimation.target(x);
			yAnimation.target(y);
		}

		private void setImmediately(int x, int y) {
			this.x.set(x);
			this.y.set(y);
			xAnimation.set(x);
			yAnimation.set(y);
		}

		private int targetX() {
			return x.value();
		}

		private int targetY() {
			return y.value();
		}

		private int currentX() {
			return Math.round(xAnimation.value());
		}

		private int currentY() {
			return Math.round(yAnimation.value());
		}
	}

	private float hudScale() {
		return Math.max(0.75F, Math.min(1.6F, fontSize.value().floatValue()));
	}

	private static final class ModuleState {
		private final Feature feature;
		private boolean enabled = true;
		private float visibility;

		private ModuleState(Feature feature) {
			this.feature = feature;
		}
	}

	private record ModuleRow(String name, float visibility) {
	}

	private record Notice(String featureName, boolean enabled, long createdAt) {
	}
}
