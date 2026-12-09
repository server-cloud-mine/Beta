package com.birowo.client.features.combat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.registry.tag.ItemTags;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

/**
 * Temporarily selects a hotbar axe before attacking a player who is actively shielding.
 */
public final class ShieldBreakerFeature extends Feature {
	private static ShieldBreakerFeature instance;

	private final ConfigValue<Boolean> requireAttackKey = setting(ConfigValues.ofBoolean("require_attack_key", true));
	private final ConfigValue<Boolean> requireWeapon = setting(ConfigValues.ofBoolean("require_weapon", true));
	private final ConfigValue<Boolean> swapBack = setting(ConfigValues.ofBoolean("swap_back", true));
	private int previousSlot = -1;
	private int selectedAxeSlot = -1;
	private long tick;
	private long restoreAtTick = -1L;

	public ShieldBreakerFeature() {
		super("shieldbreaker", "ShieldBreaker", "Selects an axe for an attack against a shielding player.", FeatureCategory.COMBAT);
		instance = this;
	}

	public static void beforeAttack(PlayerEntity player, Entity target) {
		ShieldBreakerFeature feature = instance;
		if (feature == null || !feature.enabled() || !(target instanceof LivingEntity living)
				|| !living.isAlive() || !living.isBlocking()) {
			return;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != player || !(player instanceof ClientPlayerEntity clientPlayer)
				|| client.world == null || client.interactionManager == null || client.options == null
				|| client.currentScreen != null || player.isUsingItem() || player.isSpectator()
				|| client.attackCooldown > 0 || player.hasVehicle()
				|| !(client.crosshairTarget instanceof EntityHitResult hit) || hit.getEntity() != target
				|| feature.requireAttackKey.value() && !client.options.attackKey.isPressed()
				|| feature.requireWeapon.value() && !canUseShieldBreakingWeapon(player.getMainHandStack())
				|| feature.previousSlot >= 0) {
			return;
		}
		int axeSlot = findShieldBreakingSlot(clientPlayer);
		if (axeSlot < 0 || axeSlot == clientPlayer.getInventory().getSelectedSlot()) {
			return;
		}

		feature.previousSlot = clientPlayer.getInventory().getSelectedSlot();
		feature.selectedAxeSlot = axeSlot;
		clientPlayer.getInventory().setSelectedSlot(axeSlot);
		clientPlayer.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(axeSlot));
	}

	public static void afterAttack(PlayerEntity player) {
		ShieldBreakerFeature feature = instance;
		if (feature == null || feature.previousSlot < 0) {
			return;
		}
		if (feature.swapBack.value() && MinecraftClient.getInstance().player == player) {
			feature.restoreAtTick = feature.tick + 2L;
		} else {
			feature.clearSwap();
		}
	}

	@Override
	public void onTick() {
		tick++;
		MinecraftClient client = MinecraftClient.getInstance();
		if (previousSlot < 0 || restoreAtTick < 0L || tick < restoreAtTick) {
			return;
		}
		if (client.player != null && client.player.getInventory().getSelectedSlot() == selectedAxeSlot) {
			client.player.getInventory().setSelectedSlot(previousSlot);
			client.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(previousSlot));
		}
		clearSwap();
	}

	@Override
	protected void onDisable() {
		PlayerEntity player = MinecraftClient.getInstance().player;
		if (player != null && previousSlot >= 0) {
			player.getInventory().setSelectedSlot(previousSlot);
			if (player instanceof ClientPlayerEntity clientPlayer) {
				clientPlayer.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(previousSlot));
			}
		}
		clearSwap();
	}

	private static int findShieldBreakingSlot(ClientPlayerEntity player) {
		for (int slot = 0; slot < 9; slot++) {
			ItemStack stack = player.getInventory().getStack(slot);
			if (WeaponStackChecks.canDisableShield(stack)) {
				return slot;
			}
		}
		return -1;
	}

	private static boolean canUseShieldBreakingWeapon(ItemStack stack) {
		return stack.isIn(ItemTags.SWORDS) || stack.isIn(ItemTags.AXES)
				|| stack.isOf(net.minecraft.item.Items.MACE)
				|| WeaponStackChecks.canDisableShield(stack);
	}

	private void clearSwap() {
		previousSlot = -1;
		selectedAxeSlot = -1;
		restoreAtTick = -1L;
	}
}
