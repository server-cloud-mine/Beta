package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.network.ClientConnection;
import net.minecraft.network.listener.PacketListener;
import net.minecraft.network.packet.Packet;

import com.birowo.client.platform.combat.KnockbackDelayController;

@Mixin(ClientConnection.class)
public abstract class ClientConnectionMixin {
	@Inject(method = "handlePacket", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private static void birowo$delayKnockbackPackets(Packet<?> packet, PacketListener listener, CallbackInfo info) {
		if (KnockbackDelayController.intercept(packet, listener)) {
			info.cancel();
		}
	}
}
