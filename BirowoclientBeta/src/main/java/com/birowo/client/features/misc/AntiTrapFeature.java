package com.birowo.client.features.misc;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.AbstractSignEditScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.vehicle.AbstractBoatEntity;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.AntiTrapController;

/**
 * Filters trap-bait entities and sign-editor screens near the player.
 */
public final class AntiTrapFeature extends Feature {
	private final ConfigValue<Boolean> armorStands = setting(ConfigValues.ofBoolean("armor_stands", true));
	private final ConfigValue<Boolean> minecarts = setting(ConfigValues.ofBoolean("minecarts", true));
	private final ConfigValue<Boolean> itemFrames = setting(ConfigValues.ofBoolean("item_frames", false));
	private final ConfigValue<Boolean> boats = setting(ConfigValues.ofBoolean("boats", false));
	private final ConfigValue<Boolean> endCrystals = setting(ConfigValues.ofBoolean("end_crystals", false));
	private final ConfigValue<Double> range = setting(ConfigValues.ofDouble("range", 128.0D, 0.0D, 256.0D, 1.0D));
	private final ConfigValue<Boolean> cancelSpawnPackets = setting(ConfigValues.ofBoolean("cancel_spawn_packets", true));
	private final ConfigValue<Boolean> discardExisting = setting(ConfigValues.ofBoolean("discard_existing", true));
	private final ConfigValue<Boolean> antiSign = setting(ConfigValues.ofBoolean("anti_sign", true));

	public AntiTrapFeature() {
		super("antitrap", "AntiTrap", "Hides selected entities commonly used for trap bait.",
				FeatureCategory.MISC);
		range.format(value -> String.format("%.0f blocks", value));
	}

	@Override
	protected void onEnable() {
		configureController();
	}

	@Override
	protected void onDisable() {
		AntiTrapController.configure(false, false, false, false, false, false, false, false, 0.0D);
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		configureController();
		if (client.player == null || client.world == null) {
			return;
		}

		if (antiSign.value() && client.currentScreen instanceof AbstractSignEditScreen) {
			client.setScreen(null);
		}
		if (!discardExisting.value()) {
			return;
		}

		double rangeSquared = range.value() * range.value();
		for (Entity entity : client.world.getEntities()) {
			if (isSelected(entity) && client.player.squaredDistanceTo(entity) <= rangeSquared) {
				entity.discard();
			}
		}
	}

	private boolean isSelected(Entity entity) {
		return armorStands.value() && entity instanceof ArmorStandEntity
				|| minecarts.value() && entity instanceof AbstractMinecartEntity
				|| itemFrames.value() && entity instanceof ItemFrameEntity
				|| boats.value() && entity instanceof AbstractBoatEntity
				|| endCrystals.value() && entity instanceof EndCrystalEntity;
	}

	private void configureController() {
		AntiTrapController.configure(true, armorStands.value(), minecarts.value(), itemFrames.value(),
				boats.value(), endCrystals.value(), cancelSpawnPackets.value(), antiSign.value(), range.value());
	}
}
