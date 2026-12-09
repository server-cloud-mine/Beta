package com.birowo.client.features.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

class AmbianceFeatureTest {
	@Test
	void enabledTintChangesFogRgbAndPreservesAlpha() {
		AmbianceFeature feature = new AmbianceFeature();
		Vector4f original = new Vector4f(0.2F, 0.3F, 0.4F, 0.75F);

		assertSame(original, AmbianceFeature.tintFogColour(original));

		feature.setEnabled(true);
		Vector4f tinted = AmbianceFeature.tintFogColour(original);

		assertEquals(0.2F + (110.0F / 255.0F - 0.2F) * 0.35F, tinted.x(), 0.00001F);
		assertEquals(0.3F + (155.0F / 255.0F - 0.3F) * 0.35F, tinted.y(), 0.00001F);
		assertEquals(0.4F + (200.0F / 255.0F - 0.4F) * 0.35F, tinted.z(), 0.00001F);
		assertEquals(original.w(), tinted.w());

		feature.setEnabled(false);
		assertSame(original, AmbianceFeature.tintFogColour(original));
	}
}
