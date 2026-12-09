package com.birowo.client.platform.combat;

/**
 * Prevents vanilla use handling from bypassing FastEXP's throw interval.
 */
public final class FastExpController {
	private static volatile boolean cancelVanillaUse;

	private FastExpController() {
	}

	public static void setCancelVanillaUse(boolean cancel) {
		cancelVanillaUse = cancel;
	}

	public static boolean cancelVanillaUse() {
		return cancelVanillaUse;
	}
}
