package com.birowo.client.platform.combat;

/**
 * Requests a brief jump input after the player takes damage.
 */
public final class JumpResetController {
	private static boolean enabled;
	private static boolean groundOnly;
	private static int jumpWindowMillis;
	private static long jumpUntil;

	private JumpResetController() {
	}

	public static void configure(boolean enabled, boolean groundOnly, int jumpWindowMillis) {
		JumpResetController.enabled = enabled;
		JumpResetController.groundOnly = groundOnly;
		JumpResetController.jumpWindowMillis = Math.max(0, jumpWindowMillis);

		if (!enabled || JumpResetController.jumpWindowMillis == 0) {
			jumpUntil = 0L;
		}
	}

	public static void onDamage(boolean onGround) {
		if (enabled && jumpWindowMillis > 0 && (!groundOnly || onGround)) {
			jumpUntil = System.nanoTime() + jumpWindowMillis * 1_000_000L;
		}
	}

	public static boolean forceJump() {
		return enabled && System.nanoTime() < jumpUntil;
	}
}
