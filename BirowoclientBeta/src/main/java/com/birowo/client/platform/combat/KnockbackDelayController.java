package com.birowo.client.platform.combat;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.listener.PacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.s2c.play.BundleS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

/**
 * Delays the self-knockback packet and preserves the order of subsequent Play packets.
 */
public final class KnockbackDelayController {
	private static final Logger LOGGER = LoggerFactory.getLogger("BirowoClient/KnockbackDelay");
	private static final int GROUND_TICKS_FOR_GROUND_DELAY = 3;
	private static final int MAX_QUEUED_PACKETS = 512;
	private static final int MAX_DELAY_MILLIS = 5000;
	private static final double MAX_TARGET_DISTANCE = 6.0D;

	private static final Queue<DelayedPacket> delayedPackets = new ArrayDeque<>();
	private static boolean enabled;
	private static boolean waterCheck;
	private static boolean replaying;
	private static double chance;
	private static int airDelayMillis;
	private static int groundDelayMillis;
	private static int ticksOnGround;
	private static long releaseAt;
	private static ClientPlayNetworkHandler queuedHandler;

	private KnockbackDelayController() {
	}

	public static void configure(boolean enabled, double chance, int airDelayMillis, int groundDelayMillis,
			boolean waterCheck) {
		KnockbackDelayController.enabled = enabled;
		KnockbackDelayController.chance = Math.max(0.0D, Math.min(100.0D, chance));
		KnockbackDelayController.airDelayMillis = Math.max(0, Math.min(MAX_DELAY_MILLIS, airDelayMillis));
		KnockbackDelayController.groundDelayMillis = Math.max(0, Math.min(MAX_DELAY_MILLIS, groundDelayMillis));
		KnockbackDelayController.waterCheck = waterCheck;

		if (!enabled) {
			releasePackets(true);
		}
	}

	/**
	 * Intercepts incoming packets before the Play handler applies them.
	 *
	 * @param packet   the incoming packet
	 * @param listener the listener that would apply the packet
	 * @return whether the packet has been queued and must not be applied yet
	 */
	public static boolean intercept(Packet<?> packet, PacketListener listener) {
		if (!enabled || replaying || !(listener instanceof ClientPlayNetworkHandler handler)) {
			return false;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		if (client.getNetworkHandler() != handler) {
			clearQueue();
			return false;
		}

		if (!delayedPackets.isEmpty()) {
			if (System.currentTimeMillis() >= releaseAt) {
				releasePackets(true);
				return false;
			}
			if (delayedPackets.size() >= MAX_QUEUED_PACKETS) {
				LOGGER.warn("Knockback delay queue reached its limit; releasing queued packets immediately");
				releasePackets(true);
				return false;
			}

			delayedPackets.add(new DelayedPacket(packet));
			return true;
		}

		if (!containsSelfVelocity(packet, client) || !canStartDelay(client)
				|| ThreadLocalRandom.current().nextDouble(100.0D) >= chance) {
			return false;
		}

		int delayMillis = ticksOnGround >= GROUND_TICKS_FOR_GROUND_DELAY
				? groundDelayMillis
				: airDelayMillis;
		if (delayMillis <= 0) {
			return false;
		}

		queuedHandler = handler;
		releaseAt = System.currentTimeMillis() + delayMillis;
		delayedPackets.add(new DelayedPacket(packet));
		return true;
	}

	public static void tick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || !client.player.isAlive()) {
			ticksOnGround = 0;
			releasePackets(true);
			return;
		}

		ticksOnGround = client.player.isOnGround() ? Math.min(ticksOnGround + 1, GROUND_TICKS_FOR_GROUND_DELAY) : 0;

		if (!delayedPackets.isEmpty()
				&& (client.getNetworkHandler() != queuedHandler || waterCheck && isInLiquid(client))) {
			releasePackets(true);
			return;
		}

		releasePackets(false);
	}

	public static void disable() {
		enabled = false;
		ticksOnGround = 0;
		releasePackets(true);
	}

	private static boolean canStartDelay(MinecraftClient client) {
		if (client.player == null || client.world == null || waterCheck && isInLiquid(client)) {
			return false;
		}

		HitResult hit = client.crosshairTarget;
		if (!(hit instanceof EntityHitResult entityHit)) {
			return false;
		}

		Entity target = entityHit.getEntity();
		return target instanceof PlayerEntity && target != client.player && target.isAlive()
				&& client.player.squaredDistanceTo(target) <= MAX_TARGET_DISTANCE * MAX_TARGET_DISTANCE;
	}

	private static boolean isInLiquid(MinecraftClient client) {
		PlayerEntity player = client.player;
		BlockPos feet = BlockPos.ofFloored(player.getX(), player.getBoundingBox().minY + 0.01D, player.getZ());
		BlockPos body = BlockPos.ofFloored(player.getX(), (player.getBoundingBox().minY + player.getBoundingBox().maxY) * 0.5D,
				player.getZ());
		BlockPos eyes = BlockPos.ofFloored(player.getEyePos());
		return !client.world.getFluidState(feet).isEmpty()
				|| !client.world.getFluidState(body).isEmpty()
				|| !client.world.getFluidState(eyes).isEmpty();
	}

	private static boolean containsSelfVelocity(Packet<?> packet, MinecraftClient client) {
		if (client.player == null) {
			return false;
		}
		if (packet instanceof EntityVelocityUpdateS2CPacket velocity) {
			return velocity.getEntityId() == client.player.getId();
		}
		if (packet instanceof BundleS2CPacket bundle) {
			for (Packet<?> nested : bundle.getPackets()) {
				if (containsSelfVelocity(nested, client)) {
					return true;
				}
			}
		}
		return false;
	}

	private static void releasePackets(boolean releaseAll) {
		if (delayedPackets.isEmpty()) {
			return;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		ClientPlayNetworkHandler handler = queuedHandler;
		if (handler == null || client.getNetworkHandler() != handler) {
			clearQueue();
			return;
		}
		if (!releaseAll && System.currentTimeMillis() < releaseAt) {
			return;
		}

		while (!delayedPackets.isEmpty()) {
			DelayedPacket delayed = delayedPackets.remove();
			replaying = true;
			try {
				applyPacket(delayed.packet(), handler);
			} catch (Exception exception) {
				LOGGER.error("Failed to apply a packet queued by KnockbackDelay", exception);
			} finally {
				replaying = false;
			}
		}
		clearQueue();
	}

	@SuppressWarnings("unchecked")
	private static void applyPacket(Packet<?> packet, ClientPlayNetworkHandler handler) throws Exception {
		((Packet<ClientPlayPacketListener>) packet).apply(handler);
	}

	private static void clearQueue() {
		delayedPackets.clear();
		queuedHandler = null;
		releaseAt = 0L;
	}

	private record DelayedPacket(Packet<?> packet) {
	}
}
