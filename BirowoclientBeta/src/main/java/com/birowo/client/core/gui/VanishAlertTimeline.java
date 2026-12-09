package com.birowo.client.core.gui;

/**
 * The timing of the Anti-Vanish alert.
 *
 * <p>The head reveal briefly overlaps the warning, followed by the Birowo sign-off. Keeping the
 * timing separate from rendering makes the sequence predictable and testable.
 */
public final class VanishAlertTimeline {
	public static final double HEAD_END = 1.5D;
	public static final double HEAD_FADE_OUT_START = 1.35D;
	public static final double WATCHING_START = 1.25D;
	public static final double WATCHING_FADE_IN_END = 1.75D;
	public static final double WATCHING_FADE_OUT_START = 3.75D;
	public static final double WATCHING_END = 4.5D;
	public static final double GOOD_LUCK_START = 4.5D;
	public static final double GOOD_LUCK_FADE_IN_END = 5.0D;
	public static final double FADE_OUT_START = 7.5D;
	public static final double END = 8.5D;

	public enum Phase {
		HEAD,
		WARNING,
		GOOD_LUCK,
		FINISHED
	}

	/**
	 * One frame of the alert.
	 *
	 * @param phase          the current major phase of the alert
	 * @param headScale      the visual size multiplier for the rotating head
	 * @param headAlpha      the visibility envelope for the head, from {@code 0} to {@code 1}
	 * @param overlayAlpha   the opacity of the subtle alert backdrop
	 * @param impactAlpha    the opacity of the flash that accompanies the sound
	 * @param shakeAmount    how strongly the head shakes, from {@code 0} to {@code 1}
	 * @param watchingAlpha  the opacity of the watching message, from {@code 0} to {@code 1}
	 * @param goodLuckAlpha  the opacity of the sign-off, from {@code 0} to {@code 1}
	 * @param finished       whether the alert has ended
	 */
	public record Frame(Phase phase, double headScale, double headAlpha, double overlayAlpha,
			double impactAlpha, double shakeAmount, double watchingAlpha, double goodLuckAlpha,
			boolean finished) {
	}

	/**
	 * Computes the alert frame at a given moment.
	 *
	 * @param elapsedSeconds the seconds since the alert began
	 * @return the frame to draw
	 */
	public Frame frameAt(double elapsedSeconds) {
		double elapsed = Math.max(0.0D, elapsedSeconds);
		double headProgress = progress(elapsed, 0.0D, HEAD_END);
		double headAlpha = elapsed < HEAD_END
				? 0.05D + 0.5D * Math.sin(headProgress * Math.PI) : 0.0D;
		double headScale = 20.0D / 47.0D;
		double overlayAlpha = 0.62D * smooth(progress(elapsed, 0.0D, 0.12D))
				* (1.0D - smooth(progress(elapsed, HEAD_FADE_OUT_START, HEAD_END)));
		double impactAlpha = 1.0D - smooth(progress(elapsed, 0.0D, 0.3D));
		double shakeAmount = 1.0D - smooth(progress(elapsed, 0.0D, 0.28D));
		double watchingAlpha = smooth(progress(elapsed, WATCHING_START, WATCHING_FADE_IN_END))
				* (1.0D - smooth(progress(elapsed, WATCHING_FADE_OUT_START, WATCHING_END)));
		double goodLuckAlpha = smooth(progress(elapsed, GOOD_LUCK_START, GOOD_LUCK_FADE_IN_END))
				* (1.0D - smooth(progress(elapsed, FADE_OUT_START, END)));
		Phase phase = elapsed < WATCHING_START ? Phase.HEAD
				: elapsed < GOOD_LUCK_START ? Phase.WARNING
						: elapsed < END ? Phase.GOOD_LUCK : Phase.FINISHED;

		return new Frame(phase, headScale, headAlpha, overlayAlpha, impactAlpha, shakeAmount,
				watchingAlpha, goodLuckAlpha, phase == Phase.FINISHED);
	}

	public double headY(double elapsedSeconds, double headSize, double screenHeight) {
		double easedProgress = Easing.cubicOut((float) progress(elapsedSeconds, 0.0D, HEAD_END));
		return -headSize + (screenHeight + headSize) * easedProgress;
	}

	public double headX(double elapsedSeconds, double headSize, double screenWidth) {
		double rawProgress = progress(elapsedSeconds, 0.0D, HEAD_END);
		double easedProgress = Easing.cubicOut((float) rawProgress);
		double radius = Math.min(screenWidth * 0.32D, headSize * 0.8D) * (1.0D - easedProgress);
		double angle = Math.PI + rawProgress * Math.PI * 4.0D;
		return screenWidth / 2.0D + Math.cos(angle) * radius;
	}

	private static double progress(double time, double start, double end) {
		return Easing.clamp01((float) ((time - start) / (end - start)));
	}

	private static double smooth(double value) {
		return Easing.smoothStep((float) value);
	}
}