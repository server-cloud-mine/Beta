package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.MinecraftClient;

import com.birowo.client.platform.combat.FastExpController;

@Mixin(MinecraftClient.class)
public abstract class FastExpMixin {
	@Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$cancelFastExpVanillaUse(CallbackInfo info) {
		if (FastExpController.cancelVanillaUse()) {
			info.cancel();
		}
	}
}
