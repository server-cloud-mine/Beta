package com.birowo.client.features.misc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

/**
 * Disconnects locally if the player falls below the configured meta's safe level.
 */
public final class RelogMetaFeature extends Feature {
	private static final Logger LOGGER = LoggerFactory.getLogger("BirowoClient/RelogMeta");
	private static final double SAFE_LEVEL = 63.0D;
	private static final double DISCONNECT_LEVEL = -5.0D;

	private boolean wasAboveSafe;

	public RelogMetaFeature() {
		super("relogmeta", "RelogMeta", "Disconnects locally after falling below Y=-5 once above Y=63.",
				FeatureCategory.MISC);
	}

	@Override
	protected void onEnable() {
		wasAboveSafe = false;
	}

	@Override
	protected void onDisable() {
		wasAboveSafe = false;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();

		if (client.player == null || client.getNetworkHandler() == null) {
			wasAboveSafe = false;
			return;
		}

		double y = client.player.getY();
		if (y >= SAFE_LEVEL) {
			wasAboveSafe = true;
		} else if (wasAboveSafe && y < DISCONNECT_LEVEL) {
			wasAboveSafe = false;
			LOGGER.info("Disconnecting locally after falling below Y={}", DISCONNECT_LEVEL);
			client.disconnect(Text.literal("relog"));
		}
	}
}
