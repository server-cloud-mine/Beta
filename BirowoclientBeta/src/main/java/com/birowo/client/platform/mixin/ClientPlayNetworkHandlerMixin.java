package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.network.packet.s2c.play.BundleS2CPacket;
import net.minecraft.network.packet.s2c.play.EntitiesDestroyS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityPositionS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityPositionSyncS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.GameStateChangeS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerListS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRemoveS2CPacket;
import net.minecraft.network.packet.s2c.play.SignEditorOpenS2CPacket;
import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;
import net.minecraft.network.packet.s2c.play.LightUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.UnloadChunkS2CPacket;

import com.birowo.client.platform.combat.AntiTrapController;
import com.birowo.client.platform.combat.BacktrackController;
import com.birowo.client.features.misc.AntiVanishFeature;
import com.birowo.client.features.render.ServerLightCache;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class ClientPlayNetworkHandlerMixin {
	@Inject(method = "onLightUpdate", at = @At("TAIL"), require = 1, expect = 1)
	private void birowo$cacheServerBlockLight(LightUpdateS2CPacket packet, CallbackInfo info) {
		ServerLightCache.get().ingest(packet.getChunkX(), packet.getChunkZ(), packet.getData(),
				net.minecraft.client.MinecraftClient.getInstance().world);
	}

	@Inject(method = "onChunkData", at = @At("TAIL"), require = 1, expect = 1)
	private void birowo$cacheChunkBlockLight(ChunkDataS2CPacket packet, CallbackInfo info) {
		ServerLightCache.get().ingest(packet.getChunkX(), packet.getChunkZ(), packet.getLightData(),
				net.minecraft.client.MinecraftClient.getInstance().world);
	}

	@Inject(method = "onUnloadChunk", at = @At("TAIL"), require = 1, expect = 1)
	private void birowo$removeUnloadedChunkLight(UnloadChunkS2CPacket packet, CallbackInfo info) {
		ServerLightCache.get().removeChunk(packet.pos().x, packet.pos().z);
	}

	@Inject(method = "onEntity", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$backtrackEntity(EntityS2CPacket packet, CallbackInfo info) {
		if (BacktrackController.intercept(packet)) {
			info.cancel();
		}
	}

	@Inject(method = "onEntityPosition", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$backtrackEntityPosition(EntityPositionS2CPacket packet, CallbackInfo info) {
		if (BacktrackController.intercept(packet)) {
			info.cancel();
		}
	}

	@Inject(method = "onEntityPositionSync", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$backtrackEntityPositionSync(EntityPositionSyncS2CPacket packet, CallbackInfo info) {
		if (BacktrackController.intercept(packet)) {
			info.cancel();
		}
	}

	@Inject(method = "onEntitiesDestroy", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$backtrackEntitiesDestroy(EntitiesDestroyS2CPacket packet, CallbackInfo info) {
		if (BacktrackController.intercept(packet)) {
			info.cancel();
		}
	}

	@Inject(method = "onBundle", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$backtrackBundle(BundleS2CPacket packet, CallbackInfo info) {
		if (BacktrackController.intercept(packet)) {
			info.cancel();
		}
	}

	@Inject(method = "onPlayerPositionLook", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$backtrackPlayerPosition(PlayerPositionLookS2CPacket packet, CallbackInfo info) {
		if (BacktrackController.intercept(packet)) {
			info.cancel();
		}
	}

	@Inject(method = "onEntityVelocityUpdate", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$backtrackVelocity(EntityVelocityUpdateS2CPacket packet, CallbackInfo info) {
		if (BacktrackController.intercept(packet)) {
			info.cancel();
		}
	}

	@Inject(method = "onGameStateChange", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$backtrackGameState(GameStateChangeS2CPacket packet, CallbackInfo info) {
		if (BacktrackController.intercept(packet)) {
			info.cancel();
		}
	}

	@Inject(method = "onPlayerRespawn", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$backtrackRespawn(PlayerRespawnS2CPacket packet, CallbackInfo info) {
		if (BacktrackController.intercept(packet)) {
			info.cancel();
		}
	}

	@Inject(method = "onPlayerList", at = @At("HEAD"), require = 1, expect = 1)
	private void birowo$observeAntiVanishPlayerList(PlayerListS2CPacket packet, CallbackInfo info) {
		AntiVanishFeature.observePlayerListPacket(packet);
	}

	@Inject(method = "onPlayerRemove", at = @At("HEAD"), require = 1, expect = 1)
	private void birowo$observeAntiVanishPlayerRemove(PlayerRemoveS2CPacket packet, CallbackInfo info) {
		AntiVanishFeature.observePlayerRemovePacket(packet);
	}

	@Inject(method = "onEntitySpawn", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$cancelTrapEntitySpawn(EntitySpawnS2CPacket packet, CallbackInfo info) {
		if (AntiTrapController.cancelSpawn(packet)) {
			info.cancel();
		}
	}

	@Inject(method = "onSignEditorOpen", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$cancelTrapSignEditor(SignEditorOpenS2CPacket packet, CallbackInfo info) {
		if (AntiTrapController.cancelSignEditor()) {
			info.cancel();
		}
	}
}
