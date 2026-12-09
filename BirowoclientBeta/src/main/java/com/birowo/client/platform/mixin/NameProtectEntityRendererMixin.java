package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.entity.Entity;

import com.birowo.client.features.misc.NameProtectFeature;

@Mixin(EntityRenderer.class)
public abstract class NameProtectEntityRendererMixin {
	@Inject(method = "updateRenderState", at = @At("TAIL"), require = 0)
	private void birowo$protectEntityLabel(Entity entity, EntityRenderState state, float tickDelta,
			CallbackInfo info) {
		if (state.displayName != null) {
			state.displayName = NameProtectFeature.protect(state.displayName);
		}
	}
}
