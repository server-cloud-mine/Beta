package com.birowo.client.features.combat;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Direction;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.DeathLootDetector;
import com.birowo.client.platform.rotation.ServerRotation;

public final class AutoHitCrystalFeature extends Feature {
	private enum Mode {
		NONE,
		SINGLE_TAP,
		DOUBLE_TAP,
		INFINITE
	}

	private enum Stage {
		IDLE,
		PLACE_OBSIDIAN,
		WAIT_OBSIDIAN,
		SWITCH_CRYSTAL,
		PLACE_CRYSTAL,
		BREAK_FIRST,
		WAIT_SECOND,
		PLACE_SECOND,
		BREAK_SECOND
	}

	private static volatile boolean active;

	private final ConfigValue<Boolean> stopInAir = setting(ConfigValues.ofBoolean("stop_in_air", false));
	private final ConfigValue<Boolean> swordOnly = setting(ConfigValues.ofBoolean("sword_only", false));
	private final ConfigValue<Boolean> pauseOnKill = setting(ConfigValues.ofBoolean("pause_on_kill", false));
	private final ConfigValue<Boolean> perfectTiming = setting(ConfigValues.ofBoolean("perfect_timing", false));
	private final ConfigValue<Boolean> silentRotations = setting(ConfigValues.ofBoolean("silent_rotations", false));
	private final ConfigValue<Mode> mode = setting(ConfigValues.ofEnum("crystal_mode", Mode.SINGLE_TAP));
	private final ConfigValue<Integer> delayMin = setting(ConfigValues.ofInt("delay_min", 30, 0, 200));
	private final ConfigValue<Integer> delayMax = setting(ConfigValues.ofInt("delay_max", 50, 0, 200));
	private final ConfigValue<Integer> crystalDelayMin = setting(ConfigValues.ofInt("crystal_delay_min", 50, 0, 200));
	private final ConfigValue<Integer> crystalDelayMax = setting(ConfigValues.ofInt("crystal_delay_max", 150, 0, 200));

	private Stage stage = Stage.IDLE;
	private BlockPos basePos;
	private BlockPos placementBlock;
	private Direction placementSide;
	private int previousSlot = -1;
	private int placementWait;
	private long actionAt;
	private long secondCrystalAt;
	private EndCrystalEntity pendingSilentAttack;
	private boolean pendingSequenceBreak;

	public AutoHitCrystalFeature() {
		super("autohitcrystal", "AutoHitCrystal", "Chains obsidian and crystal placement into a break sequence.",
				FeatureCategory.COMBAT);
		mode.format(value -> switch (value) {
			case NONE -> "None";
			case SINGLE_TAP -> "Single Tap";
			case DOUBLE_TAP -> "Double Tap";
			case INFINITE -> "Infinite";
		});
		delayMin.format(value -> value + " ms");
		delayMax.format(value -> value + " ms");
		crystalDelayMin.format(value -> value + " ms");
		crystalDelayMax.format(value -> value + " ms");
	}

	@Override
	protected void onEnable() {
		reset();
		active = mode.value() != Mode.NONE;
	}

	@Override
	protected void onDisable() {
		active = false;
		ServerRotation.clear();
		pendingSilentAttack = null;
		pendingSequenceBreak = false;
		restoreSlot(MinecraftClient.getInstance());
		reset();
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (pendingSilentAttack != null) {
			EndCrystalEntity crystal = pendingSilentAttack;
			boolean sequenceBreak = pendingSequenceBreak;
			pendingSilentAttack = null;
			pendingSequenceBreak = false;
			if (client.player != null && client.world != null && client.interactionManager != null
					&& client.currentScreen == null && crystal.isAlive() && !crystal.isRemoved()) {
				client.interactionManager.attackEntity(client.player, crystal);
				client.player.swingHand(Hand.MAIN_HAND);
				if (sequenceBreak) {
					afterBreak(client);
				} else {
					active = false;
					scheduleAction(delayMin.value(), delayMax.value());
				}
			}
			ServerRotation.clear();
			return;
		}
		active = mode.value() != Mode.NONE;
		if (client.player == null || client.world == null || client.interactionManager == null
				|| client.currentScreen != null || !client.isWindowFocused() || client.player.isUsingItem()
				|| stopInAir.value() && !client.player.isOnGround()
				|| client.player.getMainHandStack().isOf(Items.NETHERITE_SPEAR)
				|| System.currentTimeMillis() < actionAt) {
			return;
		}

		if (stage == Stage.IDLE && swordOnly.value()
				&& !client.player.getMainHandStack().isIn(ItemTags.SWORDS)) {
			return;
		}

		if (stage == Stage.IDLE) {
			beginFromCrosshair(client);
			return;
		}
		advance(client);
	}

	private void beginFromCrosshair(MinecraftClient client) {
		if (mode.value() == Mode.NONE) {
			active = false;
			return;
		}
		if (client.crosshairTarget instanceof EntityHitResult hit
				&& hit.getEntity() instanceof EndCrystalEntity crystal) {
			if (mode.value() == Mode.NONE || shouldPauseBreak(client, crystal)) {
				active = false;
				return;
			}
			attack(client, crystal);
			if (pendingSilentAttack != null) {
				active = false;
				return;
			}
			active = false;
			scheduleAction(delayMin.value(), delayMax.value());
			return;
		}
		if (!(client.crosshairTarget instanceof BlockHitResult hit)
				|| !isSolidTarget(client, hit.getBlockPos())) {
			active = false;
			return;
		}

		BlockPos hitPos = hit.getBlockPos();
		if (isCrystalBase(client, hitPos)) {
			basePos = hitPos;
			stage = Stage.SWITCH_CRYSTAL;
		} else {
			placementBlock = hitPos;
			placementSide = hit.getSide();
			basePos = client.world.getBlockState(hitPos).isReplaceable() ? hitPos : hitPos.offset(hit.getSide());
			stage = Stage.PLACE_OBSIDIAN;
		}
		actionAt = 0L;
		active = true;
	}

	private void advance(MinecraftClient client) {
		switch (stage) {
			case PLACE_OBSIDIAN -> {
				if (!(client.crosshairTarget instanceof BlockHitResult hit) || basePos == null
						|| placementBlock == null || !hit.getBlockPos().equals(placementBlock)
						|| hit.getSide() != placementSide || hasEntity(client, basePos)
						|| !client.world.getBlockState(basePos).isAir()
								&& !client.world.getBlockState(basePos).isReplaceable()) {
					finish(client);
					return;
				}
				if (!switchTo(client, Items.OBSIDIAN)) {
					finish(client);
					return;
				}
				client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit);
				stage = Stage.WAIT_OBSIDIAN;
				placementWait = 0;
				scheduleAction(delayMin.value(), delayMax.value());
			}
			case WAIT_OBSIDIAN -> {
				if (basePos != null && isCrystalBase(client, basePos)) {
					stage = Stage.SWITCH_CRYSTAL;
					actionAt = 0L;
				} else if (++placementWait >= 5) {
					stage = Stage.PLACE_OBSIDIAN;
					actionAt = 0L;
				}
			}
			case SWITCH_CRYSTAL -> {
				if (!switchTo(client, Items.END_CRYSTAL)) {
					finish(client);
					return;
				}
				stage = stage == Stage.SWITCH_CRYSTAL && secondCrystalAt > 0L
						? Stage.PLACE_SECOND : Stage.PLACE_CRYSTAL;
				scheduleAction(delayMin.value(), delayMax.value());
			}
			case PLACE_CRYSTAL, PLACE_SECOND -> {
				if (basePos == null || !isCrystalBase(client, basePos) || hasEntity(client, basePos)
						|| System.currentTimeMillis() < secondCrystalAt) {
					return;
				}
				BlockHitResult crystalHit = new BlockHitResult(Vec3d.ofCenter(basePos),
						net.minecraft.util.math.Direction.UP, basePos, false);
				client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, crystalHit);
				stage = stage == Stage.PLACE_SECOND ? Stage.BREAK_SECOND : Stage.BREAK_FIRST;
				scheduleAction(delayMin.value(), delayMax.value());
			}
			case BREAK_FIRST, BREAK_SECOND -> breakAtCrosshair(client);
			case WAIT_SECOND -> {
				if (System.currentTimeMillis() >= secondCrystalAt) {
					stage = Stage.PLACE_SECOND;
					actionAt = 0L;
				}
			}
			case IDLE -> {
			}
		}
	}

	private void breakAtCrosshair(MinecraftClient client) {
		if (perfectTiming.value() && closestTarget(client) != null && closestTarget(client).hurtTime != 0) {
			return;
		}
		if (client.crosshairTarget instanceof EntityHitResult hit
				&& hit.getEntity() instanceof EndCrystalEntity crystal) {
			if (shouldPauseBreak(client, crystal)) {
				return;
			}
			attack(client, crystal);
			if (pendingSilentAttack != null) {
				return;
			}
			afterBreak(client);
			return;
		}
		if (silentRotations.value() && client.crosshairTarget instanceof BlockHitResult hit
				&& basePos != null && hit.getBlockPos().equals(basePos)) {
			EndCrystalEntity crystal = findCrystal(client, basePos);
			if (crystal != null && !shouldPauseBreak(client, crystal)) {
				attack(client, crystal);
				if (pendingSilentAttack != null) {
					return;
				}
				afterBreak(client);
			}
		}
	}

	private void afterBreak(MinecraftClient client) {
		if (stage == Stage.BREAK_FIRST && (mode.value() == Mode.DOUBLE_TAP || mode.value() == Mode.INFINITE)) {
			stage = Stage.WAIT_SECOND;
			scheduleCrystalDelay();
			scheduleAction(delayMin.value(), delayMax.value());
		} else if (stage == Stage.BREAK_SECOND && mode.value() == Mode.INFINITE) {
			stage = Stage.WAIT_SECOND;
			scheduleCrystalDelay();
			scheduleAction(delayMin.value(), delayMax.value());
		} else {
			finish(client);
		}
	}

	private void attack(MinecraftClient client, EndCrystalEntity crystal) {
		if (silentRotations.value()) {
			Vec3d origin = client.player.getEyePos();
			Vec3d aim = crystal.getBoundingBox().getCenter();
			double dx = aim.x - origin.x;
			double dy = aim.y - origin.y;
			double dz = aim.z - origin.z;
			float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
			ServerRotation.set(yaw, MathHelper.clamp(pitch, -89.9F, 89.9F));
			pendingSilentAttack = crystal;
			pendingSequenceBreak = stage == Stage.BREAK_FIRST || stage == Stage.BREAK_SECOND;
			return;
		}
		client.interactionManager.attackEntity(client.player, crystal);
		client.player.swingHand(Hand.MAIN_HAND);
	}

	private boolean shouldPauseBreak(MinecraftClient client, EndCrystalEntity crystal) {
		return pauseOnKill.value() && DeathLootDetector.isLootNearby(crystal.getBlockPos());
	}

	private PlayerEntity closestTarget(MinecraftClient client) {
		return client.world.getPlayers().stream()
				.filter(player -> player != client.player && player.isAlive()
						&& client.player.distanceTo(player) <= 10.0F)
				.min((first, second) -> Double.compare(client.player.squaredDistanceTo(first),
						client.player.squaredDistanceTo(second)))
				.orElse(null);
	}

	private EndCrystalEntity findCrystal(MinecraftClient client, BlockPos pos) {
		return client.world.getEntitiesByClass(EndCrystalEntity.class, new Box(pos.up()).expand(1.0D),
				Entity::isAlive).stream().findFirst().orElse(null);
	}

	private boolean switchTo(MinecraftClient client, Item item) {
		for (int slot = 0; slot < 9; slot++) {
			if (client.player.getInventory().getStack(slot).isOf(item)) {
				if (previousSlot < 0) {
					previousSlot = client.player.getInventory().getSelectedSlot();
				}
				client.player.getInventory().setSelectedSlot(slot);
				return client.player.getInventory().getSelectedSlot() == slot;
			}
		}
		return client.player.getMainHandStack().isOf(item);
	}

	private void restoreSlot(MinecraftClient client) {
		if (previousSlot >= 0 && client.player != null) {
			client.player.getInventory().setSelectedSlot(previousSlot);
		}
		previousSlot = -1;
	}

	private void finish(MinecraftClient client) {
		restoreSlot(client);
		setEnabled(false);
	}

	private void reset() {
		stage = Stage.IDLE;
		basePos = null;
		placementBlock = null;
		placementSide = null;
		placementWait = 0;
		actionAt = 0L;
		secondCrystalAt = 0L;
	}

	private boolean isSolidTarget(MinecraftClient client, BlockPos pos) {
		return !client.world.getBlockState(pos).isAir();
	}

	private boolean isCrystalBase(MinecraftClient client, BlockPos pos) {
		return client.world.getBlockState(pos).isOf(Blocks.OBSIDIAN)
				|| client.world.getBlockState(pos).isOf(Blocks.BEDROCK);
	}

	private boolean hasEntity(MinecraftClient client, BlockPos pos) {
		return client.world.getOtherEntities(null, new Box(pos.up())).stream().anyMatch(Entity::isAlive);
	}

	private void scheduleAction(int minimum, int maximum) {
		int low = Math.min(minimum, maximum);
		int high = Math.max(minimum, maximum);
		actionAt = System.currentTimeMillis() + ThreadLocalRandom.current().nextLong(low, high + 1L);
	}

	private void scheduleCrystalDelay() {
		int low = Math.min(crystalDelayMin.value(), crystalDelayMax.value());
		int high = Math.max(crystalDelayMin.value(), crystalDelayMax.value());
		secondCrystalAt = System.currentTimeMillis() + ThreadLocalRandom.current().nextLong(low, high + 1L);
	}

	public static boolean active() {
		return active;
	}
}
