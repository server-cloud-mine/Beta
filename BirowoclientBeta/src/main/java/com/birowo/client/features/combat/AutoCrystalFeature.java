package com.birowo.client.features.combat;

import java.util.ArrayDeque;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.mob.MagmaCubeEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.DeathLootDetector;
import com.birowo.client.platform.combat.ExplosionDamageCalculator;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;
import com.birowo.client.platform.rotation.ServerRotation;

/**
 * Port of OpenPrestige's crosshair-based Auto Crystal behavior.
 */
public final class AutoCrystalFeature extends Feature implements WorldRenderable {
	private final ConfigValue<Boolean> inAir = setting(ConfigValues.ofBoolean("in_air", false));
	private final ConfigValue<Boolean> damageTick = setting(ConfigValues.ofBoolean("damage_tick", false));
	private final ConfigValue<Boolean> pauseOnKill = setting(ConfigValues.ofBoolean("pause_on_kill", false));
	private final ConfigValue<Integer> delayMin = setting(ConfigValues.ofInt("delay_min", 30, 0, 200));
	private final ConfigValue<Integer> delayMax = setting(ConfigValues.ofInt("delay_max", 130, 0, 200));
	private final ConfigValue<Boolean> autoSwitch = setting(ConfigValues.ofBoolean("switch", false));
	private final ConfigValue<Boolean> headBob = setting(ConfigValues.ofBoolean("head_bob", false));
	private final ConfigValue<Boolean> render = setting(ConfigValues.ofBoolean("render", true));
	private final ConfigValue<Integer> color = setting(ConfigValues.ofColor("color", 0xFF8376FC));
	private final ConfigValue<Boolean> alwaysBreakLast = setting(ConfigValues.ofBoolean("always_break_last", true));

	private final ArrayDeque<QueuedAttack> queuedAttacks = new ArrayDeque<>();
	private BlockPos lastPlacePos;
	private BlockPos renderTargetPos;
	private long lastActionAt;
	private int rolledDelay;
	private int pendingDisableTicks;
	private boolean wasSprinting;
	private boolean pendingDisable;
	private float lastCrystalDamage;
	private Box renderBox;
	private float renderAlpha;
	private long lastRenderTime;
	private boolean clearRotationNextTick;

	public AutoCrystalFeature() {
		super("autocrystal", "Auto Crystal", "Places and breaks crystals at your crosshair.",
				FeatureCategory.COMBAT);
		delayMin.format(value -> value + " ms");
		delayMax.format(value -> value + " ms");
		color.visibleWhen(render::value);
	}

	@Override
	protected boolean canChangeEnabledState(boolean enabled) {
		if (enabled || !alwaysBreakLast.value()) {
			return true;
		}
		if (pendingDisable) {
			pendingDisable = false;
			pendingDisableTicks = 0;
			return true;
		}
		if (crosshairCrystal(MinecraftClient.getInstance()) == null) {
			return true;
		}
		pendingDisable = true;
		pendingDisableTicks = 0;
		return false;
	}

	@Override
	protected void onEnable() {
		resetState();
		lastActionAt = System.currentTimeMillis();
		rolledDelay = Math.max(0, delayMin.value());
		lastRenderTime = lastActionAt;
	}

	@Override
	protected void onDisable() {
		resetState();
		ServerRotation.clear();
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!validContext(client)) {
			queuedAttacks.clear();
			ServerRotation.clear();
			clearRotationNextTick = false;
			if (pendingDisable) {
				setEnabled(false);
			}
			return;
		}

		if (clearRotationNextTick) {
			ServerRotation.clear();
			clearRotationNextTick = false;
		}
		processQueuedAttack(client);
		if (pendingDisable) {
			Entity target = crosshairCrystal(client);
			if (target == null || ++pendingDisableTicks > 20) {
				setEnabled(false);
				return;
			}
			if (client.currentScreen == null && client.isWindowFocused() && !client.player.isUsingItem()
					&& !ServerRotation.active()) {
				attackCrystal(client, target, client.player.getYaw(), client.player.getPitch());
				lastPlacePos = null;
				renderTargetPos = target.getBlockPos().down();
			}
			wasSprinting = client.player.isSprinting();
			return;
		}

		if (ServerRotation.active()) {
			wasSprinting = client.player.isSprinting();
			return;
		}
		if (!client.player.isOnGround() && !inAir.value()) {
			wasSprinting = client.player.isSprinting();
			return;
		}
		if (client.currentScreen != null || !client.isWindowFocused() || client.player.isUsingItem()
				|| System.currentTimeMillis() - lastActionAt < Math.max(0, delayMin.value())) {
			wasSprinting = client.player.isSprinting();
			return;
		}
		if (AutoHitCrystalFeature.active()) {
			wasSprinting = client.player.isSprinting();
			return;
		}
		if (client.crosshairTarget == null) {
			wasSprinting = client.player.isSprinting();
			return;
		}

		if (!client.player.getMainHandStack().isOf(Items.END_CRYSTAL)) {
			if (autoSwitch.value()) {
				int slot = findHotbarCrystal(client);
				if (slot >= 0) {
					selectSlot(client, slot);
					resetDelay();
				}
			}
			wasSprinting = client.player.isSprinting();
			return;
		}
		if (System.currentTimeMillis() - lastActionAt < rolledDelay) {
			wasSprinting = client.player.isSprinting();
			return;
		}

		resetDelay();
		PlayerEntity enemy = closestEnemy(client);
		if (passesDamageTick(client, enemy)) {
			if (client.crosshairTarget instanceof EntityHitResult hit
					&& isCrystalTarget(hit.getEntity())) {
				Entity target = hit.getEntity();
				if (!pauseOnKill.value() || !DeathLootDetector.isLootNearby(target.getBlockPos())) {
					attackCrystal(client, target, client.player.getYaw(), client.player.getPitch());
					if (enemy != null) {
						lastCrystalDamage = (float) ExplosionDamageCalculator.crystalDamage(
								enemy, target.getEntityPos(), null);
					}
					lastPlacePos = null;
					renderTargetPos = target.getBlockPos().down();
				}
			} else if (headBob.value()) {
				tryHeadBob(client, enemy);
			}
		}

		if (client.crosshairTarget instanceof BlockHitResult blockHit
				&& canPlaceCrystal(client, blockHit.getBlockPos())) {
			if (client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, blockHit).isAccepted()) {
				client.player.swingHand(Hand.MAIN_HAND);
			}
			lastPlacePos = blockHit.getBlockPos().toImmutable();
			renderTargetPos = lastPlacePos;
		}
		wasSprinting = client.player.isSprinting();
	}

	private void tryHeadBob(MinecraftClient client, PlayerEntity enemy) {
		BlockPos basePos = lastPlacePos;
		if (basePos == null && client.crosshairTarget instanceof BlockHitResult blockHit) {
			basePos = blockHit.getBlockPos();
		}
		if (basePos == null) {
			return;
		}

		for (Entity entity : client.world.getEntities()) {
			if (!(entity instanceof EndCrystalEntity)) {
				continue;
			}
			Vec3d crystalPos = entity.getEntityPos();
			if (crystalPos.distanceTo(basePos.up().toCenterPos()) >= 1.0D) {
				continue;
			}
			Box box = entity.getBoundingBox();
			Vec3d eyePos = client.player.getEyePos();
			double dx = Math.max(box.minX - eyePos.x, Math.max(0.0D, eyePos.x - box.maxX));
			double dy = Math.max(box.minY - eyePos.y, Math.max(0.0D, eyePos.y - box.maxY));
			double dz = Math.max(box.minZ - eyePos.z, Math.max(0.0D, eyePos.z - box.maxZ));
			if (Math.sqrt(dx * dx + dy * dy + dz * dz) > 2.7D
					|| pauseOnKill.value() && DeathLootDetector.isLootNearby(entity.getBlockPos())) {
				continue;
			}

			Vec3d closestPoint = closestPoint(box, eyePos);
			Vec3d aimPoint = closestPoint.add(box.getCenter().subtract(closestPoint).multiply(0.3D));
			Vec3d delta = aimPoint.subtract(eyePos);
			float pitch = MathHelper.clamp((float) -Math.toDegrees(
					Math.atan2(delta.y, Math.hypot(delta.x, delta.z))), -89.9F, 89.9F);
			Vec3d look = Vec3d.fromPolar(pitch, client.player.getYaw());
			Optional<Vec3d> hitPoint = box.expand(0.1D).raycast(eyePos, eyePos.add(look.multiply(3.0D)));
			if (hitPoint.isEmpty() || eyePos.distanceTo(hitPoint.get()) > 2.9D) {
				continue;
			}

			ServerRotation.set(client.player.getYaw(), pitch);
			clearRotationNextTick = true;
			attackCrystal(client, entity, client.player.getYaw(), pitch);
			if (enemy != null) {
				lastCrystalDamage = (float) ExplosionDamageCalculator.crystalDamage(enemy, crystalPos, null);
			}
			lastPlacePos = null;
			renderTargetPos = entity.getBlockPos().down();
			return;
		}
	}

	private boolean passesDamageTick(MinecraftClient client, PlayerEntity target) {
		if (!damageTick.value() || target == null) {
			return true;
		}
		if (target.hurtTime == 0) {
			lastCrystalDamage = 0.0F;
		}

		Vec3d explosionPos = Vec3d.ZERO;
		if (client.crosshairTarget instanceof BlockHitResult blockHit) {
			explosionPos = blockHit.getPos().add(0.0D, 1.0D, 0.0D);
		} else if (client.crosshairTarget instanceof EntityHitResult entityHit) {
			explosionPos = entityHit.getEntity().getEntityPos();
		}
		float damage = (float) ExplosionDamageCalculator.crystalDamage(target, explosionPos, null);
		return damage >= lastCrystalDamage;
	}

	private void attackCrystal(MinecraftClient client, Entity target, float yaw, float pitch) {
		if (wasSprinting) {
			if (queuedAttacks.size() < 4
					&& queuedAttacks.stream().noneMatch(attack -> attack.entity() == target)) {
				queuedAttacks.add(new QueuedAttack(target, yaw, pitch));
			}
			return;
		}
		client.interactionManager.attackEntity(client.player, target);
		client.player.swingHand(Hand.MAIN_HAND);
	}

	private void processQueuedAttack(MinecraftClient client) {
		if (queuedAttacks.isEmpty() || ServerRotation.active()) {
			return;
		}
		QueuedAttack attack = queuedAttacks.poll();
		if (attack == null || !attack.entity().isAlive()) {
			return;
		}
		Vec3d eyePos = client.player.getEyePos();
		Vec3d rayEnd = eyePos.add(Vec3d.fromPolar(attack.pitch(), attack.yaw()).multiply(3.0D));
		Optional<Vec3d> hitPoint = attack.entity().getBoundingBox().expand(0.1D).raycast(eyePos, rayEnd);
		if (hitPoint.isPresent() && eyePos.distanceTo(hitPoint.get()) <= 2.9D) {
			client.interactionManager.attackEntity(client.player, attack.entity());
			client.player.swingHand(Hand.MAIN_HAND);
		}
	}

	private boolean canPlaceCrystal(MinecraftClient client, BlockPos pos) {
		if (!client.world.getBlockState(pos).isOf(Blocks.BEDROCK)
				&& !client.world.getBlockState(pos).isOf(Blocks.OBSIDIAN)) {
			return false;
		}
		BlockPos above = pos.up();
		return client.world.getBlockState(above).isAir()
				&& client.world.getOtherEntities(null, new Box(above),
						entity -> !(entity instanceof ItemEntity)).isEmpty();
	}

	private boolean validContext(MinecraftClient client) {
		return client.player != null && client.world != null && client.interactionManager != null
				&& client.options != null;
	}

	private Entity crosshairCrystal(MinecraftClient client) {
		if (!(client.crosshairTarget instanceof EntityHitResult hit)) {
			return null;
		}
		Entity target = hit.getEntity();
		return isCrystalTarget(target) && target.isAlive() ? target : null;
	}

	private boolean isCrystalTarget(Entity entity) {
		return entity instanceof EndCrystalEntity || entity instanceof SlimeEntity || entity instanceof MagmaCubeEntity;
	}

	private PlayerEntity closestEnemy(MinecraftClient client) {
		return client.world.getPlayers().stream()
				.filter(player -> player != client.player && player.isAlive())
				.min((first, second) -> Double.compare(client.player.squaredDistanceTo(first),
						client.player.squaredDistanceTo(second)))
				.orElse(null);
	}

	private int findHotbarCrystal(MinecraftClient client) {
		for (int slot = 0; slot < 9; slot++) {
			if (client.player.getInventory().getStack(slot).isOf(Items.END_CRYSTAL)) {
				return slot;
			}
		}
		return -1;
	}

	private void selectSlot(MinecraftClient client, int slot) {
		client.player.getInventory().setSelectedSlot(slot);
	}

	private void resetDelay() {
		int minimum = Math.max(0, Math.min(delayMin.value(), delayMax.value()));
		int maximum = Math.max(minimum, Math.max(delayMin.value(), delayMax.value()));
		rolledDelay = ThreadLocalRandom.current().nextInt(minimum, maximum + 1);
		lastActionAt = System.currentTimeMillis();
	}

	private void resetState() {
		queuedAttacks.clear();
		lastPlacePos = null;
		renderTargetPos = null;
		wasSprinting = false;
		pendingDisable = false;
		pendingDisableTicks = 0;
		lastCrystalDamage = 0.0F;
		renderBox = null;
		renderAlpha = 0.0F;
		lastRenderTime = 0L;
		clearRotationNextTick = false;
	}

	private static Vec3d closestPoint(Box box, Vec3d point) {
		Vec3d clamped = new Vec3d(
				MathHelper.clamp(point.x, box.minX, box.maxX),
				MathHelper.clamp(point.y, box.minY, box.maxY),
				MathHelper.clamp(point.z, box.minZ, box.maxZ));
		return clamped.equals(point) ? box.getCenter() : clamped;
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!render.value()) {
			return;
		}
		long now = System.currentTimeMillis();
		float frameStep = Math.min(1.0F, Math.max(0.0F, (now - lastRenderTime) * 0.005F));
		lastRenderTime = now;
		if (client.player == null || client.world == null || renderTargetPos == null) {
			renderAlpha = Math.max(0.0F, renderAlpha - frameStep);
			if (renderAlpha <= 0.01F) {
				renderBox = null;
				renderTargetPos = null;
			}
			return;
		}

		boolean placing = enabled() && client.player.getMainHandStack().isOf(Items.END_CRYSTAL)
				&& client.crosshairTarget instanceof BlockHitResult;
		float targetAlpha = placing ? (color.value() >>> 24) / 255.0F : 0.0F;
		renderAlpha += MathHelper.clamp(targetAlpha - renderAlpha, -frameStep, frameStep);
		if (renderAlpha <= 0.01F) {
			renderBox = null;
			renderTargetPos = null;
			return;
		}

		if (renderBox == null) {
			renderBox = new Box(renderTargetPos);
		}
		renderBox = renderBox.offset(
				(renderTargetPos.getX() - renderBox.minX) * 0.05D,
				(renderTargetPos.getY() - renderBox.minY) * 0.05D,
				(renderTargetPos.getZ() - renderBox.minZ) * 0.05D);

		Camera camera = client.gameRenderer.getCamera();
		Vec3d eye = camera.getCameraPos();
		MatrixStack.Entry matrices = context.matrices().peek();
		VertexConsumer fill = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());
		VertexConsumer outline = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		int baseColor = color.value();
		int fillColor = withAlpha(baseColor, Math.round(renderAlpha * 63.75F));
		int outlineColor = withAlpha(baseColor, Math.round(renderAlpha * 255.0F));
		ShapeRenderer.drawBoxFill(fill, matrices,
				renderBox.minX - eye.x, renderBox.minY - eye.y, renderBox.minZ - eye.z,
				renderBox.maxX - eye.x, renderBox.maxY - eye.y, renderBox.maxZ - eye.z,
				fillColor, fillColor);
		ShapeRenderer.drawBoxEdges(outline, matrices,
				renderBox.minX - eye.x, renderBox.minY - eye.y, renderBox.minZ - eye.z,
				renderBox.maxX - eye.x, renderBox.maxY - eye.y, renderBox.maxZ - eye.z,
				outlineColor, 1.5F);
	}

	private static int withAlpha(int color, int alpha) {
		return color & 0x00FFFFFF | MathHelper.clamp(alpha, 0, 255) << 24;
	}

	private record QueuedAttack(Entity entity, float yaw, float pitch) {
	}
}
