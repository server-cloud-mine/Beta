package com.birowo.client.features.misc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.Vec3d;

final class AntiVanishFeatureTest {
	@Test
	void confirmsOnlyAFormerlyListedPlayerWhoseEntityRemainsAfterGracePeriod() {
		long now = 5_000_000_000L;
		long listedAt = now - 1_000_000_000L;

		assertTrue(AntiVanishFeature.isTabVanishConfirmed(true, false, true, listedAt, now));
		assertFalse(AntiVanishFeature.isTabVanishConfirmed(true, false, true, now - 999_999_999L, now));
		assertFalse(AntiVanishFeature.isTabVanishConfirmed(true, true, true, listedAt, now));
		assertFalse(AntiVanishFeature.isTabVanishConfirmed(true, false, false, listedAt, now));
		assertFalse(AntiVanishFeature.isTabVanishConfirmed(false, false, true, listedAt, now));
	}

	@Test
	void confirmsAPluginVanishOnlyAfterTheTabHideGracePeriod() {
		long now = 8_000_000_000L;

		assertTrue(AntiVanishFeature.isPluginVanishConfirmed(true, now - 1_000_000_000L, now));
		assertFalse(AntiVanishFeature.isPluginVanishConfirmed(true, now - 999_999_999L, now));
		assertFalse(AntiVanishFeature.isPluginVanishConfirmed(false, now - 2_000_000_000L, now));
	}

	@Test
	void maximumDistanceIncludesTheBoundaryButRejectsPlayersBeyondIt() {
		Vec3d local = Vec3d.ZERO;

		assertTrue(AntiVanishFeature.isWithinMaxDistance(local, new Vec3d(64.0D, 0.0D, 0.0D), 64));
		assertFalse(AntiVanishFeature.isWithinMaxDistance(local, new Vec3d(64.01D, 0.0D, 0.0D), 64));
		assertFalse(AntiVanishFeature.isWithinMaxDistance(local, null, 64));
	}

	@Test
	void zeroDistanceLimitMeansUnlimitedRange() {
		assertTrue(AntiVanishFeature.isWithinMaxDistance(Vec3d.ZERO, new Vec3d(10_000.0D, 0.0D, 0.0D), 0));
		assertFalse(AntiVanishFeature.isWithinMaxDistance(Vec3d.ZERO, null, 0));
	}
}
