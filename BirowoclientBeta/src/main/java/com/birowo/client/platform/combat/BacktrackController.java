package com.birowo.client.platform.combat;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.TrackedPosition;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.s2c.play.BundleS2CPacket;
import net.minecraft.network.packet.s2c.play.EntitiesDestroyS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityPositionS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityPositionSyncS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.GameStateChangeS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * Holds target movement packets briefly while the target moves away from the player.
 */
public final class BacktrackController {
	private static final Logger LOGGER = LoggerFactory.getLogger("BirowoClient/Backtrack");
	private static final int MAX_QUEUED_PACKETS = 512;

	private static final Map<Integer, TrackedPosition> trackedPositions = new HashMap<>();
	private static final ArrayDeque<DelayedPacket> delayedPackets = new ArrayDeque<>();
	private static double minimumRange = 1.0D;
	private static double maximumRange = 10.0D;
	private static int minimumLatency = 100;
	private static int maximumLatency = 150;
	private static boolean weaponOnly;
	private static boolean enabled;
	private static boolean replaying;
	private static int targetId = -1;
	private static int pendingTargetId = -1;
	private static long lastReleaseTime;
	private static Vec3d lastTargetPos;
	private static boolean holdingPackets;
	private static Vec3d previousRenderPos = Vec3d.ZERO;
	private static Vec3d renderPos = Vec3d.ZERO;
	private static Vec3d renderTargetPos = Vec3d.ZERO;
	private static int renderLerpSteps;
	private static boolean hasRenderPosition;

	private BacktrackController() {
	}

	public static void configure(boolean enabled, double minimumRange, double maximumRange,
			int minimumLatency, int maximumLatency, boolean weaponOnly) {
		BacktrackController.enabled = enabled;
		BacktrackController.minimumRange = Math.min(minimumRange, maximumRange);
		BacktrackController.maximumRange = Math.max(minimumRange, maximumRange);
		BacktrackController.minimumLatency = Math.min(minimumLatency, maximumLatency);
		BacktrackController.maximumLatency = Math.max(minimumLatency, maximumLatency);
		BacktrackController.weaponOnly = weaponOnly;
	}

	public static void onAttack(Entity entity) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!enabled || client.player == null || !(entity instanceof PlayerEntity)
				|| !isInRange(client.player, entity) || !passesWeaponCheck(client.player)) {
			return;
		}
		if (entity.getId() != targetId && entity.getId() != pendingTargetId) {
			pendingTargetId = entity.getId();
		}
	}

	public static boolean intercept(Packet<?> packet) {
		if (!enabled || replaying) {
			return false;
		}
		releasePackets(false);
		applyPendingTarget();

		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null || client.player == null || client.player.age < 10) {
			reset(true);
			return false;
		}
		if (packet instanceof PlayerRespawnS2CPacket || packet instanceof GameStateChangeS2CPacket) {
			reset(true);
			return false;
		}

		Vec3d updatedPosition = processPacket(packet, client);
		if (containsSelfMotionPacket(packet, client)) {
			reset(true);
			return false;
		}
		if (targetId == -1 || !passesWeaponCheck(client.player)) {
			releasePackets(true);
			return false;
		}

		if (updatedPosition != null) {
			holdingPackets = isMovingAway(updatedPosition, client.player);
			lastTargetPos = updatedPosition;
		}
		if (!holdingPackets) {
			releasePackets(true);
			return false;
		}
		if (delayedPackets.size() >= MAX_QUEUED_PACKETS) {
			releasePackets(true);
			holdingPackets = false;
			return false;
		}

		queuePacket(packet);
		return true;
	}

	public static void tick() {
		previousRenderPos = renderPos;
		if (targetId != -1 && renderLerpSteps > 0) {
			renderPos = renderPos.add(renderTargetPos.subtract(renderPos).multiply(1.0D / renderLerpSteps));
			renderLerpSteps--;
		}
		releasePackets(false);
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || !client.player.isAlive()) {
			reset(true);
		}
	}

	public static Vec3d renderPosition(float tickDelta) {
		return previousRenderPos.add(renderPos.subtract(previousRenderPos).multiply(tickDelta));
	}

	public static boolean hasRenderTarget() {
		return enabled && targetId != -1 && hasRenderPosition;
	}

	public static void reset(boolean flushQueued) {
		if (flushQueued) {
			releasePackets(true);
		} else {
			delayedPackets.clear();
			lastReleaseTime = 0L;
		}
		trackedPositions.clear();
		targetId = -1;
		pendingTargetId = -1;
		lastTargetPos = null;
		holdingPackets = false;
		hasRenderPosition = false;
		snapRenderPos(Vec3d.ZERO);
	}

	public static void disable() {
		enabled = false;
		reset(true);
	}

	private static Vec3d processPacket(Packet<?> packet, MinecraftClient client) {
		Integer entityId = null;
		if (packet instanceof EntityS2CPacket movePacket) {
			Entity entity = movePacket.getEntity(client.world);
			if (entity != null && movePacket.isPositionChanged()) {
				entityId = entity.getId();
				int id = entityId;
				TrackedPosition tracked = trackedPositions.computeIfAbsent(id,
						ignored -> createTrackedPosition(positionOf(entity)));
				tracked.setPos(tracked.withDelta(movePacket.getDeltaX(), movePacket.getDeltaY(),
						movePacket.getDeltaZ()));
			}
		} else if (packet instanceof EntityPositionS2CPacket positionPacket) {
			entityId = positionPacket.entityId();
			setTrackedPosition(entityId, positionPacket.change().position());
		} else if (packet instanceof EntityPositionSyncS2CPacket syncPacket) {
			entityId = syncPacket.id();
			setTrackedPosition(entityId, syncPacket.values().position());
		} else if (packet instanceof EntitiesDestroyS2CPacket destroyPacket) {
			for (int destroyedId : destroyPacket.getEntityIds()) {
				trackedPositions.remove(destroyedId);
				if (destroyedId == targetId) {
					targetId = -1;
					lastTargetPos = null;
					releasePackets(true);
				}
			}
			return null;
		} else if (packet instanceof BundleS2CPacket bundle) {
			Vec3d updated = null;
			for (Packet<?> nested : bundle.getPackets()) {
				Vec3d position = processPacket(nested, client);
				if (position != null) {
					updated = position;
				}
			}
			return updated;
		}

		if (entityId != null && entityId == targetId) {
			TrackedPosition tracked = trackedPositions.get(entityId);
			if (tracked != null) {
				Vec3d position = tracked.withDelta(0L, 0L, 0L);
				renderTargetPos = position;
				renderLerpSteps = 3;
				hasRenderPosition = true;
				return position;
			}
		}
		return null;
	}

	private static boolean containsSelfMotionPacket(Packet<?> packet, MinecraftClient client) {
		if (packet instanceof BundleS2CPacket bundle) {
			for (Packet<?> nested : bundle.getPackets()) {
				if (containsSelfMotionPacket(nested, client)) {
					return true;
				}
			}
			return false;
		}
		if (packet instanceof PlayerPositionLookS2CPacket) {
			return true;
		}
		return packet instanceof EntityVelocityUpdateS2CPacket velocity && client.player != null
				&& velocity.getEntityId() == client.player.getId();
	}

	private static boolean isMovingAway(Vec3d newPosition, PlayerEntity player) {
		if (lastTargetPos == null) {
			return false;
		}
		return hitDistance(newPosition, player) > hitDistance(lastTargetPos, player) + 0.001D;
	}

	private static double hitDistance(Vec3d position, PlayerEntity player) {
		Vec3d eye = player.getEyePos();
		Vec3d rayEnd = eye.add(position.add(0.0D, 0.9D, 0.0D).subtract(eye).normalize().multiply(256.0D));
		Box box = new Box(position.x - 0.3D, position.y, position.z - 0.3D,
				position.x + 0.3D, position.y + 1.8D, position.z + 0.3D).expand(0.1D);
		return box.raycast(eye, rayEnd).map(eye::distanceTo).orElse(0.0D);
	}

	private static void queuePacket(Packet<?> packet) {
		long now = System.currentTimeMillis();
		int delay = ThreadLocalRandom.current().nextInt(minimumLatency, maximumLatency + 1);
		long releaseAt = Math.max(now + delay, lastReleaseTime + 1L);
		lastReleaseTime = releaseAt;
		delayedPackets.addLast(new DelayedPacket(packet, releaseAt));
	}

	private static void releasePackets(boolean releaseAll) {
		ClientPlayNetworkHandler handler = MinecraftClient.getInstance().getNetworkHandler();
		if (handler == null) {
			delayedPackets.clear();
			lastReleaseTime = 0L;
			return;
		}
		long now = System.currentTimeMillis();
		while (!delayedPackets.isEmpty()
				&& (releaseAll || now >= delayedPackets.peekFirst().releaseAt)) {
			DelayedPacket delayed = delayedPackets.removeFirst();
			replaying = true;
			try {
				applyPacket(delayed.packet, handler);
			} catch (Exception exception) {
				LOGGER.error("Failed to replay a delayed packet", exception);
			} finally {
				replaying = false;
			}
		}
		if (delayedPackets.isEmpty()) {
			lastReleaseTime = 0L;
		}
	}

	private static void applyPendingTarget() {
		if (pendingTargetId == -1) {
			return;
		}
		targetId = pendingTargetId;
		pendingTargetId = -1;
		lastTargetPos = null;
		Vec3d startPos = null;
		TrackedPosition tracked = trackedPositions.get(targetId);
		if (tracked != null) {
			startPos = tracked.withDelta(0L, 0L, 0L);
		} else {
			MinecraftClient client = MinecraftClient.getInstance();
			Entity entity = client.world == null ? null : client.world.getEntityById(targetId);
			if (entity != null) {
				startPos = positionOf(entity);
			}
		}
		snapRenderPos(startPos == null ? Vec3d.ZERO : startPos);
		hasRenderPosition = startPos != null;
		releasePackets(true);
	}

	private static void setTrackedPosition(int entityId, Vec3d pos) {
		trackedPositions.computeIfAbsent(entityId, ignored -> new TrackedPosition()).setPos(pos);
	}

	private static TrackedPosition createTrackedPosition(Vec3d pos) {
		TrackedPosition tracked = new TrackedPosition();
		tracked.setPos(pos);
		return tracked;
	}

	@SuppressWarnings("unchecked")
	private static void applyPacket(Packet<?> packet, ClientPlayNetworkHandler handler) throws Exception {
		((Packet<ClientPlayPacketListener>) packet).apply(handler);
	}

	private static Vec3d positionOf(Entity entity) {
		return new Vec3d(entity.getX(), entity.getY(), entity.getZ());
	}

	private static void snapRenderPos(Vec3d pos) {
		previousRenderPos = pos;
		renderPos = pos;
		renderTargetPos = pos;
		renderLerpSteps = 0;
	}

	private static boolean passesWeaponCheck(PlayerEntity player) {
		if (!weaponOnly) {
			return true;
		}
		ItemStack stack = player.getMainHandStack();
		return stack.isIn(net.minecraft.registry.tag.ItemTags.SWORDS)
				|| stack.isIn(net.minecraft.registry.tag.ItemTags.AXES)
				|| stack.isOf(Items.MACE);
	}

	private static boolean isInRange(PlayerEntity player, Entity target) {
		double distance = player.distanceTo(target);
		return distance >= minimumRange && distance <= maximumRange;
	}

	private record DelayedPacket(Packet<?> packet, long releaseAt) {
	}
}
