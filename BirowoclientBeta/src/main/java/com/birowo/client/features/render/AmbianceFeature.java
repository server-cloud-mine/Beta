package com.birowo.client.features.render;

import org.joml.Vector4f;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

/**
 * Tints the world's fog to give the scene a configurable ambience.
 */
public final class AmbianceFeature extends Feature {
	private static AmbianceFeature instance;

	private final ConfigValue<Integer> colour = setting(ConfigValues.ofColor("colour", 0x6E9BC8));
	private final ConfigValue<Integer> intensity = setting(ConfigValues.ofInt("intensity", 35, 0, 100));

	public AmbianceFeature() {
		super("ambiance", "Ambiance", "Applies a configurable colour tint to the world's fog.",
				FeatureCategory.RENDER);
		instance = this;
	}

	public static Vector4f tintFogColour(Vector4f original) {
		AmbianceFeature feature = instance;
		if (feature == null || !feature.enabled() || feature.intensity.value() == 0) {
			return original;
		}

		int tint = feature.colour.value();
		double strength = feature.intensity.value() / 100.0D;

		return new Vector4f(
				blend(original.x, (tint >> 16 & 0xFF) / 255.0F, strength),
				blend(original.y, (tint >> 8 & 0xFF) / 255.0F, strength),
				blend(original.z, (tint & 0xFF) / 255.0F, strength),
				original.w);
	}

	private static float blend(float original, float tint, double strength) {
		return (float) (original + (tint - original) * strength);
	}
}
