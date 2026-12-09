package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Text;

import com.birowo.client.features.misc.NameProtectFeature;

@Mixin(TextRenderer.class)
public abstract class NameProtectTextRendererMixin {
	@ModifyVariable(method = "getWidth(Lnet/minecraft/text/StringVisitable;)I", at = @At("HEAD"),
			argsOnly = true, index = 1, require = 0)
	private StringVisitable birowo$protectMeasuredName(StringVisitable text) {
		return text instanceof Text literal ? NameProtectFeature.protect(literal) : text;
	}
}
