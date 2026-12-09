package com.birowo.client.features.combat;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttackRangeComponent;
import net.minecraft.component.type.BlocksAttacksComponent;
import net.minecraft.component.type.BlocksAttacksComponent.DamageReduction;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.MaceItem;
import net.minecraft.item.Items;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.ClientTickEndC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

/**
 * Packet-gated TriggerBot port with target delay, cooldown, retaliation and shield checks.
 */
public final class TriggerBotFeature extends Feature {
	private enum Targets {
		PLAYERS,
		PLAYERS_AND_MOBS,
		MOBS
	}

	private static TriggerBotFeature instance;

	private final ConfigValue<Targets> targets = setting(ConfigValues.ofEnum("targets", Targets.PLAYERS));
	private final ConfigValue<Boolean> requireMouseDown = setting(ConfigValues.ofBoolean("require_mouse_down", false));
	private final ConfigValue<Boolean> ignoreActivationClick = setting(ConfigValues.ofBoolean("ignore_activation_click", true));
	private final ConfigValue<Integer> extraDelayMin = setting(ConfigValues.ofInt("extra_delay_min", 0, -5, 10));
	private final ConfigValue<Integer> extraDelayMax = setting(ConfigValues.ofInt("extra_delay_max", 0, -5, 10));
	private final ConfigValue<Integer> mouseOverDelayMin = setting(ConfigValues.ofInt("mouse_over_delay_min", 0, 0, 200, 10));
	private final ConfigValue<Integer> mouseOverDelayMax = setting(ConfigValues.ofInt("mouse_over_delay_max", 0, 0, 200, 10));
	private final ConfigValue<Boolean> airCrits = setting(ConfigValues.ofBoolean("air_crits", false));
	private final ConfigValue<Boolean> checkShield = setting(ConfigValues.ofBoolean("check_shield", false));
	private final ConfigValue<Boolean> selectFirstHit = setting(ConfigValues.ofBoolean("select_first_hit", false));
	private final ConfigValue<Boolean> weaponsOnly = setting(ConfigValues.ofBoolean("weapons_only", false));

	private final TargetDelayTimer targetDelay = new TargetDelayTimer();
	private final RetaliationFilter retaliationFilter = new RetaliationFilter();
	private int tick;
	private int hurtTime;
	private int approvedTargetId = -1;
	private int lastSelectedSlot = -1;
	private int previousCooldown;
	private int lastAttackerId = -1;
	private int pendingInventoryTick = Integer.MIN_VALUE;
	private long approvedAttackTick = -1L;
	private long retaliationAt;
	private long activationClickTime;
	private float cooldownProgress;
	private float attackCooldownOffset;
	private boolean activationClickActive;
	private boolean attackKeyDown;
	private boolean passBlocked;
	private boolean attacking;
	private boolean maceSmashUsed;

	public TriggerBotFeature() {
		super("triggerbot", "TriggerBot", "Automatically attacks valid targets under the crosshair.", FeatureCategory.COMBAT);
		instance = this;
		targets.format(value -> switch (value) {
			case PLAYERS -> "Players";
			case PLAYERS_AND_MOBS -> "Players + Mobs";
			case MOBS -> "Mobs";
		});
	}

	@Override
	protected void onEnable() {
		reset();
	}

	@Override
	protected void onDisable() {
		reset();
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		ClientPlayerEntity player = client.player;
		if (player == null || client.world == null || client.interactionManager == null || client.options == null) {
			reset();
			return;
		}

		tick++;
		long now = System.currentTimeMillis();
		recordAttackerOnHurt(player, now);
		trackCooldownProgress(player);
		if (!MaceItem.shouldDealAdditionalDamage(player)) {
			maceSmashUsed = false;
		}
		if (activationClickActive && tick > activationClickTime) {
			activationClickActive = false;
		}

		boolean keyDown = client.options.attackKey.isPressed();
		if (attackKeyDown && !keyDown) {
			attackKeyDown = false;
			if (requireMouseDown.value()) {
				retaliationFilter.resetTarget();
			}
		} else if (!attackKeyDown && keyDown && client.currentScreen == null) {
			attackKeyDown = true;
		}
		if (!selectFirstHit.value()) {
			retaliationFilter.resetTarget();
		}

		if (!isAttackContextValid(client, true)) {
			targetDelay.reset();
			return;
		}
		LivingEntity target = getCrosshairEntity(client);
		if (target == null || !isValidTarget(client, target)) {
			targetDelay.reset();
			retaliationFilter.trackTargetLoss(now);
			return;
		}
		if (selectFirstHit.value() && !retaliationFilter.isTargetAllowed(target.getId(), now)) {
			return;
		}
		if (!targetDelay.hasDelayElapsed(target.getId(), now, this::rollMouseOverDelayMs)
				|| isPlayerBusy(client, player) || !isReadyToAttack(client, player, target)) {
			return;
		}

		approvedTargetId = target.getId();
		approvedAttackTick = tick;
		attacking = true;
		try {
			client.interactionManager.attackEntity(player, target);
			player.swingHand(Hand.MAIN_HAND);
		} finally {
			attacking = false;
			approvedTargetId = -1;
			approvedAttackTick = -1L;
		}
	}

	/**
	 * Intercepts outgoing packets and only allows the target approved for this client tick.
	 *
	 * @return whether the packet must be cancelled
	 */
	public static boolean onPacketSend(Packet<?> outgoing) {
		TriggerBotFeature feature = instance;
		if (feature == null || !feature.enabled() || CriticalsFeature.isResending()) {
			return false;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (outgoing instanceof ClientTickEndC2SPacket) {
			feature.passBlocked = false;
			feature.pendingInventoryTick = Integer.MIN_VALUE;
			return false;
		}
		if (outgoing instanceof ClickSlotC2SPacket || outgoing instanceof UpdateSelectedSlotC2SPacket
				|| outgoing instanceof PlayerActionC2SPacket action
						&& action.getAction() == PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND) {
			feature.pendingInventoryTick = feature.tick;
		}
		if (outgoing instanceof PlayerInteractBlockC2SPacket || outgoing instanceof PlayerInteractItemC2SPacket) {
			feature.passBlocked = true;
		} else if (outgoing instanceof PlayerActionC2SPacket action
				&& action.getAction() == PlayerActionC2SPacket.Action.RELEASE_USE_ITEM) {
			feature.passBlocked = true;
		}

		if (!(outgoing instanceof PlayerInteractEntityC2SPacket packet) || !CombatPacketUtils.isAttack(packet)) {
			return false;
		}
		int entityId = CombatPacketUtils.entityId(packet);
		ClientPlayerEntity player = client.player;
		boolean authorized = feature.attacking && player != null
				&& feature.approvedTargetId == entityId && feature.approvedAttackTick == feature.tick
				&& !feature.passBlocked && !player.isUsingItem()
				&& feature.isAttackContextValid(client, true)
				&& client.world != null && client.world.getEntityById(entityId) instanceof LivingEntity target
				&& feature.isValidTarget(client, target) && feature.isTargetInAttackRange(client, player)
				&& feature.isReadyToAttack(client, player, target);
		if (authorized) {
			if (player.getMainHandStack().getItem() instanceof MaceItem
					&& MaceItem.shouldDealAdditionalDamage(player)) {
				feature.maceSmashUsed = true;
			}
			feature.approvedTargetId = -1;
			return false;
		}
		return true;
	}

	public static boolean interceptManualAttack(LivingEntity target) {
		TriggerBotFeature feature = instance;
		if (feature == null || !feature.enabled() || feature.attacking || CriticalsFeature.isResending()) {
			return false;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (feature.requireMouseDown.value() && client.options != null
				&& client.options.attackKey.isPressed() && client.currentScreen == null
				&& target != null && feature.isValidTarget(client, target)) {
			feature.attackKeyDown = true;
			feature.activationClickActive = feature.ignoreActivationClick.value();
			feature.activationClickTime = feature.tick;
			if (!feature.ignoreActivationClick.value()) {
				feature.approvedTargetId = target.getId();
				feature.approvedAttackTick = feature.tick;
				feature.attacking = true;
				return false;
			}
			if (feature.targetDelay.hasDelayElapsed(target.getId(), System.currentTimeMillis(),
					feature::rollMouseOverDelayMs)
					&& !feature.isPlayerBusy(client, client.player)
					&& feature.isReadyToAttack(client, client.player, target)) {
				feature.approvedTargetId = target.getId();
				feature.approvedAttackTick = feature.tick;
				feature.attacking = true;
				return false;
			}
		}
		return true;
	}

	public static void afterManualAttack() {
		TriggerBotFeature feature = instance;
		if (feature != null && feature.attacking) {
			feature.attacking = false;
			feature.approvedTargetId = -1;
			feature.approvedAttackTick = -1L;
		}
	}

	private boolean isReadyToAttack(MinecraftClient client, ClientPlayerEntity player, LivingEntity target) {
		if (!isTargetInAttackRange(client, player)) {
			return false;
		}
		boolean maceSmash = canMaceSmash(player);
		return ( !airCrits.value() || maceSmash || isGroundedOrCritReady(player))
				&& (maceSmash || player.getAttackCooldownProgress(0.5F - attackCooldownOffset) >= 1.0F);
	}

	private boolean isTargetInAttackRange(MinecraftClient client, ClientPlayerEntity player) {
		if (client.attackCooldown > 0 || player.hasVehicle()) {
			return false;
		}
		ItemStack hand = player.getMainHandStack();
		if (player.isBelowMinimumAttackCharge(hand, 0)) {
			return false;
		}
		AttackRangeComponent attackRange = hand.get(DataComponentTypes.ATTACK_RANGE);
		HitResult hit = client.crosshairTarget;
		return attackRange == null || hit == null || attackRange.isWithinRange(player, hit.getPos());
	}

	private boolean canMaceSmash(ClientPlayerEntity player) {
		return !maceSmashUsed && MaceItem.shouldDealAdditionalDamage(player)
				&& player.getMainHandStack().getItem() instanceof MaceItem;
	}

	private boolean isGroundedOrCritReady(ClientPlayerEntity player) {
		boolean airborne = !player.isOnGround() && !player.isClimbing() && !player.isTouchingWater()
				&& !player.isInLava() && !player.hasVehicle() && !player.isGliding();
		return !airborne || player.fallDistance > 0.0F && !player.isSprinting()
				&& !player.hasBlindnessEffect() && player.getAttackCooldownProgress(0.5F) > 0.9F;
	}

	private boolean isPlayerBusy(MinecraftClient client, ClientPlayerEntity player) {
		int selected = player.getInventory().getSelectedSlot();
		if (selected != lastSelectedSlot) {
			lastSelectedSlot = selected;
			pendingInventoryTick = tick;
		}
		boolean inventoryActive = pendingInventoryTick != Integer.MIN_VALUE
				&& tick - pendingInventoryTick <= 1;
		return player.isUsingItem() || passBlocked || !client.isWindowFocused()
				|| client.currentScreen != null || client.getOverlay() != null
				|| player.currentScreenHandler != player.playerScreenHandler || inventoryActive
				|| client.interactionManager.isBreakingBlock();
	}

	private boolean isAttackContextValid(MinecraftClient client, boolean checkMouse) {
		if (client.currentScreen != null || client.getOverlay() != null || !client.isWindowFocused()
				|| client.player == null) {
			return false;
		}
		return !(checkMouse && requireMouseDown.value() && !attackKeyDown)
				&& (!weaponsOnly.value() || isMeleeWeapon(client.player.getMainHandStack()));
	}

	private boolean isValidTarget(MinecraftClient client, LivingEntity entity) {
		return entity != client.player && entity.isAlive() && entity != client.player.getVehicle()
				&& !(entity instanceof PlayerEntity player && player.isSpectator())
				&& matchesTargets(entity) && !shouldSkipShielded(client, entity);
	}

	private boolean matchesTargets(LivingEntity entity) {
		boolean player = entity instanceof PlayerEntity;
		if (targets.value() == Targets.PLAYERS && !player || targets.value() == Targets.MOBS && player) {
			return false;
		}
		return !(entity instanceof PlayerEntity other)
				|| !other.isTeammate(MinecraftClient.getInstance().player);
	}

	private boolean shouldSkipShielded(MinecraftClient client, LivingEntity entity) {
		return checkShield.value() && isBlockingTowardPlayer(client, entity);
	}

	private boolean canBreakShield(MinecraftClient client, LivingEntity entity) {
		if (WeaponStackChecks.canDisableShield(client.player.getMainHandStack())) {
			return true;
		}
		for (int slot = 0; slot < 9; slot++) {
			if (WeaponStackChecks.canDisableShield(client.player.getInventory().getStack(slot))) {
				return true;
			}
		}
		return false;
	}

	private boolean isBlockingTowardPlayer(MinecraftClient client, LivingEntity entity) {
		if (!(entity instanceof PlayerEntity) || !entity.isUsingItem()) {
			return false;
		}
		BlocksAttacksComponent block = entity.getActiveItem().get(DataComponentTypes.BLOCKS_ATTACKS);
		if (block == null || !TriggerBotMath.hasBlockDelayElapsed(entity.getItemUseTime(),
				TriggerBotMath.millisToTicks(getLatencyMillis(client)), block.getBlockDelayTicks())) {
			return false;
		}
		double blockingAngle = -1.0D;
		for (DamageReduction reduction : block.damageReductions()) {
			blockingAngle = Math.max(blockingAngle, reduction.horizontalBlockingAngle());
		}
		if (blockingAngle < 0.0D) {
			return false;
		}
		Vec3d direction = entity.getRotationVector(0.0F, entity.getHeadYaw());
		Vec3d self = client.player.getEntityPos();
		Vec3d target = entity.getEntityPos();
		boolean facing = TriggerBotMath.isAngleWithin(direction.x, direction.z,
				self.x - target.x, self.z - target.z, blockingAngle + 11.5D);
		return facing && !canBreakShield(client, entity);
	}

	private boolean isMeleeWeapon(ItemStack stack) {
		return WeaponStackChecks.isMeleeWeapon(stack);
	}

	private void recordAttackerOnHurt(ClientPlayerEntity player, long now) {
		int current = player.hurtTime;
		if (current > hurtTime) {
			DamageSource source = player.getRecentDamageSource();
			Entity attacker = source == null ? null : source.getAttacker();
			if (attacker != null && attacker != player) {
				retaliationFilter.recordAttacker(attacker.getId(), now);
				lastAttackerId = attacker.getId();
				retaliationAt = now;
			}
		}
		hurtTime = current;
	}

	private void trackCooldownProgress(ClientPlayerEntity player) {
		float current = player.getAttackCooldownProgress(0.0F);
		if (current < cooldownProgress) {
			attackCooldownOffset = rollCooldownOffset();
		}
		cooldownProgress = current;
	}

	private long rollMouseOverDelayMs() {
		return Math.round(TriggerBotMath.interpolateRange(mouseOverDelayMin.value(),
				mouseOverDelayMax.value(), ThreadLocalRandom.current().nextDouble()));
	}

	private float rollCooldownOffset() {
		return TriggerBotMath.interpolateRange(extraDelayMin.value(), extraDelayMax.value(),
				ThreadLocalRandom.current().nextDouble());
	}

	private LivingEntity getCrosshairEntity(MinecraftClient client) {
		return client.crosshairTarget instanceof EntityHitResult hit
				&& hit.getEntity() instanceof LivingEntity living ? living : null;
	}

	private int getLatencyMillis(MinecraftClient client) {
		if (client.getNetworkHandler() == null || client.player == null) {
			return 0;
		}
		var entry = client.getNetworkHandler().getPlayerListEntry(client.player.getUuid());
		return entry == null ? 0 : Math.max(0, entry.getLatency());
	}

	private void reset() {
		attackKeyDown = false;
		activationClickActive = false;
		activationClickTime = 0L;
		targetDelay.reset();
		retaliationFilter.resetAll();
		hurtTime = 0;
		cooldownProgress = 0.0F;
		attackCooldownOffset = rollCooldownOffset();
		maceSmashUsed = false;
		passBlocked = false;
		approvedTargetId = -1;
		approvedAttackTick = -1L;
		pendingInventoryTick = Integer.MIN_VALUE;
		lastSelectedSlot = MinecraftClient.getInstance().player == null ? -1
				: MinecraftClient.getInstance().player.getInventory().getSelectedSlot();
	}
}
