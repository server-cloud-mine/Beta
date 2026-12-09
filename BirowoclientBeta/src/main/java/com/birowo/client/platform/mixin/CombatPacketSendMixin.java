package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.Packet;

import com.birowo.client.features.combat.CriticalsFeature;
import com.birowo.client.features.combat.TriggerBotFeature;
import com.birowo.client.features.combat.WTapFeature;

@Mixin(ClientConnection.class)
public abstract class CombatPacketSendMixin {
	@Inject(method = "send(Lnet/minecraft/network/packet/Packet;)V", at = @At("HEAD"), cancellable = true, require = 1)
	private void birowo$combatPacketGate(Packet<?> packet, CallbackInfo info) {
		if (TriggerBotFeature.onPacketSend(packet) || CriticalsFeature.onPacketSend(packet)) {
			info.cancel();
			return;
		}
		WTapFeature.onPacketSend(packet);
	}
}
