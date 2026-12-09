package com.birowo.client.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;

import com.birowo.client.features.render.ItemModelFeature;

@Mixin(HeldItemRenderer.class)
public abstract class HeldItemRendererMixin {
	@WrapOperation(method = "renderFirstPersonItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemDisplayContext;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;I)V"),
			require = 1)
	private void birowo$applyItemModel(HeldItemRenderer renderer, LivingEntity entity, ItemStack stack,
			ItemDisplayContext displayContext, MatrixStack matrices, OrderedRenderCommandQueue queue, int light,
			Operation<Void> original) {
		boolean firstPerson = displayContext.isFirstPerson();
		if (firstPerson) {
			matrices.push();
			Hand hand = displayContext.isLeftHand() ? Hand.OFF_HAND : Hand.MAIN_HAND;
			ItemModelFeature.transformHeldItem(matrices, hand);
		}

		try {
			original.call(renderer, entity, stack, displayContext, matrices, queue, light);
		} finally {
			if (firstPerson) {
				matrices.pop();
			}
		}
	}
}
