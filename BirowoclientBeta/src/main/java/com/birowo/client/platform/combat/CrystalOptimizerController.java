package com.birowo.client.platform.combat;

import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.effect.StatusEffects;

/**
 * Removes an attacked crystal from the local world when doing so is safe for vanilla damage.
 */
public final class CrystalOptimizerController {
	private static volatile boolean enabled;

	private CrystalOptimizerController() {
	}

	public static void configure(boolean enabled) {
		CrystalOptimizerController.enabled = enabled;
	}

	public static void onAttack(PlayerEntity player, Entity target) {
		if (enabled && player != null && target instanceof EndCrystalEntity
				&& player.getStatusEffect(StatusEffects.WEAKNESS) == null) {
			target.remove(Entity.RemovalReason.KILLED);
		}
	}
}
