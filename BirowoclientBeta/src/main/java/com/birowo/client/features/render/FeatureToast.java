package com.birowo.client.features.render;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

import com.birowo.client.core.gui.GuiTheme;

/**
 * Small, stacked HUD notices for the two chunk-finder features.
 */
final class FeatureToast {
	private static final int MAX_NOTICES = 4;
	private static final int MAX_WIDTH = 203;
	private static final int HEIGHT = 34;
	private static final long HOLD_NANOS = 2_000_000_000L;
	private static final long FADE_NANOS = 150_000_000L;

	private final List<Notice> notices = new ArrayList<>();

	void show(String title, String detail) {
		long now = System.nanoTime();
		for (Notice notice : notices) {
			if (notice.title.equals(title) && notice.detail.equals(detail)) {
				notice.createdAt = now;
				return;
			}
		}

		if (notices.size() == MAX_NOTICES) {
			notices.remove(0);
		}
		notices.add(new Notice(title, detail, now));
	}

	void render(DrawContext context, IntSupplier accent) {
		long now = System.nanoTime();
		notices.removeIf(notice -> now - notice.createdAt >= HOLD_NANOS + FADE_NANOS);
		if (notices.isEmpty()) {
			return;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		int width = context.getScaledWindowWidth();
		int height = context.getScaledWindowHeight();
		int stackOffset = 0;
		int accentColor = accent.getAsInt();

		for (int index = notices.size() - 1; index >= 0; index--) {
			Notice notice = notices.get(index);
			long age = now - notice.createdAt;
			float opacity = age < FADE_NANOS
					? (float) age / FADE_NANOS
					: age > HOLD_NANOS ? 1.0F - (float) (age - HOLD_NANOS) / FADE_NANOS : 1.0F;
			String title = client.textRenderer.trimToWidth(notice.title, MAX_WIDTH - 42);
			String detail = client.textRenderer.trimToWidth(notice.detail, MAX_WIDTH - 42);
			int boxWidth = Math.min(MAX_WIDTH,
					Math.max(140, Math.max(client.textRenderer.getWidth(title),
							client.textRenderer.getWidth(detail)) + 42));
			int left = width - 8 - boxWidth;
			int top = height - 8 - HEIGHT - stackOffset;
			int background = withOpacity(0xB20D1219, opacity);
			int border = withOpacity(0xFF252A31, opacity);

			context.fill(left - 1, top - 1, left + boxWidth + 1, top + HEIGHT + 1, border);
			context.fill(left, top, left + boxWidth, top + HEIGHT, background);
			context.fill(left, top, left + 3, top + HEIGHT, withOpacity(accentColor, opacity));
			context.drawTextWithShadow(client.textRenderer, title, left + 10, top + 5,
					withOpacity(GuiTheme.PRIMARY_TEXT, opacity));
			context.drawTextWithShadow(client.textRenderer, detail, left + 10, top + 18,
					withOpacity(0xFFB4BDC7, opacity));
			stackOffset += HEIGHT + 4;
		}
	}

	private static int withOpacity(int argb, float opacity) {
		int alpha = Math.round((argb >>> 24) * Math.max(0.0F, Math.min(1.0F, opacity)));
		return alpha << 24 | argb & 0x00FFFFFF;
	}

	private static final class Notice {
		private final String title;
		private final String detail;
		private long createdAt;

		private Notice(String title, String detail, long createdAt) {
			this.title = title;
			this.detail = detail;
			this.createdAt = createdAt;
		}
	}
}
