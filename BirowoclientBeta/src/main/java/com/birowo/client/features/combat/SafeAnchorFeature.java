package com.birowo.client.features.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.RespawnAnchorBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.ExplosionDamageCalculator;
import com.birowo.client.platform.combat.SafeAnchorController;
import com.birowo.client.platform.rotation.ServerRotation;

/**
 * Places a protective block around dangerous respawn anchors.
 */
public final class SafeAnchorFeature extends Feature {
	private enum Mode {
		LEGIT,
		BLATANT
	}

	private enum CoverTiming {
		BEFORE_CHARGE,
		AFTER_CHARGE
	}

	private enum SwapMode {
		NONE,
		NORMAL,
		SILENT
	}

	private enum CoverBlock {
		GLOWSTONE,
		OBSIDIAN
	}

	private final ConfigValue<Mode> mode = setting(ConfigValues.ofEnum("mode", Mode.LEGIT));
	private final ConfigValue<Boolean> onlyOwn = setting(ConfigValues.ofBoolean("only_own", true));
	private final ConfigValue<Double> minDamage = setting(ConfigValues.ofDouble("min_damage", 5.0D, 0.0D, 30.0D, 0.1D));
	private final ConfigValue<Double> maxDamage = setting(ConfigValues.ofDouble("max_damage", 5.0D, 0.0D, 30.0D, 0.1D));
	private final ConfigValue<CoverTiming> coverTiming = setting(
			ConfigValues.ofEnum("cover_timing", CoverTiming.BEFORE_CHARGE));
	private final ConfigValue<Integer> minDelay = setting(ConfigValues.ofInt("delay_min", 20, 0, 500));
	private final ConfigValue<Integer> maxDelay = setting(ConfigValues.ofInt("delay_max", 100, 0, 500));
	private final ConfigValue<SwapMode> swap = setting(ConfigValues.ofEnum("swap", SwapMode.NONE));
	private final ConfigValue<CoverBlock> coverBlock = setting(ConfigValues.ofEnum("block", CoverBlock.GLOWSTONE));
	private final ConfigValue<Integer> limit = setting(ConfigValues.ofInt("limit", 1, 1, 5));
	private final ConfigValue<Double> fov = setting(ConfigValues.ofDouble("fov", 180.0D, 0.0D, 180.0D, 1.0D));

	private final Map<BlockPos, Integer> coverCounts = new HashMap<>();
	private final Map<BlockPos, Long> firstSeenAt = new HashMap<>();
	private long nextActionAt;
	private boolean clearRotationNextTick;

	public SafeAnchorFeature() {
		super("safeanchor", "SafeAnchor", "Covers respawn anchors when the predicted self-damage is high.",
				FeatureCategory.COMBAT);
		mode.format(value -> title(value.name()));
		coverTiming.format(value -> value == CoverTiming.BEFORE_CHARGE ? "Before Charge" : "After Charge");
		swap.format(value -> value == SwapMode.NORMAL ? "Normal" : title(value.name()));
		coverBlock.format(value -> value == CoverBlock.GLOWSTONE ? "Glowstone" : "Obsidian");
		minDamage.format(value -> String.format("%.1f HP", value));
		maxDamage.format(value -> String.format("%.1f HP", value));
		minDelay.format(value -> value + " ms");
		maxDelay.format(value -> value + " ms");
		fov.format(value -> String.format("%.0f°", value));
	}

	@Override
	protected void onEnable() {
		coverCounts.clear();
		firstSeenAt.clear();
		nextActionAt = 0L;
		clearRotationNextTick = false;
		SafeAnchorController.reset(MinecraftClient.getInstance().world);
		configureController();
	}

	@Override
	protected void onDisable() {
		SafeAnchorController.configure(false, false, false);
		coverCounts.clear();
		firstSeenAt.clear();
		ServerRotation.clear();
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (clearRotationNextTick) {
			ServerRotation.clear();
			clearRotationNextTick = false;
		}
		configureController();
		if (client.player == null || client.world == null || client.interactionManager == null
				|| client.currentScreen != null || client.player.isUsingItem()) {
			return;
		}

		SafeAnchorController.syncWorld(client.world);
		coverCounts.keySet().removeIf(pos -> !client.world.getBlockState(pos).isOf(Blocks.RESPAWN_ANCHOR));
		firstSeenAt.keySet().removeIf(pos -> !client.world.getBlockState(pos).isOf(Blocks.RESPAWN_ANCHOR));
		if (mode.value() == Mode.LEGIT) {
			runLegit(client);
		} else {
			runBlatant(client);
		}
	}

	private void runLegit(MinecraftClient client) {
		BlockPos anchor = SafeAnchorController.lastPlacedAnchor();
		if (anchor == null || !client.world.getBlockState(anchor).isOf(Blocks.RESPAWN_ANCHOR)
				|| client.player.getY() < anchor.getY()
				|| client.player.squaredDistanceTo(anchor.toCenterPos()) > 5.0D * 5.0D
				|| covered(anchor)) {
			return;
		}
		if (!eligibleDamage(client, anchor)) {
			return;
		}
		if (coverTiming.value() == CoverTiming.AFTER_CHARGE
				&& client.world.getBlockState(anchor).get(RespawnAnchorBlock.CHARGES) == 0) {
			return;
		}
		if (System.currentTimeMillis() < nextActionAt
				|| !(client.crosshairTarget instanceof BlockHitResult hit)
				|| hit.getType() != HitResult.Type.BLOCK || hit.getBlockPos().equals(anchor)) {
			return;
		}

		BlockPos supportPos = hit.getBlockPos();
		BlockPos coverPos = supportPos.offset(hit.getSide());
		if (coverPos.getY() > anchor.getY() || coverPos.getY() < anchor.getY() - 1
				|| anchor.getSquaredDistance(coverPos.toCenterPos()) > 36.0D
				|| hasEntity(client, coverPos)) {
			return;
		}
		BlockState state = selectedBlock().getDefaultState();
		double covered = ExplosionDamageCalculator.anchorDamage(client.player, anchor.toCenterPos(), coverPos, state);
		if (covered > maxDamage.value() || !hasBlock(client, selectedBlock())) {
			return;
		}

		if (interactWithBlock(client, hit, selectedBlock())) {
			coverCounts.merge(anchor.toImmutable(), 1, Integer::sum);
			scheduleNextAction();
		}
	}

	private void runBlatant(MinecraftClient client) {
		if (System.currentTimeMillis() < nextActionAt || !hasBlock(client, selectedBlock())) {
			return;
		}

		BlockPos origin = client.player.getBlockPos();
		BlockPos bestAnchor = null;
		AimHit bestHit = null;
		double bestCoveredDamage = Double.MAX_VALUE;
		BlockState coverState = selectedBlock().getDefaultState();
		for (int x = -10; x <= 10; x++) {
			for (int y = -10; y <= 10; y++) {
				for (int z = -10; z <= 10; z++) {
					BlockPos anchor = origin.add(x, y, z);
					if (!client.world.getBlockState(anchor).isOf(Blocks.RESPAWN_ANCHOR)
							|| anchor.toCenterPos().squaredDistanceTo(client.player.getX(), client.player.getY(),
									client.player.getZ()) > 100.0D
							|| onlyOwn.value() && !SafeAnchorController.isOwnAnchor(anchor)
							|| covered(anchor) || !eligibleDamage(client, anchor)
							|| !reactionElapsed(anchor)) {
						continue;
					}

					for (int dx = -5; dx <= 5; dx++) {
						for (int dz = -5; dz <= 5; dz++) {
							BlockPos support = anchor.add(dx, -1, dz);
							BlockPos cover = anchor.add(dx, 0, dz);
							if (!client.world.getBlockState(support).isSolidBlock(client.world, support)
									|| hasEntity(client, cover)
									|| client.player.squaredDistanceTo(anchor.toCenterPos()) > 5.0D * 5.0D) {
								continue;
							}
							double damage = ExplosionDamageCalculator.anchorDamage(client.player,
									anchor.toCenterPos(), cover, coverState);
							if (damage > maxDamage.value()) {
								continue;
							}
							AimHit hit = visibleSupport(client, support);
							if (hit != null && damage < bestCoveredDamage) {
								bestAnchor = anchor.toImmutable();
								bestHit = hit;
								bestCoveredDamage = damage;
							}
						}
					}
				}
			}
		}

		if (bestHit == null || bestAnchor == null) {
			return;
		}
		ServerRotation.set(bestHit.yaw, bestHit.pitch);
		clearRotationNextTick = true;
		if (interactWithBlock(client, bestHit.hit, selectedBlock())) {
			coverCounts.merge(bestAnchor, 1, Integer::sum);
			scheduleNextAction();
		}
	}

	private boolean eligibleDamage(MinecraftClient client, BlockPos anchor) {
		return ExplosionDamageCalculator.anchorDamage(client.player, anchor.toCenterPos()) >= minDamage.value()
				&& !covered(anchor);
	}

	private boolean covered(BlockPos pos) {
		return coverCounts.getOrDefault(pos, 0) >= limit.value();
	}

	private boolean reactionElapsed(BlockPos anchor) {
		long now = System.currentTimeMillis();
		long firstSeen = firstSeenAt.computeIfAbsent(anchor.toImmutable(), ignored -> now);
		return now - firstSeen >= minDelay.value();
	}

	private AimHit visibleSupport(MinecraftClient client, BlockPos support) {
		Vec3d eye = client.player.getEyePos();
		Vec3d point = new Vec3d(support.getX() + 0.5D, support.getY() + 0.99D, support.getZ() + 0.5D);
		Vec3d delta = point.subtract(eye);
		double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
		float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
		float yawDelta = MathHelper.wrapDegrees(yaw - client.player.getYaw());
		if (Math.abs(yawDelta) > fov.value()) {
			return null;
		}
		Vec3d direction = Vec3d.fromPolar(pitch, yaw).multiply(5.0D);
		var ray = client.world.raycast(new RaycastContext(eye, eye.add(direction),
				RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, client.player));
		if (!(ray instanceof BlockHitResult hit) || !hit.getBlockPos().equals(support)
				|| hit.getPos().distanceTo(point) > 0.5D) {
			return null;
		}
		return new AimHit(hit, yaw, pitch);
	}

	private boolean interactWithBlock(MinecraftClient client, BlockHitResult hit, Block block) {
		int oldSlot = client.player.getInventory().getSelectedSlot();
		int itemSlot = findHotbarBlock(client, block.asItem());
		if (swap.value() == SwapMode.NONE) {
			if (!client.player.getMainHandStack().isOf(block.asItem())) {
				return false;
			}
			return client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit).isAccepted();
		}
		if (itemSlot < 0) {
			return false;
		}
		if (swap.value() == SwapMode.SILENT) {
			client.player.getInventory().setSelectedSlot(itemSlot);
			client.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(itemSlot));
			try {
				return client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit).isAccepted();
			} finally {
				client.player.getInventory().setSelectedSlot(oldSlot);
				client.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(oldSlot));
			}
		}
		client.player.getInventory().setSelectedSlot(itemSlot);
		try {
			return client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit).isAccepted();
		} finally {
			client.player.getInventory().setSelectedSlot(oldSlot);
		}
	}

	private int findHotbarBlock(MinecraftClient client, Item item) {
		for (int slot = 0; slot < 9; slot++) {
			if (client.player.getInventory().getStack(slot).isOf(item)) {
				return slot;
			}
		}
		return -1;
	}

	private boolean hasBlock(MinecraftClient client, Block block) {
		return client.player.getMainHandStack().isOf(block.asItem())
				|| swap.value() != SwapMode.NONE && findHotbarBlock(client, block.asItem()) >= 0;
	}

	private boolean hasEntity(MinecraftClient client, BlockPos pos) {
		return client.world.getOtherEntities(null, new Box(pos)).stream().anyMatch(Entity::isAlive);
	}

	private Block selectedBlock() {
		return coverBlock.value() == CoverBlock.GLOWSTONE ? Blocks.GLOWSTONE : Blocks.OBSIDIAN;
	}

	private void scheduleNextAction() {
		int minimum = Math.min(minDelay.value(), maxDelay.value());
		int maximum = Math.max(minDelay.value(), maxDelay.value());
		nextActionAt = System.currentTimeMillis()
				+ ThreadLocalRandom.current().nextLong(minimum, maximum + 1L);
	}

	private void configureController() {
		SafeAnchorController.configure(true, onlyOwn.value(), mode.value() == Mode.LEGIT);
	}

	private static String title(String value) {
		String lower = value.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
		return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
	}

	private record AimHit(BlockHitResult hit, float yaw, float pitch) {
	}
}
