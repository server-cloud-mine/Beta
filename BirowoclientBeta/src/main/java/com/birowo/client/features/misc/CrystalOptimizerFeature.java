package com.birowo.client.features.misc;

import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.CrystalOptimizerController;

/**
 * Removes attacked end crystals locally when the player is not weakened.
 */
public final class CrystalOptimizerFeature extends Feature {
	public CrystalOptimizerFeature() {
		super("crystaloptimizer", "CrystalOptimizer",
				"Removes attacked crystals from the local world immediately.", FeatureCategory.MISC);
	}

	@Override
	protected void onEnable() {
		CrystalOptimizerController.configure(true);
	}

	@Override
	protected void onDisable() {
		CrystalOptimizerController.configure(false);
	}
}
