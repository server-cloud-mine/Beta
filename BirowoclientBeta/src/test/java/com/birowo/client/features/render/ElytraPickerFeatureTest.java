package com.birowo.client.features.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ElytraPickerFeatureTest {
	@Test
	void pickupRangeIncludesItsBoundaryAndRejectsFartherStands() {
		assertTrue(ElytraPickerFeature.isWithinPickupDistance(16.0D, 4));
		assertFalse(ElytraPickerFeature.isWithinPickupDistance(16.01D, 4));
	}
}
