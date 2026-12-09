package com.birowo.client.platform.screen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.joml.Matrix3x2fStack;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.gui.GuiColors;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.features.client.ClientHudFeature;
import com.birowo.client.features.client.PlayerRadarFeature;
import com.birowo.client.platform.render.HudRenderable;

/**
 * Lets the player reposition individual HUD layers.
 */
public final class HudLayoutScreen extends Screen {
	private static final float MAX_FRAME_SECONDS = 0.1F;
	private static final int TARGET_ROW_HEIGHT = 18;
	private static final int TARGET_PANEL_Y = 48;
	private static final int TARGET_PANEL_WIDTH = 148;

	private final Screen previous;
	private final List<Target> targets = new ArrayList<>();
	private final Set<Feature> changedFeatures = new LinkedHashSet<>();
	private int selectedIndex;
	private boolean dragging;
	private double dragStartX;
	private double dragStartY;
	private int startOffsetX;
	private int startOffsetY;
	private float targetScroll;
	private long previousFrameNanos;

	public HudLayoutScreen(Screen previous, Feature initialFeature, Collection<Feature> features) {
		super(Text.literal("Birowo HUD layout"));
		this.previous = previous;
		for (Feature feature : features) {
			if (feature instanceof ClientHudFeature clientHud) {
				for (ClientHudFeature.LayoutPart part : List.of(
						ClientHudFeature.LayoutPart.MODULE_LIST,
						ClientHudFeature.LayoutPart.XYZ,
						ClientHudFeature.LayoutPart.FPS)) {
					targets.add(new Target(clientHud, part));
				}
			} else if (feature instanceof PlayerRadarFeature && feature instanceof HudRenderable) {
				feature.initializeHudLayout();
				targets.add(new Target(feature, null));
			}
		}

		for (int index = 0; index < targets.size(); index++) {
			Target target = targets.get(index);
			if (target.feature == initialFeature
					&& (target.part == null || target.part == ClientHudFeature.LayoutPart.MODULE_LIST)) {
				selectedIndex = index;
				break;
			}
		}
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(0, 0, width, height, GuiColors.withAlpha(GuiTheme.BACKDROP, 0.72F));

		long now = System.nanoTime();
		float elapsed = previousFrameNanos == 0L ? 0.0F
				: Math.min(MAX_FRAME_SECONDS, (now - previousFrameNanos) / 1_000_000_000.0F);
		previousFrameNanos = now;

		Target selected = selectedTarget();
		drawPreviews(context, elapsed, selected);
		drawTargetSelector(context, mouseX, mouseY);
		drawInstruction(context, selected);
		drawResetButton(context, mouseX, mouseY);
	}

	private void drawPreviews(DrawContext context, float elapsed, Target selected) {
		for (Target target : targets) {
			Feature feature = target.feature;
			if (target.part != null) {
				continue;
			}

			int offsetX = feature.enabled()
					? feature.currentHudOffsetX()
					: feature.updateHudOffsetX(elapsed);
			int offsetY = feature.enabled()
					? feature.currentHudOffsetY()
					: feature.updateHudOffsetY(elapsed);
			if (target != selected || !(feature instanceof HudRenderable renderable)) {
				continue;
			}

			Matrix3x2fStack matrices = context.getMatrices();
			matrices.pushMatrix();
			try {
				matrices.translate(offsetX, offsetY);
				renderable.onHudRender(context, MinecraftClient.getInstance().getRenderTickCounter());
			} finally {
				matrices.popMatrix();
			}

			if (!feature.enabled()) {
				drawPreviewBadge(context, feature.displayName(), offsetX, offsetY);
			}
		}

		if (selected.part != null && selected.feature instanceof ClientHudFeature clientHud) {
			clientHud.renderLayoutPreview(context, width, height, selected.part);
		}
	}

	private void drawTargetSelector(DrawContext context, int mouseX, int mouseY) {
		int panelX = targetPanelX();
		int visibleRows = Math.max(1, Math.min(targets.size(),
				Math.max(1, (height - TARGET_PANEL_Y - 70) / TARGET_ROW_HEIGHT)));
		int panelHeight = visibleRows * TARGET_ROW_HEIGHT + 8;
		GuiShapes.fillRounded(context, panelX, TARGET_PANEL_Y, TARGET_PANEL_WIDTH, panelHeight,
				GuiTheme.CORNER_RADIUS, GuiTheme.PANEL_BACKGROUND);
		GuiShapes.strokeRounded(context, panelX, TARGET_PANEL_Y, TARGET_PANEL_WIDTH, panelHeight,
				GuiTheme.CORNER_RADIUS, GuiTheme.PANEL_BORDER);

		context.enableScissor(panelX + 2, TARGET_PANEL_Y + 4,
				panelX + TARGET_PANEL_WIDTH - 2, TARGET_PANEL_Y + panelHeight - 4);
		int firstIndex = (int) targetScroll;
		for (int row = 0; row < visibleRows; row++) {
			int index = firstIndex + row;
			if (index >= targets.size()) {
				break;
			}
			int rowY = TARGET_PANEL_Y + 4 + row * TARGET_ROW_HEIGHT;
			Target target = targets.get(index);
			boolean selected = index == selectedIndex;
			boolean hovered = mouseX >= panelX && mouseX < panelX + TARGET_PANEL_WIDTH
					&& mouseY >= rowY && mouseY < rowY + TARGET_ROW_HEIGHT;
			if (selected || hovered) {
				GuiShapes.fillRounded(context, panelX + 3, rowY,
						TARGET_PANEL_WIDTH - 6, TARGET_ROW_HEIGHT - 1, GuiTheme.CORNER_RADIUS,
						selected ? GuiTheme.ROW_HOVER : GuiColors.withAlpha(GuiTheme.ROW_HOVER, 0.55F));
			}
			String label = textRenderer.trimToWidth(target.label(), TARGET_PANEL_WIDTH - 16);
			context.drawTextWithShadow(textRenderer, Text.literal(label),
					panelX + 8, rowY + (TARGET_ROW_HEIGHT - textRenderer.fontHeight) / 2,
					selected ? GuiTheme.PRIMARY_TEXT : GuiTheme.SECONDARY_TEXT);
		}
		context.disableScissor();
	}

	private void drawInstruction(DrawContext context, Target selected) {
		String instruction = dragging ? "Release to place  ·  Esc to save"
				: "Drag to move " + selected.label() + "  ·  Esc to save";
		int instructionWidth = textRenderer.getWidth(instruction);
		int boxWidth = Math.min(width - 16, instructionWidth + 20);
		int boxX = (width - boxWidth) / 2;
		int boxY = 16;
		GuiShapes.fillRounded(context, boxX, boxY, boxWidth, 20, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_BACKGROUND);
		GuiShapes.strokeRounded(context, boxX, boxY, boxWidth, 20, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_BORDER);
		context.drawTextWithShadow(textRenderer,
				Text.literal(textRenderer.trimToWidth(instruction, Math.max(1, boxWidth - 12))),
				boxX + 6, boxY + 6, GuiTheme.PRIMARY_TEXT);
	}

	private void drawResetButton(DrawContext context, int mouseX, int mouseY) {
		int resetWidth = 94;
		int resetHeight = 20;
		int resetX = (width - resetWidth) / 2;
		int resetY = resetButtonY();
		boolean hovered = mouseX >= resetX && mouseX < resetX + resetWidth
				&& mouseY >= resetY && mouseY < resetY + resetHeight;
		GuiShapes.fillRounded(context, resetX, resetY, resetWidth, resetHeight, GuiTheme.CORNER_RADIUS,
				hovered ? GuiTheme.ROW_HOVER : GuiTheme.PANEL_BACKGROUND);
		GuiShapes.strokeRounded(context, resetX, resetY, resetWidth, resetHeight, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_BORDER);
		context.drawCenteredTextWithShadow(textRenderer, Text.literal("Reset position"),
				width / 2, resetY + (resetHeight - textRenderer.fontHeight) / 2, GuiTheme.PRIMARY_TEXT);
	}

	private void drawPreviewBadge(DrawContext context, String label, int offsetX, int offsetY) {
		int badgeWidth = textRenderer.getWidth(label) + 16;
		int badgeX = clamp(width / 2 + offsetX - badgeWidth / 2, 4, Math.max(4, width - badgeWidth - 4));
		int badgeY = clamp(height / 2 + offsetY - 10, 4, Math.max(4, height - 24));
		GuiShapes.fillRounded(context, badgeX, badgeY, badgeWidth, 20, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_BACKGROUND);
		GuiShapes.strokeRounded(context, badgeX, badgeY, badgeWidth, 20, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_BORDER_ACTIVE);
		context.drawCenteredTextWithShadow(textRenderer, Text.literal(label),
				badgeX + badgeWidth / 2, badgeY + (20 - textRenderer.fontHeight) / 2, GuiTheme.PRIMARY_TEXT);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (click.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			return true;
		}
		if (isInsideTargetList(click.x(), click.y())) {
			int row = (int) ((click.y() - TARGET_PANEL_Y - 4) / TARGET_ROW_HEIGHT);
			int index = (int) targetScroll + row;
			int visibleRows = Math.max(1, Math.min(targets.size(),
					Math.max(1, (height - TARGET_PANEL_Y - 70) / TARGET_ROW_HEIGHT)));
			if (row >= 0 && row < visibleRows && index >= 0 && index < targets.size()) {
				selectedIndex = index;
			}
			return true;
		}

		int resetWidth = 94;
		int resetHeight = 20;
		int resetX = (width - resetWidth) / 2;
		int resetY = resetButtonY();
		if (click.x() >= resetX && click.x() < resetX + resetWidth
				&& click.y() >= resetY && click.y() < resetY + resetHeight) {
			resetSelectedTarget();
			return true;
		}

		Target selected = selectedTarget();
		dragging = true;
		dragStartX = click.x();
		dragStartY = click.y();
		startOffsetX = targetOffsetX(selected);
		startOffsetY = targetOffsetY(selected);
		return true;
	}

	@Override
	public boolean mouseDragged(Click click, double deltaX, double deltaY) {
		if (dragging && click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			Target selected = selectedTarget();
			int x = clamp(startOffsetX + (int) Math.round(click.x() - dragStartX), -width, width);
			int y = clamp(startOffsetY + (int) Math.round(click.y() - dragStartY), -height, height);
			if (selected.part == null) {
				selected.feature.setHudOffset(x, y);
			} else if (selected.feature instanceof ClientHudFeature clientHud) {
				clientHud.setLayoutOffsetImmediately(selected.part, x, y);
			}
			changedFeatures.add(selected.feature);
		}
		return true;
	}

	@Override
	public boolean mouseReleased(Click click) {
		dragging = false;
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		if (!isInsideTargetList(mouseX, mouseY)) {
			return false;
		}
		int visibleRows = Math.max(1, (height - TARGET_PANEL_Y - 70) / TARGET_ROW_HEIGHT);
		targetScroll = clamp(targetScroll - (float) vertical,
				0.0F, Math.max(0, targets.size() - visibleRows));
		return true;
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (key.isEscape()) {
			close();
			return true;
		}
		return true;
	}

	@Override
	public void close() {
		changedFeatures.forEach(Feature::saveSettings);
		if (client != null) {
			client.setScreen(previous);
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	private Target selectedTarget() {
		return targets.get(Math.max(0, Math.min(selectedIndex, targets.size() - 1)));
	}

	private int targetOffsetX(Target target) {
		return target.part == null ? target.feature.targetHudOffsetX()
				: ((ClientHudFeature) target.feature).layoutOffsetX(target.part);
	}

	private int targetOffsetY(Target target) {
		return target.part == null ? target.feature.targetHudOffsetY()
				: ((ClientHudFeature) target.feature).layoutOffsetY(target.part);
	}

	private void resetSelectedTarget() {
		Target target = selectedTarget();
		if (target.part == null) {
			target.feature.resetHudOffset();
		} else {
			((ClientHudFeature) target.feature).resetLayoutOffset(target.part);
		}
		changedFeatures.add(target.feature);
	}

	private boolean isInsideTargetList(double mouseX, double mouseY) {
		int panelX = targetPanelX();
		int visibleRows = Math.max(1, Math.min(targets.size(),
				Math.max(1, (height - TARGET_PANEL_Y - 70) / TARGET_ROW_HEIGHT)));
		int panelHeight = visibleRows * TARGET_ROW_HEIGHT + 8;
		return mouseX >= panelX && mouseX < panelX + TARGET_PANEL_WIDTH
				&& mouseY >= TARGET_PANEL_Y && mouseY < TARGET_PANEL_Y + panelHeight;
	}

	private int targetPanelX() {
		return Math.max(8, width - TARGET_PANEL_WIDTH - 8);
	}

	private int resetButtonY() {
		return Math.max(4, height - 32);
	}

	private static int clamp(int value, int minimum, int maximum) {
		return Math.max(minimum, Math.min(value, maximum));
	}

	private static float clamp(float value, float minimum, float maximum) {
		return Math.max(minimum, Math.min(value, maximum));
	}

	private record Target(Feature feature, ClientHudFeature.LayoutPart part) {
		private String label() {
			return part == null ? feature.displayName() : feature.displayName() + " · " + part.label();
		}
	}
}
