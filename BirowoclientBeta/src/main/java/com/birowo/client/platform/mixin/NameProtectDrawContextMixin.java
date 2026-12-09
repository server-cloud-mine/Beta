package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import com.birowo.client.features.misc.NameProtectFeature;

@Mixin(DrawContext.class)
public abstract class NameProtectDrawContextMixin {
	@ModifyVariable(method = "drawText(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/Text;IIIZ)V",
			at = @At("HEAD"), argsOnly = true, index = 2, require = 0)
	private Text birowo$protectDrawnName(Text text) {
		return NameProtectFeature.protect(text);
	}
}
