package com.birowo.client.features.combat;

import java.util.Comparator;
import java.util.Random;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.hit.HitResult.Type;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec2f;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.camera.FreeCam;
import com.birowo.client.platform.mixin.InputAccessor;

/**
 * Corz-style mouse-step aim assistance with prediction and bounded rotation steps.
 */
public final class AimAssistFeature extends Feature {
	private enum Targets {
		PLAYERS,
		PLAYERS_AND_MOBS,
		MOBS
	}

	private enum Mode {
		SIMPLE,
		ADAPTIVE
	}

	private final ConfigValue<Mode> mode = setting(ConfigValues.ofEnum("mode", Mode.SIMPLE));
	private final ConfigValue<Targets> targets = setting(ConfigValues.ofEnum("targets", Targets.PLAYERS));
	private final ConfigValue<Boolean> requireMouseDown = setting(ConfigValues.ofBoolean("require_mouse_down", true));
	private final ConfigValue<Double> horizontalSpeed = setting(ConfigValues.ofDouble("horizontal_speed", 5.0D, 1.0D, 10.0D, 0.1D));
	private final ConfigValue<Boolean> aimVertically = setting(ConfigValues.ofBoolean("aim_vertically", false));
	private final ConfigValue<Double> verticalSpeed = setting(ConfigValues.ofDouble("vertical_speed", 5.0D, 1.0D, 10.0D, 0.1D));
	private final ConfigValue<Double> maxAngle = setting(ConfigValues.ofDouble("max_angle", 180.0D, 1.0D, 360.0D, 1.0D));
	private final ConfigValue<Double> distance = setting(ConfigValues.ofDouble("distance", 5.0D, 1.0D, 8.0D, 0.1D));
	private final ConfigValue<Boolean> visibilityCheck = setting(ConfigValues.ofBoolean("visibility_check", true));
	private final ConfigValue<Boolean> weaponsOnly = setting(ConfigValues.ofBoolean("weapons_only", false));
	private final ConfigValue<Boolean> strafeIncrease = setting(ConfigValues.ofBoolean("strafe_increase", false));

	private final MouseNoiseGenerator simpleAimSolver = new MouseNoiseGenerator(new Random());
	private final SmoothAimController adaptiveAimSolver = new SmoothAimController(new Random());
	private final AimStepBudget mouseStepConverter = new AimStepBudget(40.0D, 20.0D);
	private final FixedRateTicker assistTimer = new FixedRateTicker(1000);
	private LivingEntity target;
	private Vec3d lastTargetPos;
	private int lockTicksRemaining;
	private int ticksSinceAcquire;
	private long handCrosshairCooldownEndMs;
	private Mode activeMode;

	public AimAssistFeature() {
		super("aimassist", "AimAssist", "Smoothly assists aim towards a nearby target.", FeatureCategory.COMBAT);
		mode.format(value -> value == Mode.ADAPTIVE ? "Adaptive" : "Simple");
		targets.format(value -> switch (value) {
			case PLAYERS -> "Players";
			case PLAYERS_AND_MOBS -> "Players + Mobs";
			case MOBS -> "Mobs";
		});
		activeMode = mode.value();
	}

	@Override
	protected void onEnable() {
		resetAll();
	}

	@Override
	protected void onDisable() {
		resetAll();
	}

	@Override
	public void onTick() {
		mouseStepConverter.resetBudgets();
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || client.currentScreen != null) {
			clearTarget();
			assistTimer.reset();
		}
	}

	@Override
	public void onRender() {
		MinecraftClient client = MinecraftClient.getInstance();
		ClientPlayerEntity player = client.player;
		int elapsedTicks = assistTimer.getElapsedTicks(System.nanoTime());
		if (player == null || client.world == null || client.interactionManager == null
				|| client.options == null || client.currentScreen != null) {
			clearTarget();
			return;
		}

		if (mode.value() != activeMode) {
			activeMode = mode.value();
			clearTarget();
		}
		if (!isAimAllowed(client, player)
				|| requireMouseDown.value() && !client.options.attackKey.isPressed()) {
			clearTarget();
			return;
		}

		updateTargetSelection(elapsedTicks, client, player);
		if (target != null && elapsedTicks > 0) {
			float tickProgress = client.getRenderTickCounter().getTickProgress(false);
			RotationDelta delta = activeMode == Mode.ADAPTIVE
					? computeAdaptiveAim(elapsedTicks, tickProgress, player)
					: computeSimpleAim(elapsedTicks, tickProgress, player);
			applyAimDelta(delta, player, client);
		}
	}

	private boolean isAimAllowed(MinecraftClient client, ClientPlayerEntity player) {
		if (FreeCam.active()) {
			return false;
		}
		if (weaponsOnly.value() && !isMeleeWeapon(player)) {
			return false;
		}
		long now = System.currentTimeMillis();
		boolean toolOverBlock = (player.getMainHandStack().isIn(ItemTags.PICKAXES)
				|| player.getMainHandStack().isIn(ItemTags.SHOVELS))
				&& client.crosshairTarget != null && client.crosshairTarget.getType() == Type.BLOCK;
		if (toolOverBlock) {
			handCrosshairCooldownEndMs = now + 250L;
			return false;
		}
		return now >= handCrosshairCooldownEndMs;
	}

	private void updateTargetSelection(int elapsedTicks, MinecraftClient client, ClientPlayerEntity player) {
		ticksSinceAcquire += elapsedTicks;
		if (target != null && !isValidTarget(player, target)) {
			clearTarget();
		}
		if (target == null) {
			if (lockTicksRemaining > 0) {
				lockTicksRemaining -= elapsedTicks;
			} else {
				lockTicksRemaining = 20;
				LivingEntity next = findBestTarget(client, player);
				if (next != null) {
					target = next;
					ticksSinceAcquire = 0;
					resetPrediction();
				}
			}
		} else if (!requireMouseDown.value() && ticksSinceAcquire > 700) {
			ticksSinceAcquire = 0;
			LivingEntity next = findBestTarget(client, player);
			if (next != null && next != target) {
				target = next;
				resetPrediction();
			}
		}
	}

	private LivingEntity findBestTarget(MinecraftClient client, ClientPlayerEntity player) {
		return client.world.getEntitiesByClass(LivingEntity.class,
						player.getBoundingBox().expand(distance.value()),
						entity -> isValidTarget(player, entity))
				.stream()
				.min(Comparator.comparingDouble((LivingEntity entity) -> yawDistance(player, entity))
						.thenComparingDouble(player::squaredDistanceTo))
				.orElse(null);
	}

	private boolean isValidTarget(ClientPlayerEntity player, LivingEntity entity) {
		if (entity == player || !entity.isAlive() || entity == player.getVehicle()
				|| player.distanceTo(entity) > distance.value()
				|| entity instanceof PlayerEntity playerEntity && playerEntity.isSpectator()) {
			return false;
		}
		boolean playerTarget = entity instanceof PlayerEntity;
		if (targets.value() == Targets.PLAYERS && !playerTarget
				|| targets.value() == Targets.MOBS && playerTarget
				|| playerTarget && ((PlayerEntity) entity).isTeammate(player)) {
			return false;
		}
		return (maxAngle.value() >= 360.0D || yawDistance(player, entity) <= maxAngle.value() / 2.0D)
				&& (!visibilityCheck.value() || player.canSee(entity));
	}

	private RotationDelta computeSimpleAim(int steps, float tickProgress, ClientPlayerEntity player) {
		Vec3d camera = player.getCameraPosVec(tickProgress);
		Vec3d targetPos = target.getLerpedPos(tickProgress);
		double velocityX = 0.0D;
		double velocityZ = 0.0D;
		if (lastTargetPos != null) {
			velocityX = (targetPos.x - lastTargetPos.x) / steps;
			velocityZ = (targetPos.z - lastTargetPos.z) / steps;
		}
		lastTargetPos = targetPos;
		double predictedX = targetPos.x + velocityX * 1.7D;
		double predictedZ = targetPos.z + velocityZ * 1.7D;
		double yawDelta = AngleMath.pitchDeltaToward(player.getYaw(), predictedX - camera.x, predictedZ - camera.z);
		double rawYaw = Math.abs(AngleMath.pitchDeltaToward(player.getYaw(),
				target.getX() - player.getX(), target.getZ() - player.getZ()));
		double aimY = MathHelper.clamp(camera.y, targetPos.y + 0.1D,
				targetPos.y + Math.max(0.1D, target.getHeight() - 0.1D));
		double horizontalDistance = Math.hypot(targetPos.x - camera.x, targetPos.z - camera.z);
		double pitchDelta = AngleMath.wrapDegrees(
				AngleMath.safePitchFromDelta(aimY - camera.y, horizontalDistance) - player.getPitch());
		Vec2f movement = ((InputAccessor) player.input).birowo$getMovementVector();
		for (int i = 0; i < steps; i++) {
			simpleAimSolver.updateNoise(yawDelta, rawYaw, pitchDelta, player.distanceTo(target),
					movement.x, horizontalSpeed.value(), verticalSpeed.value(),
					aimVertically.value(), strafeIncrease.value());
		}
		return simpleAimSolver.takeMouseDelta();
	}

	private RotationDelta computeAdaptiveAim(int steps, float tickProgress, ClientPlayerEntity player) {
		Vec3d camera = player.getCameraPosVec(tickProgress);
		Vec3d targetPos = target.getLerpedPos(tickProgress);
		Box box = target.getBoundingBox();
		Vec3d selfVelocity = player.getVelocity();
		Vec3d targetVelocity = new Vec3d(target.getX() - target.lastX,
				target.getY() - target.lastY, target.getZ() - target.lastZ);
		Vec2f movement = ((InputAccessor) player.input).birowo$getMovementVector();
		SmoothAimController.Frame frame = new SmoothAimController.Frame(
				camera.x, camera.y, camera.z, player.isOnGround(),
				targetPos.x, targetPos.z, box.minY, box.maxY,
				targetVelocity.x, targetVelocity.y, targetVelocity.z,
				selfVelocity.x, selfVelocity.y, selfVelocity.z,
				player.distanceTo(target), player.getYaw(), player.getPitch(), movement.x);
		double sensitivity = mouseSensitivityStep(clientOptionsSensitivity());
		for (int i = 0; i < steps; i++) {
			adaptiveAimSolver.updateAimFrame(frame, horizontalSpeed.value(), verticalSpeed.value(),
					aimVertically.value(), strafeIncrease.value(), sensitivity);
		}
		return adaptiveAimSolver.takePendingMouseDelta();
	}

	private double mouseSensitivityStep(double sensitivity) {
		double adjusted = sensitivity * 0.6D + 0.2D;
		return adjusted * adjusted * adjusted * 8.0D * 0.15D;
	}

	private double clientOptionsSensitivity() {
		return MinecraftClient.getInstance().options.getMouseSensitivity().getValue();
	}

	private void applyAimDelta(RotationDelta delta, ClientPlayerEntity player, MinecraftClient client) {
		if (delta.isZero()) {
			return;
		}
		float sensitivity = (float) mouseSensitivityStep(client.options.getMouseSensitivity().getValue());
		int yawSteps = mouseStepConverter.consumeTargetBudget(delta.yaw(), sensitivity);
		int pitchSteps = mouseStepConverter.consumeMaxBudget(delta.pitch(), sensitivity);
		if (yawSteps == 0 && pitchSteps == 0) {
			return;
		}
		float yawDelta = yawSteps * sensitivity;
		float pitch = MathHelper.clamp(player.getPitch() + pitchSteps * sensitivity, -90.0F, 90.0F);
		float pitchDelta = pitch - player.getPitch();
		player.setYaw(player.getYaw() + yawDelta);
		player.setPitch(pitch);
		player.lastYaw += yawDelta;
		player.lastPitch += pitchDelta;
	}

	private double yawDistance(ClientPlayerEntity player, Entity entity) {
		return Math.abs(AngleMath.pitchDeltaToward(player.getYaw(),
				entity.getX() - player.getX(), entity.getZ() - player.getZ()));
	}

	private boolean isMeleeWeapon(ClientPlayerEntity player) {
		var stack = player.getMainHandStack();
		return stack.isIn(ItemTags.SWORDS) || stack.isIn(ItemTags.AXES) || stack.isIn(ItemTags.SPEARS)
				|| stack.isOf(Items.TRIDENT) || stack.isOf(Items.MACE);
	}

	private void clearTarget() {
		target = null;
		lockTicksRemaining = 0;
		lastTargetPos = null;
		simpleAimSolver.resetCarry();
		adaptiveAimSolver.reset();
	}

	private void resetPrediction() {
		lastTargetPos = null;
		adaptiveAimSolver.reset();
	}

	private void resetAll() {
		clearTarget();
		simpleAimSolver.resetAll();
		assistTimer.reset();
		mouseStepConverter.resetBudgets();
		ticksSinceAcquire = 0;
		handCrosshairCooldownEndMs = 0L;
		activeMode = mode.value();
	}
}
