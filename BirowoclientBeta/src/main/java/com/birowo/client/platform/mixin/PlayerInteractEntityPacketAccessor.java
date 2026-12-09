package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;

@Mixin(PlayerInteractEntityC2SPacket.class)
public interface PlayerInteractEntityPacketAccessor {
	@Accessor("entityId")
	int birowo$getEntityId();
}
