package com.birowo.client.features.misc;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.SwingSpeedController;

/**
 * Changes only the local hand-swing animation.
 */
public final class SwingSpeedFeature extends Feature {
	private final ConfigValue<Integer> duration = setting(ConfigValues.ofInt("duration", 20, 0, 100));
	private final ConfigValue<Boolean> smoothMining = setting(ConfigValues.ofBoolean("smooth_mining", false));

	public SwingSpeedFeature() {
		super("swingspeed", "SwingSpeed", "Changes the local hand-swing animation duration.",
				FeatureCategory.MISC);
		duration.format(value -> value + " ticks");
	}

	@Override
	protected void onEnable() {
		updateController();
	}

	@Override
	protected void onDisable() {
		SwingSpeedController.configure(false, 20, false);
	}

	@Override
	public void onTick() {
		updateController();
	}

	private void updateController() {
		SwingSpeedController.configure(true, duration.value(), smoothMining.value());
	}
}
