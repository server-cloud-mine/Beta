package com.birowo.client.features.render;

import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Hand;
import net.minecraft.util.math.RotationAxis;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

/**
 * Applies a configurable first-person item pose.
 */
public final class ItemModelFeature extends Feature {
	private static ItemModelFeature instance;

	private final ConfigValue<Preset> preset = setting(ConfigValues.ofEnum("preset", Preset.WARRIOR));
	private final ConfigValue<Integer> offsetX = setting(ConfigValues.ofInt("offset_x", 0, -100, 100));
	private final ConfigValue<Integer> offsetY = setting(ConfigValues.ofInt("offset_y", 0, -100, 100));
	private final ConfigValue<Integer> offsetZ = setting(ConfigValues.ofInt("offset_z", 0, -100, 100));
	private final ConfigValue<Integer> rotationX = setting(ConfigValues.ofInt("rotation_x", 0, -180, 180));
	private final ConfigValue<Integer> rotationY = setting(ConfigValues.ofInt("rotation_y", 0, -180, 180));
	private final ConfigValue<Integer> rotationZ = setting(ConfigValues.ofInt("rotation_z", 0, -180, 180));
	private final ConfigValue<Integer> scale = setting(ConfigValues.ofInt("scale", 100, 25, 200));

	public ItemModelFeature() {
		super("itemmodel", "ItemModel", "Adjusts the first-person item pose, position, rotation, and scale.",
				FeatureCategory.RENDER);
		preset.format(value -> value == Preset.WARRIOR ? "Warrior weapon pose" : "Vanilla pose");
		offsetX.format(value -> String.format(java.util.Locale.ROOT, "%.2f", value / 100.0D));
		offsetY.format(value -> String.format(java.util.Locale.ROOT, "%.2f", value / 100.0D));
		offsetZ.format(value -> String.format(java.util.Locale.ROOT, "%.2f", value / 100.0D));
		rotationX.format(value -> value + " deg");
		rotationY.format(value -> value + " deg");
		rotationZ.format(value -> value + " deg");
		scale.format(value -> value + "%");
		instance = this;
	}

	public static void transformHeldItem(MatrixStack matrices, Hand hand) {
		ItemModelFeature feature = instance;
		if (feature == null || !feature.enabled()) {
			return;
		}

		float handedness = hand == Hand.OFF_HAND ? -1.0F : 1.0F;
		if (feature.preset.value() == Preset.WARRIOR) {
			matrices.translate(handedness * -0.035F, -0.025F, -0.075F);
			matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-8.0F));
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(handedness * 6.0F));
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(handedness * 8.0F));
			matrices.scale(0.94F, 0.94F, 0.94F);
		}
		matrices.translate(handedness * feature.offsetX.value() / 100.0F,
				feature.offsetY.value() / 100.0F, feature.offsetZ.value() / 100.0F);
		matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(feature.rotationX.value()));
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(feature.rotationY.value()));
		matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(feature.rotationZ.value()));

		float itemScale = feature.scale.value() / 100.0F;
		matrices.scale(itemScale, itemScale, itemScale);
	}

	private enum Preset {
		VANILLA,
		WARRIOR
	}
}
