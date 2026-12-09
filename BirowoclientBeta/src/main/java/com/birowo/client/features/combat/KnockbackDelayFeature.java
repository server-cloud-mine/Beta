package com.birowo.client.features.combat;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.KnockbackDelayController;

/**
 * Briefly delays incoming self-velocity packets when a valid player is under the crosshair.
 */
public final class KnockbackDelayFeature extends Feature {
	private final ConfigValue<Double> chance = setting(ConfigValues.ofDouble("chance", 100.0D, 0.0D, 100.0D, 1.0D));
	private final ConfigValue<Integer> airDelay = setting(ConfigValues.ofInt("air_delay", 100, 0, 5000, 5));
	private final ConfigValue<Integer> groundDelay = setting(ConfigValues.ofInt("ground_delay", 50, 0, 5000, 5));
	private final ConfigValue<Boolean> waterCheck = setting(ConfigValues.ofBoolean("water_check", true));

	public KnockbackDelayFeature() {
		super("knockbackdelay", "KnockbackDelay",
				"Delays incoming knockback when a nearby player is under the crosshair.", FeatureCategory.COMBAT);
		chance.format(value -> String.format("%.0f%%", value));
		airDelay.format(value -> value + " ms");
		groundDelay.format(value -> value + " ms");
	}

	@Override
	protected void onEnable() {
		configureController();
	}

	@Override
	protected void onDisable() {
		KnockbackDelayController.disable();
	}

	@Override
	public void onTick() {
		configureController();
		KnockbackDelayController.tick();
	}

	private void configureController() {
		KnockbackDelayController.configure(true, chance.value(), airDelay.value(), groundDelay.value(),
				waterCheck.value());
	}
}
