package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;

import com.birowo.client.features.combat.ShieldBreakerFeature;
import com.birowo.client.features.combat.TriggerBotFeature;

/**
 * Optional interaction hook for the combat feature ports; registration is left to integration.
 */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class CombatFeatureAttackMixin {
	@Inject(method = "attackEntity", at = @At("HEAD"), cancellable = true, require = 1)
	private void birowo$beforeCombatFeatureAttack(PlayerEntity player, Entity target, CallbackInfo info) {
		if (TriggerBotFeature.interceptManualAttack(target instanceof LivingEntity living ? living : null)) {
			info.cancel();
			return;
		}
		ShieldBreakerFeature.beforeAttack(player, target);
	}

	@Inject(method = "attackEntity", at = @At("RETURN"), require = 1)
	private void birowo$restoreShieldBreakerSlot(PlayerEntity player, Entity target, CallbackInfo info) {
		ShieldBreakerFeature.afterAttack(player);
		TriggerBotFeature.afterManualAttack();
	}
}
