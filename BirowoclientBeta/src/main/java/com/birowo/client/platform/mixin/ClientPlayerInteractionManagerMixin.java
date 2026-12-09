package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;

import com.birowo.client.platform.combat.CrystalOptimizerController;
import com.birowo.client.platform.combat.BacktrackController;
import com.birowo.client.platform.combat.SafeAnchorController;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
	@Inject(method = "interactBlock", at = @At("HEAD"), require = 1, expect = 1)
	private void birowo$trackPlacedAnchor(ClientPlayerEntity player, Hand hand, BlockHitResult hit,
			CallbackInfoReturnable<ActionResult> info) {
		SafeAnchorController.onBlockInteraction(player, hand, hit);
	}

	@Inject(method = "attackEntity", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$beforeAttack(PlayerEntity player, Entity target, CallbackInfo info) {
		if (player == MinecraftClient.getInstance().player) {
			BacktrackController.onAttack(target);
		}
		CrystalOptimizerController.onAttack(player, target);
	}
}
