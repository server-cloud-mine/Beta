package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.SetPlayerInventoryS2CPacket;

import com.birowo.client.platform.combat.AutoInventoryTotemController;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class AutoInventoryTotemNetworkMixin {
	@Inject(method = "onScreenHandlerSlotUpdate", at = @At("TAIL"), require = 1, expect = 1)
	private void birowo$confirmInventorySlot(ScreenHandlerSlotUpdateS2CPacket packet, CallbackInfo info) {
		AutoInventoryTotemController.onSlotUpdate(packet.getSyncId(), packet.getSlot(), packet.getStack());
	}

	@Inject(method = "onInventory", at = @At("TAIL"), require = 1, expect = 1)
	private void birowo$confirmInventorySync(InventoryS2CPacket packet, CallbackInfo info) {
		AutoInventoryTotemController.onFullInventoryUpdate(packet.syncId());
	}

	@Inject(method = "onSetPlayerInventory", at = @At("TAIL"), require = 1, expect = 1)
	private void birowo$confirmPlayerInventorySlot(SetPlayerInventoryS2CPacket packet, CallbackInfo info) {
		AutoInventoryTotemController.onPlayerInventoryUpdate(packet.slot(), packet.contents());
	}
}
