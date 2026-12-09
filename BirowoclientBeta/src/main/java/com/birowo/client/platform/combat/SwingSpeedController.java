package com.birowo.client.platform.combat;

/**
 * Supplies the local hand-swing settings to the entity mixin.
 */
public final class SwingSpeedController {
	private static boolean enabled;
	private static int duration = 20;
	private static boolean smoothMining;

	private SwingSpeedController() {
	}

	public static void configure(boolean enabled, int duration, boolean smoothMining) {
		SwingSpeedController.enabled = enabled;
		SwingSpeedController.duration = Math.max(1, duration);
		SwingSpeedController.smoothMining = smoothMining;
	}

	public static boolean enabled() {
		return enabled;
	}

	public static int duration() {
		return duration;
	}

	public static boolean smoothMining() {
		return smoothMining;
	}
}
