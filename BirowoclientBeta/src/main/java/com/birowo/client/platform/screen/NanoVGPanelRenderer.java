package com.birowo.client.platform.screen;

import java.util.List;

import org.lwjgl.nanovg.NVGColor;
import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.nanovg.NanoVG;
import org.lwjgl.nanovg.NanoVGGL3;
import org.lwjgl.system.MemoryStack;

import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.gui.FeatureVisual;
import com.birowo.client.core.gui.GuiColors;
import com.birowo.client.core.gui.GuiHost;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.features.client.ClientHudFeature;

/**
 * Draws the category cards with NanoVG while Minecraft draws text and item icons.
 */
public final class NanoVGPanelRenderer implements AutoCloseable {
	private long context;

	public record NavigationRow(int y, int height, boolean selected) {
	}

	public void render(List<PanelBox> panels, GuiHost host, ClientHudFeature clientHud, Feature settingsFeature,
			double mouseX, double mouseY, int width, int height, float pixelRatio) {
		if (panels.isEmpty()) {
			return;
		}

		beginFrame(width, height, pixelRatio);

		try (MemoryStack stack = MemoryStack.stackPush()) {
			NVGColor first = NVGColor.malloc(stack);
			NVGColor second = NVGColor.malloc(stack);
			NVGPaint paint = NVGPaint.malloc(stack);

			for (PanelBox panel : panels) {
				drawPanel(panel, host, clientHud, settingsFeature, mouseX, mouseY, first, second, paint);
			}
		} finally {
			NanoVG.nvgEndFrame(context);
		}
	}

	public void renderSearch(PanelBox box, List<Feature> results, float resultsAlpha, boolean focused,
			double mouseX, double mouseY, int width, int height, float pixelRatio) {
		if (box.open() <= 0.001F) {
			return;
		}

		beginFrame(width, height, pixelRatio);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			NVGColor first = NVGColor.malloc(stack);
			NVGColor second = NVGColor.malloc(stack);
			NVGPaint paint = NVGPaint.malloc(stack);
			float alpha = box.open();
			float x = box.x();
			float y = box.y();
			float panelWidth = box.width();
			float panelHeight = box.height();
			float headerHeight = box.sw(GuiTheme.PANEL_HEADER_HEIGHT);
			drawFrame(x, y, panelWidth, panelHeight, headerHeight, alpha,
					box.contains(mouseX, mouseY), first, second, paint);

			if (box.bodyHeight() <= 0) {
				return;
			}

			float bodyTop = y + headerHeight + 1;
			float bodyBottom = bodyTop + box.sw(box.bodyHeight());
			float padding = box.sw(GuiTheme.PANEL_PADDING);
			float fieldTop = bodyTop + padding;
			float fieldHeight = box.sw(GuiTheme.SEARCH_FIELD_HEIGHT);
			float fieldWidth = panelWidth - padding * 2;
			fillRounded(x + padding, fieldTop, fieldWidth, fieldHeight, GuiTheme.CORNER_RADIUS,
					GuiTheme.TOGGLE_OFF_TRACK, alpha, first);
			strokeRounded(x + padding, fieldTop, fieldWidth, fieldHeight, GuiTheme.CORNER_RADIUS,
					GuiColors.withAlpha(focused ? GuiTheme.FOCUS_BORDER : GuiTheme.PANEL_BORDER, alpha), first);
			if (focused) {
				drawGlow(x + padding, fieldTop, fieldWidth, fieldHeight, GuiTheme.CORNER_RADIUS,
						GuiTheme.ACCENT, alpha * 0.45F, first, second, paint);
			}

			float rowTop = fieldTop + fieldHeight + padding;
			float rowHeight = box.sw(GuiTheme.SEARCH_ROW_HEIGHT);
			NanoVG.nvgSave(context);
			NanoVG.nvgScissor(context, x + 1, bodyTop, panelWidth - 2, bodyBottom - bodyTop);
			for (int index = 0; index < results.size(); index++) {
				float resultY = rowTop + index * rowHeight;
				if (resultY + rowHeight > bodyBottom) {
					break;
				}
				if (box.contains(mouseX, mouseY) && mouseY >= resultY && mouseY < resultY + rowHeight) {
					fillHorizontalGradient(x + 1, resultY, panelWidth - 2, rowHeight,
							GuiColors.withAlpha(GuiTheme.ROW_HOVER, resultsAlpha * alpha),
							GuiColors.withAlpha(GuiTheme.ROW_HOVER, 0.0F), first, second, paint);
				}
			}
			NanoVG.nvgResetScissor(context);
			NanoVG.nvgRestore(context);
		} finally {
			NanoVG.nvgEndFrame(context);
		}
	}

	public void renderSidebar(int x, int y, int width, int height,
			List<NavigationRow> rows, List<Integer> separators, double mouseX, double mouseY,
			int screenWidth, int screenHeight, float pixelRatio) {
		beginFrame(screenWidth, screenHeight, pixelRatio);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			NVGColor first = NVGColor.malloc(stack);
			NVGColor second = NVGColor.malloc(stack);
			NVGPaint paint = NVGPaint.malloc(stack);

			drawShadow(x, y, width, height, GuiTheme.PANEL_RADIUS, first, second, paint);
			fillRounded(x, y, width, height, GuiTheme.PANEL_RADIUS, GuiTheme.PANEL_BACKGROUND, 1.0F, first);
			strokeRounded(x, y, width, height, GuiTheme.PANEL_RADIUS, GuiTheme.PANEL_BORDER, first);
			for (int separator : separators) {
				NanoVG.nvgBeginPath(context);
				NanoVG.nvgRect(context, x + 10, separator, width - 20, 1);
				setColor(first, GuiTheme.SEPARATOR, 1.0F);
				NanoVG.nvgFillColor(context, first);
				NanoVG.nvgFill(context);
			}

			for (NavigationRow row : rows) {
				boolean hovered = mouseX >= x + 4 && mouseX < x + width - 4
						&& mouseY >= row.y() && mouseY < row.y() + row.height();
				if (!row.selected() && !hovered) {
					continue;
				}

				fillRounded(x + 5, row.y() + 1, width - 10, row.height() - 2, GuiTheme.CORNER_RADIUS,
						row.selected() ? GuiTheme.ROW_HOVER : 0xFF20252B, row.selected() ? 1.0F : 0.48F, first);
				if (row.selected()) {
					fillRounded(x + 1, row.y() + 4, 2, Math.max(1, row.height() - 8), 1,
							GuiTheme.ACCENT, 1.0F, first);
				}
			}
		} finally {
			NanoVG.nvgEndFrame(context);
		}
	}

	@Override
	public void close() {
		if (context != 0L) {
			NanoVGGL3.nvgDelete(context);
			context = 0L;
		}
	}

	private void beginFrame(int width, int height, float pixelRatio) {
		if (context == 0L) {
			context = NanoVGGL3.nvgCreate(NanoVGGL3.NVG_ANTIALIAS | NanoVGGL3.NVG_STENCIL_STROKES);
			if (context == 0L) {
				throw new IllegalStateException("NanoVG could not create an OpenGL 3 context");
			}
		}

		NanoVG.nvgBeginFrame(context, width, height, pixelRatio);
	}

	private void drawPanel(PanelBox box, GuiHost host, ClientHudFeature clientHud, Feature settingsFeature,
			double mouseX, double mouseY, NVGColor first, NVGColor second, NVGPaint paint) {
		float alpha = box.open();
		if (alpha <= 0.001F) {
			return;
		}

		float x = box.x();
		float y = box.y();
		float width = box.width();
		float height = box.height();
		float headerHeight = box.sw(GuiTheme.PANEL_HEADER_HEIGHT);

		drawFrame(x, y, width, height, headerHeight, alpha,
				box.contains(mouseX, mouseY), first, second, paint);

		if (box.bodyHeight() <= 0) {
			return;
		}

		float bodyTop = y + headerHeight + 1;
		float bodyBottom = bodyTop + box.sw(box.bodyHeight());
		float rowHeight = box.sw(GuiTheme.ROW_HEIGHT);
		float scroll = box.state().scroll() * box.scale();

		NanoVG.nvgSave(context);
		NanoVG.nvgScissor(context, x + 1, bodyTop, width - 2, bodyBottom - bodyTop);

		for (int index = 0; index < box.features().size(); index++) {
			float rowTop = bodyTop + index * rowHeight - scroll;
			if (rowTop + rowHeight <= bodyTop || rowTop >= bodyBottom) {
				continue;
			}

			Feature feature = box.features().get(index);
			FeatureVisual visual = host.visualFor(feature);
			boolean hovered = box.contains(mouseX, mouseY) && mouseY >= rowTop && mouseY < rowTop + rowHeight;
			visual.setHovered(hovered);
			drawFeatureRow(box, visual, rowTop, rowHeight, alpha, feature == settingsFeature,
					clientHud, first, second, paint);
		}

		NanoVG.nvgResetScissor(context);
		NanoVG.nvgRestore(context);
	}

	private void drawFrame(float x, float y, float width, float height, float headerHeight, float alpha,
			boolean hovered, NVGColor first, NVGColor second, NVGPaint paint) {
		float radius = GuiTheme.PANEL_RADIUS;
		drawShadow(x, y, width, height, radius, first, second, paint);
		fillRounded(x, y, width, height, radius, GuiTheme.PANEL_BACKGROUND, alpha, first);
		fillHeader(x, y, width, headerHeight, radius, alpha, first, second, paint);
		strokeRounded(x, y, width, height, radius,
				GuiColors.withAlpha(hovered ? GuiTheme.PANEL_BORDER_ACTIVE : GuiTheme.PANEL_BORDER, alpha), first);
	}

	private void drawFeatureRow(PanelBox box, FeatureVisual visual, float y, float height, float alpha,
			boolean selected, ClientHudFeature clientHud, NVGColor first, NVGColor second, NVGPaint paint) {
		float x = box.x();
		float width = box.width();
		float radius = GuiTheme.CORNER_RADIUS;
		float toggleWidth = box.sw(GuiTheme.TOGGLE_WIDTH);
		float toggleHeight = box.sw(GuiTheme.TOGGLE_HEIGHT);
		float toggleX = x + width - box.sw(GuiTheme.PANEL_PADDING) - toggleWidth;
		float toggleY = y + (height - toggleHeight) / 2.0F;

		if (visual.toggleAmount() > 0.01F) {
			fillRounded(x + 4, y + 2, width - 8, height - 4, radius, GuiTheme.MODULE_ACTIVE_FILL,
					visual.toggleAmount() * alpha, first);
		}

		float hoverAlpha = Math.max(visual.hoverAmount(), selected ? 0.55F : 0.0F);
		if (hoverAlpha > 0.01F) {
			fillRounded(x + 3, y + 2, width - 6, height - 4, radius, GuiTheme.ROW_HOVER,
					hoverAlpha * alpha, first);
		}

		if (clientHud != null && clientHud.moduleRowGlow() && visual.toggleAmount() > 0.01F) {
			drawGlow(x + 3, y + 2, width - 6, height - 4, radius,
					0xFF000000 | clientHud.moduleRowGlowColour() & 0x00FFFFFF,
					visual.toggleAmount() * alpha, first, second, paint);
		}

		float indicatorHeight = Math.max(4, (height - 8) * visual.toggleAmount());
		fillRounded(x + 3, y + (height - indicatorHeight) / 2.0F, 2, indicatorHeight, 1,
				GuiTheme.ACCENT, visual.toggleAmount() * alpha, first);

		int dotsColor = GuiColors.withAlpha(
				visual.hoverAmount() > 0.01F || selected ? GuiTheme.PRIMARY_TEXT : GuiTheme.SECONDARY_TEXT, alpha);
		for (int index = 0; index < 3; index++) {
			fillCircle(toggleX - box.sw(14) + index * box.sw(3), y + height / 2.0F, 1, dotsColor, first);
		}

		drawToggle(toggleX, toggleY, toggleWidth, toggleHeight, visual.toggleAmount(), alpha, first, second, paint);
	}

	private void drawToggle(float x, float y, float width, float height, float amount, float alpha,
			NVGColor first, NVGColor second, NVGPaint paint) {
		float progress = Math.max(0.0F, Math.min(1.0F, amount));
		int track = GuiColors.lerp(GuiTheme.TOGGLE_OFF_TRACK, GuiTheme.TOGGLE_ON_TRACK, progress);
		fillRounded(x, y, width, height, height / 2, track, alpha, first);
		strokeRounded(x, y, width, height, height / 2,
				GuiColors.withAlpha(GuiTheme.PANEL_BORDER_ACTIVE, progress * alpha), first);

		float knobSize = height - 4;
		float travel = Math.max(width - knobSize - 4, 0);
		float knobX = x + 2 + travel * progress;
		float knobY = y + (height - knobSize) / 2.0F;
		fillCircle(knobX + knobSize / 2.0F, knobY + knobSize / 2.0F, knobSize / 2.0F,
				GuiColors.withAlpha(GuiColors.lerp(GuiTheme.TOGGLE_OFF, GuiTheme.ACCENT_BRIGHT, progress), alpha),
				first);

		if (progress > 0.01F) {
			drawGlow(x, y, width, height, height / 2, GuiTheme.ACCENT,
					progress * alpha * 0.2F, first, second, paint);
		}
	}

	private void drawShadow(float x, float y, float width, float height, float radius, NVGColor first,
			NVGColor second, NVGPaint paint) {
		setColor(first, GuiTheme.PANEL_SHADOW, 0.8F);
		setColor(second, 0x00000000, 0.0F);
		NanoVG.nvgBeginPath(context);
		NanoVG.nvgRoundedRect(context, x - 8, y - 4, width + 16, height + 12, radius + 8);
		NanoVG.nvgBoxGradient(context, x - 8, y - 4, width + 16, height + 12,
				radius + 8, 12, first, second, paint);
		NanoVG.nvgFillPaint(context, paint);
		NanoVG.nvgFill(context);
	}

	private void fillHeader(float x, float y, float width, float height, float radius, float alpha,
			NVGColor first, NVGColor second, NVGPaint paint) {
		setColor(first, GuiTheme.PANEL_HEADER_TOP, alpha);
		setColor(second, GuiTheme.PANEL_HEADER_BOTTOM, alpha);
		NanoVG.nvgBeginPath(context);
		NanoVG.nvgRoundedRectVarying(context, x, y, width, height, radius, radius, 0, 0);
		NanoVG.nvgLinearGradient(context, x, y, x, y + height, first, second, paint);
		NanoVG.nvgFillPaint(context, paint);
		NanoVG.nvgFill(context);
	}

	private void fillHorizontalGradient(float x, float y, float width, float height, int leftColor,
			int rightColor, NVGColor first, NVGColor second, NVGPaint paint) {
		setColor(first, leftColor, 1.0F);
		setColor(second, rightColor, 1.0F);
		NanoVG.nvgBeginPath(context);
		NanoVG.nvgRect(context, x, y, width, height);
		NanoVG.nvgLinearGradient(context, x, y, x + width, y, first, second, paint);
		NanoVG.nvgFillPaint(context, paint);
		NanoVG.nvgFill(context);
	}

	private void fillRounded(float x, float y, float width, float height, float radius, int color, float alpha,
			NVGColor fillColor) {
		setColor(fillColor, color, alpha);
		NanoVG.nvgBeginPath(context);
		NanoVG.nvgRoundedRect(context, x, y, width, height, radius);
		NanoVG.nvgFillColor(context, fillColor);
		NanoVG.nvgFill(context);
	}

	private void strokeRounded(float x, float y, float width, float height, float radius, int color,
			NVGColor strokeColor) {
		setColor(strokeColor, color, 1.0F);
		NanoVG.nvgBeginPath(context);
		NanoVG.nvgRoundedRect(context, x, y, width, height, radius);
		NanoVG.nvgStrokeColor(context, strokeColor);
		NanoVG.nvgStrokeWidth(context, 1.0F);
		NanoVG.nvgStroke(context);
	}

	private void fillCircle(float x, float y, float radius, int color, NVGColor fillColor) {
		setColor(fillColor, color, 1.0F);
		NanoVG.nvgBeginPath(context);
		NanoVG.nvgCircle(context, x, y, radius);
		NanoVG.nvgFillColor(context, fillColor);
		NanoVG.nvgFill(context);
	}

	private void drawGlow(float x, float y, float width, float height, float radius, int color, float alpha,
			NVGColor first, NVGColor second, NVGPaint paint) {
		setColor(first, color, alpha);
		setColor(second, color, 0.0F);
		NanoVG.nvgBeginPath(context);
		NanoVG.nvgRoundedRect(context, x - 4, y - 3, width + 8, height + 6, radius + 3);
		NanoVG.nvgBoxGradient(context, x - 4, y - 3, width + 8, height + 6,
				radius + 3, 10, first, second, paint);
		NanoVG.nvgFillPaint(context, paint);
		NanoVG.nvgFill(context);
	}

	private static void setColor(NVGColor output, int color, float alpha) {
		float opacity = (color >>> 24 & 0xFF) / 255.0F * Math.max(0.0F, Math.min(1.0F, alpha));
		NanoVG.nvgRGBAf((color >>> 16 & 0xFF) / 255.0F, (color >>> 8 & 0xFF) / 255.0F,
				(color & 0xFF) / 255.0F, opacity, output);
	}
}
