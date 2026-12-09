package com.birowo.client.features.combat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.JumpResetController;

/**
 * Briefly presses jump when the player receives damage.
 */
public final class JumpResetFeature extends Feature {
	private final ConfigValue<Boolean> groundOnly = setting(ConfigValues.ofBoolean("ground_only", true));
	private final ConfigValue<Integer> chance = setting(ConfigValues.ofInt("chance", 50, 0, 100));
	private final ConfigValue<Integer> jumpWindowMillis = setting(ConfigValues.ofInt("jump_window_ms", 100, 0, 250));

	public JumpResetFeature() {
		super("jumpreset", "JumpReset", "Briefly jumps when damage is received.",
				FeatureCategory.COMBAT);

		chance.format(value -> value + "%");
		jumpWindowMillis.format(value -> value + " ms");
	}

	@Override
	protected void onEnable() {
		updateController();
	}

	@Override
	protected void onDisable() {
		JumpResetController.configure(false, true, 0);
	}

	@Override
	public void onTick() {
		updateController();

		MinecraftClient client = MinecraftClient.getInstance();
		PlayerEntity player = client.player;

		if (player == null || client.world == null) {
			return;
		}

		DamageSource damageSource = player.getRecentDamageSource();
		if (client.currentScreen != null
				|| player.isBlocking()
				|| player.isUsingItem()
				|| player.isTouchingWater()
				|| damageSource == null
				|| !(damageSource.getAttacker() instanceof PlayerEntity)
				|| groundOnly.value() && !player.isOnGround()
				|| player.hurtTime != player.maxHurtTime
				|| player.isOnFire()
				|| Math.random() > chance.value() / 100.0D) {
			return;
		}

		JumpResetController.onDamage(player.isOnGround());
	}

	private void updateController() {
		JumpResetController.configure(true, groundOnly.value(), jumpWindowMillis.value());
	}
}
