package com.birowo.client.platform.render;

import java.util.function.IntSupplier;

/**
 * Follows a theme colour and eases changes between its old and new values.
 */
public final class ThemeAccentColor {
	private static final long TRANSITION_NANOS = 420_000_000L;

	private int previous;
	private int current;
	private int target;
	private long transitionStart;
	private boolean initialized;

	/**
	 * @param color the current theme colour, with or without an alpha channel
	 * @return the current eased colour with an opaque alpha channel
	 */
	public int color(IntSupplier color) {
		int requested = color.getAsInt() & 0x00FFFFFF;
		long now = System.nanoTime();

		if (!initialized) {
			previous = requested;
			current = requested;
			target = requested;
			initialized = true;
		} else if (requested != target) {
			previous = current;
			target = requested;
			transitionStart = now;
		}

		double progress = Math.min(1.0D, (double) (now - transitionStart) / TRANSITION_NANOS);
		if (progress >= 1.0D) {
			current = target;
		} else {
			progress = progress * progress * (3.0D - 2.0D * progress);
			int red = blend(previous >> 16 & 0xFF, target >> 16 & 0xFF, progress);
			int green = blend(previous >> 8 & 0xFF, target >> 8 & 0xFF, progress);
			int blue = blend(previous & 0xFF, target & 0xFF, progress);
			current = red << 16 | green << 8 | blue;
		}

		return 0xFF000000 | current;
	}

	private static int blend(int from, int to, double progress) {
		return (int) Math.round(from + (to - from) * progress);
	}
}
