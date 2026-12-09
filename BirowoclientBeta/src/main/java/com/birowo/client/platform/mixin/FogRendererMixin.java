package com.birowo.client.platform.mixin;

import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.render.fog.FogRenderer;

import com.birowo.client.features.render.AmbianceFeature;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@Inject(method = "getFogColor", at = @At("RETURN"), cancellable = true, require = 1, expect = 1)
	private void birowo$applyAmbiance(CallbackInfoReturnable<Vector4f> callback) {
		callback.setReturnValue(AmbianceFeature.tintFogColour(callback.getReturnValue()));
	}
}
