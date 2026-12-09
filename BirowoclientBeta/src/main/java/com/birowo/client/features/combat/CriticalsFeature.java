package com.birowo.client.features.combat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

/**
 * Delays player attack packets for grounded jumps, or adds silent position offsets.
 */
public final class CriticalsFeature extends Feature {
	private enum Mode {
		LEGIT,
		MINIMAL,
		SILENT
	}

	private static CriticalsFeature instance;

	private final ConfigValue<Mode> mode = setting(ConfigValues.ofEnum("mode", Mode.LEGIT));
	private PlayerInteractEntityC2SPacket pendingAttackPacket;
	private int resendDelayTicks;
	private boolean resending;

	public CriticalsFeature() {
		super("criticals", "Criticals", "Adds a jump or movement offset before eligible player attacks.", FeatureCategory.COMBAT);
		instance = this;
		mode.format(value -> switch (value) {
			case LEGIT -> "Legit";
			case MINIMAL -> "Minimal";
			case SILENT -> "Silent";
		});
	}

	public static boolean onPacketSend(Packet<?> outgoing) {
		CriticalsFeature feature = instance;
		if (feature == null || !feature.enabled() || feature.resending) {
			return false;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		ClientPlayerEntity player = client.player;

		if (outgoing instanceof PlayerInteractEntityC2SPacket packet
				&& CombatPacketUtils.isAttack(packet)
				&& eligible(player)
				&& client.world != null
				&& client.world.getEntityById(CombatPacketUtils.entityId(packet)) instanceof PlayerEntity) {
			if (feature.mode.value() == Mode.SILENT) {
				feature.sendPositionOffset(player, 0.0625D);
				feature.sendPositionOffset(player, 0.0D);
				return false;
			}

			feature.pendingAttackPacket = packet;
			if (feature.mode.value() == Mode.LEGIT) {
				player.jump();
				feature.resendDelayTicks = 6;
			} else {
				Vec3d velocity = player.getVelocity();
				player.setVelocity(new Vec3d(velocity.x, velocity.y + 0.15D, velocity.z));
				feature.resendDelayTicks = 1;
			}
			return true;
		}

		return outgoing instanceof HandSwingC2SPacket
				&& feature.pendingAttackPacket != null
				&& feature.mode.value() != Mode.SILENT;
	}

	static boolean isResending() {
		return instance != null && instance.resending;
	}

	static boolean hasPendingAttack() {
		return instance != null && instance.pendingAttackPacket != null;
	}

	@Override
	public void onTick() {
		if (pendingAttackPacket == null) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		ClientPlayerEntity player = client.player;
		if (player == null || client.world == null || client.interactionManager == null) {
			clearPending();
			return;
		}
		if (resendDelayTicks > 0) {
			resendDelayTicks--;
			return;
		}

		resending = true;
		try {
			if (client.crosshairTarget != null && client.crosshairTarget.getType() == Type.ENTITY) {
				player.networkHandler.sendPacket(pendingAttackPacket);
				player.swingHand(Hand.MAIN_HAND);
			}
		} finally {
			resending = false;
			clearPending();
		}
	}

	@Override
	protected void onDisable() {
		clearPending();
		resending = false;
	}

	private void sendPositionOffset(ClientPlayerEntity player, double yOffset) {
		player.networkHandler.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(player.getX(),
				player.getY() + yOffset, player.getZ(), false, player.horizontalCollision));
	}

	private static boolean eligible(ClientPlayerEntity player) {
		return player != null && player.isOnGround() && !player.isSubmergedInWater()
				&& !player.isInLava() && !player.isClimbing();
	}

	private void clearPending() {
		pendingAttackPacket = null;
		resendDelayTicks = 0;
	}
}
