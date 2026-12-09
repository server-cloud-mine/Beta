package com.birowo.client.features.combat;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;

import net.minecraft.client.MinecraftClient;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.rotation.ServerRotation;

/**
 * Selects an enchanted mace for falling attacks and supports axe shield stun-slams.
 */
public final class AutoMaceFeature extends Feature {
	private enum StunMode {
		CHANCE,
		HOLD_KEY
	}

	private static AutoMaceFeature activeFeature;

	private final ConfigValue<Double> horizontalTargetDistance = setting(
			ConfigValues.ofDouble("horizontal_target_distance", 3.0D, 0.5D, 6.0D, 0.1D));
	private final ConfigValue<Double> minimumFallDistance = setting(
			ConfigValues.ofDouble("minimum_fall_distance", 2.0D, 0.0D, 20.0D, 0.1D));
	private final ConfigValue<Boolean> trigger = setting(ConfigValues.ofBoolean("trigger", false));
	private final ConfigValue<Boolean> silentAim = setting(ConfigValues.ofBoolean("silent_aim", false));
	private final ConfigValue<Double> maximumYaw = setting(ConfigValues.ofDouble("maximum_yaw", 60.0D, 0.0D, 180.0D, 1.0D));
	private final ConfigValue<Boolean> breachCheck = setting(ConfigValues.ofBoolean("breach_check", true));
	private final ConfigValue<Boolean> swapBack = setting(ConfigValues.ofBoolean("swap_back", true));
	private final ConfigValue<Integer> swapBackDelay = setting(ConfigValues.ofInt("swap_back_delay", 200, 0, 2000));
	private final ConfigValue<Boolean> stunSlam = setting(ConfigValues.ofBoolean("stun_slam", false));
	private final ConfigValue<StunMode> stunMode = setting(ConfigValues.ofEnum("stun_mode", StunMode.CHANCE));
	private final ConfigValue<Double> stunChance = setting(ConfigValues.ofDouble("stun_chance", 50.0D, 0.0D, 100.0D, 1.0D));
	private final ConfigValue<Boolean> scaleChanceWithFall = setting(
			ConfigValues.ofBoolean("scale_chance_with_fall", false));
	private final ConfigValue<Double> stunMinimumFallDistance = setting(
			ConfigValues.ofDouble("stun_minimum_fall_distance", 3.0D, 0.0D, 20.0D, 0.1D));
	private final ConfigValue<Integer> axeHoldDelay = setting(ConfigValues.ofInt("axe_hold_delay", 0, 0, 20));
	private final ConfigValue<Boolean> takeoffElytra = setting(ConfigValues.ofBoolean("takeoff_elytra", false));
	private final ConfigValue<Boolean> expandHitbox = setting(ConfigValues.ofBoolean("expand_hitbox", false));
	private final ConfigValue<Double> hitboxExpansion = setting(
			ConfigValues.ofDouble("hitbox_expansion", 1.0D, 0.0D, 5.0D, 0.1D));

	private long nextAttackAt;
	private long nextStunSlamAt;
	private long pendingAxeAttackAt;
	private long swapBackAt;
	private int previousSlot = -1;
	private int pendingMaceSlot = -1;
	private PlayerEntity pendingAxeTarget;
	private PlayerEntity pendingMaceTarget;
	private boolean clearRotationNextTick;
	private final BooleanSupplier stunKeyDown;

	public AutoMaceFeature(BooleanSupplier stunKeyDown) {
		super("automace", "AutoMace", "Selects an enchanted mace for falling attacks and shield stun-slams.",
				FeatureCategory.COMBAT);
		this.stunKeyDown = stunKeyDown;
		horizontalTargetDistance.format(value -> String.format("%.1f blocks", value));
		minimumFallDistance.format(value -> String.format("%.1f blocks", value));
		maximumYaw.format(value -> String.format("%.0f°", value));
		stunChance.format(value -> String.format("%.0f%%", value));
		stunMinimumFallDistance.format(value -> String.format("%.1f blocks", value));
		axeHoldDelay.format(value -> value + " ticks");
		swapBackDelay.format(value -> value + " ms");
		hitboxExpansion.format(value -> String.format("%.1f blocks", value));
		stunMode.format(value -> value == StunMode.CHANCE ? "Chance" : "Hold Key");
	}

	@Override
	protected void onEnable() {
		activeFeature = this;
		nextAttackAt = 0L;
		nextStunSlamAt = 0L;
		pendingAxeAttackAt = 0L;
		swapBackAt = 0L;
		previousSlot = -1;
		pendingMaceSlot = -1;
		pendingAxeTarget = null;
		pendingMaceTarget = null;
		clearRotationNextTick = false;
	}

	@Override
	protected void onDisable() {
		if (activeFeature == this) {
			activeFeature = null;
		}
		cancelPendingStunSlam(MinecraftClient.getInstance());
		restorePreviousSlot();
		ServerRotation.clear();
		clearRotationNextTick = false;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (clearRotationNextTick) {
			ServerRotation.clear();
			clearRotationNextTick = false;
		}
		if (client.player == null || client.world == null || client.interactionManager == null) {
			cancelPendingStunSlam(client);
			return;
		}
		if (client.currentScreen != null || client.player.isUsingItem()) {
			cancelPendingStunSlam(client);
			return;
		}

		if (pendingMaceTarget != null) {
			processPendingMaceAttack(client);
			return;
		}

		if (pendingAxeTarget != null) {
			processPendingStunSlam(client);
			return;
		}

		if (previousSlot >= 0 && swapBackAt > 0L && System.currentTimeMillis() >= swapBackAt) {
			restorePreviousSlot();
		}

		PlayerEntity target = findTarget(client);
		if (target == null) {
			return;
		}
		boolean crosshairPlayer = client.crosshairTarget instanceof EntityHitResult hit
				&& hit.getEntity() instanceof PlayerEntity;
		if (trigger.value() && silentAim.value() && !crosshairPlayer) {
			aimAt(client, target);
		}

		if (client.player.fallDistance <= minimumFallDistance.value()) {
			return;
		}
		if (takeoffElytra.value() && swapElytraForChestplate(client, target)) {
			return;
		}

		int maceSlot = findBestMaceSlot(client);
		if (maceSlot < 0) {
			return;
		}

		boolean attacking = trigger.value() || client.options.attackKey.isPressed();
		if (!attacking) {
			return;
		}

		long now = System.currentTimeMillis();
		if (stunSlam.value() && target.isBlocking() && now >= nextAttackAt && now >= nextStunSlamAt
				&& shouldStunSlam(client.player)) {
			int axeSlot = findAxeSlot(client);
			if (axeSlot >= 0 && client.player.fallDistance >= Math.max(minimumFallDistance.value(),
					stunMinimumFallDistance.value())) {
				startStunSlam(client, target, axeSlot, maceSlot);
				return;
			}
		}

		selectSlot(client, maceSlot);
		if (trigger.value() && now >= nextAttackAt) {
			attack(client, target);
		} else if (!trigger.value() && swapBack.value() && previousSlot >= 0
				&& client.options.attackKey.isPressed() && swapBackAt == 0L) {
			swapBackAt = System.currentTimeMillis() + swapBackDelay.value();
		}
	}

	private void startStunSlam(MinecraftClient client, PlayerEntity target, int axeSlot, int maceSlot) {
		selectSlot(client, axeSlot);
		if (axeHoldDelay.value() <= 0) {
			attackStunAxe(client, target);
			selectSlot(client, maceSlot);
			pendingMaceTarget = target;
			pendingMaceSlot = maceSlot;
			return;
		}
		pendingAxeTarget = target;
		pendingMaceSlot = maceSlot;
		pendingAxeAttackAt = System.currentTimeMillis() + axeHoldDelay.value() * 50L;
	}

	private void processPendingStunSlam(MinecraftClient client) {
		PlayerEntity target = pendingAxeTarget;
		if (!stunSlam.value() || target == null || !target.isAlive() || client.player.distanceTo(target) > 6.0F) {
			cancelPendingStunSlam(client);
			return;
		}
		if (silentAim.value()) {
			aimAt(client, target);
		}
		if (System.currentTimeMillis() < pendingAxeAttackAt) {
			return;
		}
		attackStunAxe(client, target);
		if (pendingMaceSlot >= 0) {
			selectSlot(client, pendingMaceSlot);
		}
		pendingMaceTarget = target;
		pendingAxeTarget = null;
	}

	private void processPendingMaceAttack(MinecraftClient client) {
		PlayerEntity target = pendingMaceTarget;
		if (!stunSlam.value() || target == null || !target.isAlive()
				|| client.player.distanceTo(target) > 6.0F || pendingMaceSlot < 0) {
			cancelPendingStunSlam(client);
			return;
		}
		if (silentAim.value()) {
			aimAt(client, target);
		}
		selectSlot(client, pendingMaceSlot);
		attack(client, target);
		pendingMaceTarget = null;
		pendingMaceSlot = -1;
	}

	private void attackStunAxe(MinecraftClient client, PlayerEntity target) {
		client.interactionManager.attackEntity(client.player, target);
		client.player.swingHand(Hand.MAIN_HAND);
		nextStunSlamAt = System.currentTimeMillis() + 800L;
	}

	private void cancelPendingStunSlam(MinecraftClient client) {
		if (pendingAxeTarget == null && pendingMaceTarget == null) {
			return;
		}
		int returnSlot = swapBack.value() && previousSlot >= 0 ? previousSlot : pendingMaceSlot;
		if (client.player != null && returnSlot >= 0) {
			client.player.getInventory().setSelectedSlot(returnSlot);
		}
		pendingAxeTarget = null;
		pendingMaceTarget = null;
		pendingMaceSlot = -1;
		pendingAxeAttackAt = 0L;
		previousSlot = -1;
		swapBackAt = 0L;
	}

	private PlayerEntity findTarget(MinecraftClient client) {
		PlayerEntity candidate;
		if (client.crosshairTarget instanceof EntityHitResult hit
				&& hit.getEntity() instanceof PlayerEntity player && player != client.player
				&& player.isAlive()) {
			candidate = player;
		} else if (silentAim.value()) {
			candidate = client.world.getPlayers().stream()
					.filter(player -> player != client.player && player.isAlive() && client.player.canSee(player))
					.filter(player -> client.player.distanceTo(player) <= 3.0D)
					.filter(player -> horizontalDistanceSquared(client.player, player)
							<= horizontalTargetDistance.value() * horizontalTargetDistance.value())
					.filter(player -> Math.abs(MathHelper.wrapDegrees(yawTo(client.player.getEyePos(),
							player.getEyePos()) - client.player.getYaw())) <= maximumYaw.value())
					.min((first, second) -> Double.compare(client.player.squaredDistanceTo(first),
							client.player.squaredDistanceTo(second)))
					.orElse(null);
		} else {
			return null;
		}
		if (candidate == null) {
			return null;
		}
		if (candidate == client.player || !candidate.isAlive() || !client.player.canSee(candidate)
				|| client.player.distanceTo(candidate) > 3.0D
				|| horizontalDistanceSquared(client.player, candidate)
						> horizontalTargetDistance.value() * horizontalTargetDistance.value()
				|| Math.abs(MathHelper.wrapDegrees(yawTo(client.player.getEyePos(),
						candidate.getEyePos()) - client.player.getYaw())) > maximumYaw.value()) {
			return null;
		}
		return candidate;
	}

	private void aimAt(MinecraftClient client, PlayerEntity target) {
		Vec3d eye = client.player.getEyePos();
		Vec3d targetEye = target.getEyePos();
		double dx = targetEye.x - eye.x;
		double dy = targetEye.y - eye.y;
		double dz = targetEye.z - eye.z;
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		ServerRotation.set(yaw, MathHelper.clamp(pitch, -89.9F, 89.9F));
		clearRotationNextTick = true;
	}

	private boolean shouldStunSlam(PlayerEntity player) {
		if (stunMode.value() == StunMode.HOLD_KEY) {
			return stunKeyDown.getAsBoolean();
		}
		double chance = stunChance.value();
		if (scaleChanceWithFall.value()) {
			double scale = MathHelper.clamp((player.fallDistance
					- Math.max(minimumFallDistance.value(), stunMinimumFallDistance.value())) / 10.0D, 0.0D, 1.0D);
			chance *= scale;
		}
		return ThreadLocalRandom.current().nextDouble(100.0D) < chance;
	}

	private boolean swapElytraForChestplate(MinecraftClient client, PlayerEntity target) {
		if (!client.player.isGliding() || !client.player.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA)
				|| client.player.distanceTo(target) > (target.isBlocking() ? 8.0D : 6.0D)) {
			return false;
		}
		return equipChestplate(client, Items.NETHERITE_CHESTPLATE)
				|| equipChestplate(client, Items.DIAMOND_CHESTPLATE);
	}

	private boolean equipChestplate(MinecraftClient client, net.minecraft.item.Item item) {
		int hotbarSlot = findHotbarItem(client, item);
		if (hotbarSlot >= 0) {
			selectSlot(client, hotbarSlot);
			client.interactionManager.interactItem(client.player, Hand.MAIN_HAND);
			return true;
		}
		if (!client.player.currentScreenHandler.getCursorStack().isEmpty()) {
			return false;
		}
		for (int slot = 9; slot <= 35; slot++) {
			if (!client.player.getInventory().getStack(slot).isOf(item)) {
				continue;
			}
			int syncId = client.player.currentScreenHandler.syncId;
			client.interactionManager.clickSlot(syncId, slot, 0, SlotActionType.PICKUP, client.player);
			client.interactionManager.clickSlot(syncId, 6, 0, SlotActionType.PICKUP, client.player);
			client.interactionManager.clickSlot(syncId, slot, 0, SlotActionType.PICKUP, client.player);
			return true;
		}
		return false;
	}

	private int findBestMaceSlot(MinecraftClient client) {
		int bestSlot = -1;
		int bestLevel = -1;
		for (int slot = 0; slot < 9; slot++) {
			ItemStack stack = client.player.getInventory().getStack(slot);
			if (!stack.isOf(Items.MACE)) {
				continue;
			}
			int enchantmentLevel = client.player.fallDistance <= 7.0F && breachCheck.value()
					? enchantmentLevel(stack, Enchantments.BREACH)
					: enchantmentLevel(stack, Enchantments.DENSITY);
			if (enchantmentLevel > bestLevel) {
				bestLevel = enchantmentLevel;
				bestSlot = slot;
			}
		}
		return bestSlot;
	}

	private int findAxeSlot(MinecraftClient client) {
		for (int slot = 0; slot < 9; slot++) {
			if (client.player.getInventory().getStack(slot).getItem() instanceof AxeItem) {
				return slot;
			}
		}
		return -1;
	}

	private int findHotbarItem(MinecraftClient client, net.minecraft.item.Item item) {
		for (int slot = 0; slot < 9; slot++) {
			if (client.player.getInventory().getStack(slot).isOf(item)) {
				return slot;
			}
		}
		return -1;
	}

	private static int enchantmentLevel(ItemStack stack, RegistryKey<Enchantment> key) {
		for (var enchantment : stack.getEnchantments().getEnchantmentEntries()) {
			RegistryEntry<Enchantment> entry = enchantment.getKey();
			if (entry.matchesKey(key)) {
				return enchantment.getIntValue();
			}
		}
		return 0;
	}

	private void selectSlot(MinecraftClient client, int slot) {
		if (client.player.getInventory().getSelectedSlot() == slot) {
			return;
		}
		if (swapBack.value() && previousSlot < 0) {
			previousSlot = client.player.getInventory().getSelectedSlot();
		}
		client.player.getInventory().setSelectedSlot(slot);
		swapBackAt = 0L;
	}

	private void restorePreviousSlot() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (previousSlot < 0) {
			return;
		}
		if (client.player != null) {
			client.player.getInventory().setSelectedSlot(previousSlot);
		}
		previousSlot = -1;
		swapBackAt = 0L;
	}

	private void attack(MinecraftClient client, PlayerEntity target) {
		client.interactionManager.attackEntity(client.player, target);
		client.player.swingHand(Hand.MAIN_HAND);
		nextAttackAt = System.currentTimeMillis() + 800L;
		swapBackAt = swapBack.value() ? System.currentTimeMillis() + swapBackDelay.value() : 0L;
	}

	private static float yawTo(Vec3d from, Vec3d to) {
		return (float) Math.toDegrees(Math.atan2(-(to.x - from.x), to.z - from.z));
	}

	private static double horizontalDistanceSquared(PlayerEntity first, PlayerEntity second) {
		double x = first.getX() - second.getX();
		double z = first.getZ() - second.getZ();
		return x * x + z * z;
	}

	public static Box expandTargetHitbox(Entity entity, Box box) {
		AutoMaceFeature feature = activeFeature;
		MinecraftClient client = MinecraftClient.getInstance();
		if (feature == null || !feature.expandHitbox.value() || !(entity instanceof PlayerEntity target)
				|| client.player == null || client.world == null
				|| client.player.fallDistance <= feature.minimumFallDistance.value()) {
			return box;
		}
		PlayerEntity closest = client.world.getPlayers().stream()
				.filter(player -> player != client.player && player.isAlive())
				.min((first, second) -> Double.compare(horizontalDistanceSquared(client.player, first),
						horizontalDistanceSquared(client.player, second)))
				.orElse(null);
		double maximumDistance = feature.horizontalTargetDistance.value();
		if (target != closest || horizontalDistanceSquared(client.player, target) > maximumDistance * maximumDistance) {
			return box;
		}
		return box.expand(feature.hitboxExpansion.value() / 5.0D);
	}
}
