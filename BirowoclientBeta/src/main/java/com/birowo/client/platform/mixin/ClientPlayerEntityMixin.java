package com.birowo.client.platform.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.network.ClientPlayerEntity;

import com.birowo.client.platform.rotation.ServerRotation;

/**
 * Makes the movement packets carry the rotation the server is meant to see.
 *
 * <p>Vanilla builds the movement packet from the rotation of the player entity. A silent rotation
 * needs the packet to carry a different angle than the one the player is looking with, otherwise
 * the server sees the player look away from the target in the very tick the target is attacked.
 *
 * <p>Features that need a server-side rotation use the shared server-rotation holder.
 *
 * <p>Verified against Minecraft 1.21.11 (Yarn 1.21.11+build.6).
 */
@Mixin(ClientPlayerEntity.class)
public abstract class ClientPlayerEntityMixin {
	@ModifyExpressionValue(method = "sendMovementPackets", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/network/ClientPlayerEntity;getYaw()F"), require = 1)
	private float birowo$useServerRotationPacketYaw(float original) {
		return ServerRotation.active() ? ServerRotation.yaw() : original;
	}

	@ModifyExpressionValue(method = "sendMovementPackets", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/network/ClientPlayerEntity;getPitch()F"), require = 1)
	private float birowo$useServerRotationPacketPitch(float original) {
		return ServerRotation.active() ? ServerRotation.pitch() : original;
	}
}
