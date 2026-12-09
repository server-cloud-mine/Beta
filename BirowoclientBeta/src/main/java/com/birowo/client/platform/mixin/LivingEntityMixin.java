package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Hand;

import com.birowo.client.platform.combat.SwingSpeedController;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@Inject(method = "getHandSwingDuration", at = @At("RETURN"), cancellable = true, require = 1, expect = 1)
	private void birowo$setLocalSwingDuration(CallbackInfoReturnable<Integer> info) {
		if (SwingSpeedController.enabled() && (Object) this == MinecraftClient.getInstance().player) {
			info.setReturnValue(SwingSpeedController.duration());
		}
	}

	@Inject(method = "swingHand(Lnet/minecraft/util/Hand;Z)V", at = @At("HEAD"), cancellable = true,
			require = 1, expect = 1)
	private void birowo$keepMiningSwingSmooth(Hand hand, boolean fromServer, CallbackInfo info) {
		MinecraftClient client = MinecraftClient.getInstance();
		if ((Object) this == client.player && SwingSpeedController.enabled() && SwingSpeedController.smoothMining()
				&& ((LivingEntity) (Object) this).handSwinging
				&& client.interactionManager != null && client.interactionManager.isBreakingBlock()) {
			info.cancel();
		}
	}
}
