package com.birowo.client.features.misc;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.MinecraftClient;
import net.minecraft.component.type.AttributeModifierSlot;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.FastExpController;
import com.birowo.client.platform.rotation.ServerRotation;

/**
 * Speeds up manual experience-bottle use or automatically mends damaged Mending gear.
 */
public final class FastExpFeature extends Feature {
	private enum Mode {
		MANUAL,
		AUTOMATIC
	}

	private final ConfigValue<Mode> mode = setting(ConfigValues.ofEnum("mode", Mode.MANUAL));
	private final ConfigValue<Integer> minDelay = setting(ConfigValues.ofInt("delay_min", 30, 20, 500));
	private final ConfigValue<Integer> maxDelay = setting(ConfigValues.ofInt("delay_max", 50, 20, 500));
	private final ConfigValue<Boolean> rotateDown = setting(ConfigValues.ofBoolean("rotate_down", false));
	private final ConfigValue<Boolean> fromInventory = setting(ConfigValues.ofBoolean("from_inventory", true));
	private final ConfigValue<Boolean> swapBack = setting(ConfigValues.ofBoolean("swap_back", true));

	private long nextThrowAt;
	private int previousSlot = -1;
	private int swappedInventorySlot = -1;

	public FastExpFeature() {
		super("fastexp", "FastEXP", "Throws experience bottles at a configured interval.",
				FeatureCategory.MISC);
		mode.format(value -> value == Mode.MANUAL ? "Manual" : "Automatic");
		minDelay.format(value -> value + " ms");
		maxDelay.format(value -> value + " ms");
	}

	@Override
	protected void onEnable() {
		nextThrowAt = 0L;
	}

	@Override
	protected void onDisable() {
		FastExpController.setCancelVanillaUse(false);
		ServerRotation.clear();
		restorePreviousSlot();
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || client.interactionManager == null
				|| client.currentScreen != null || !client.isWindowFocused()) {
			FastExpController.setCancelVanillaUse(false);
			ServerRotation.clear();
			return;
		}

		if (mode.value() == Mode.MANUAL) {
			runManual(client);
		} else {
			runAutomatic(client);
		}
	}

	private void runManual(MinecraftClient client) {
		boolean holdingBottle = client.player.getMainHandStack().isOf(Items.EXPERIENCE_BOTTLE);
		boolean throwing = holdingBottle && client.options.useKey.isPressed();
		FastExpController.setCancelVanillaUse(holdingBottle);
		if (!throwing) {
			ServerRotation.clear();
			return;
		}

		if (rotateDown.value()) {
			ServerRotation.set(client.player.getYaw(), 90.0F);
		} else {
			ServerRotation.clear();
		}
		if (System.currentTimeMillis() < nextThrowAt) {
			return;
		}

		throwBottle(client);
		scheduleNextThrow();
	}

	private void runAutomatic(MinecraftClient client) {
		FastExpController.setCancelVanillaUse(false);
		if (!hasDamagedMendingGear(client)) {
			restorePreviousSlot();
			ServerRotation.clear();
			return;
		}

		if (!client.player.getMainHandStack().isOf(Items.EXPERIENCE_BOTTLE)) {
			if (previousSlot != -1) {
				restorePreviousSlot();
				return;
			}
			if (System.currentTimeMillis() < nextThrowAt || !switchToExpBottles(client)) {
				ServerRotation.clear();
				return;
			}
			scheduleNextThrow();
			return;
		}

		ServerRotation.set(client.player.getYaw(), 90.0F);
		if (System.currentTimeMillis() < nextThrowAt) {
			return;
		}
		throwBottle(client);
		scheduleNextThrow();
	}

	private boolean switchToExpBottles(MinecraftClient client) {
		int hotbarSlot = findHotbarBottle(client);
		if (hotbarSlot >= 0) {
			previousSlot = client.player.getInventory().getSelectedSlot();
			swappedInventorySlot = -1;
			client.player.getInventory().setSelectedSlot(hotbarSlot);
			return true;
		}
		if (!fromInventory.value()) {
			return false;
		}

		int inventorySlot = findInventoryBottle(client);
		if (inventorySlot < 0) {
			return false;
		}
		previousSlot = client.player.getInventory().getSelectedSlot();
		swappedInventorySlot = inventorySlot;
		client.interactionManager.clickSlot(client.player.currentScreenHandler.syncId, inventorySlot,
				previousSlot, SlotActionType.SWAP, client.player);
		return true;
	}

	private void restorePreviousSlot() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (previousSlot < 0 || client.player == null || client.interactionManager == null) {
			return;
		}

		if (swapBack.value()) {
			if (swappedInventorySlot >= 0) {
				client.interactionManager.clickSlot(client.player.currentScreenHandler.syncId,
						swappedInventorySlot, previousSlot, SlotActionType.SWAP, client.player);
			} else {
				client.player.getInventory().setSelectedSlot(previousSlot);
			}
		}
		previousSlot = -1;
		swappedInventorySlot = -1;
	}

	private void throwBottle(MinecraftClient client) {
		if (client.crosshairTarget instanceof BlockHitResult blockHit
				&& client.crosshairTarget.getType() == HitResult.Type.BLOCK) {
			client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, blockHit);
		}
		client.interactionManager.interactItem(client.player, Hand.MAIN_HAND);
	}

	private void scheduleNextThrow() {
		int minimum = Math.min(minDelay.value(), maxDelay.value());
		int maximum = Math.max(minDelay.value(), maxDelay.value());
		nextThrowAt = System.currentTimeMillis() + ThreadLocalRandom.current().nextLong(minimum, maximum + 1L);
	}

	private int findHotbarBottle(MinecraftClient client) {
		for (int slot = 0; slot < 9; slot++) {
			if (client.player.getInventory().getStack(slot).isOf(Items.EXPERIENCE_BOTTLE)) {
				return slot;
			}
		}
		return -1;
	}

	private int findInventoryBottle(MinecraftClient client) {
		for (int slot = 9; slot <= 35; slot++) {
			if (client.player.getInventory().getStack(slot).isOf(Items.EXPERIENCE_BOTTLE)) {
				return slot;
			}
		}
		return -1;
	}

	private boolean hasDamagedMendingGear(MinecraftClient client) {
		for (EquipmentSlot slot : AttributeModifierSlot.ARMOR) {
			if (needsMending(client.player.getEquippedStack(slot))) {
				return true;
			}
		}
		return needsMending(client.player.getOffHandStack());
	}

	private static boolean needsMending(ItemStack stack) {
		if (stack.isEmpty() || !stack.isDamaged()) {
			return false;
		}
		for (var enchantment : stack.getEnchantments().getEnchantmentEntries()) {
			RegistryEntry<Enchantment> entry = enchantment.getKey();
			if (entry.matchesKey(Enchantments.MENDING)) {
				return true;
			}
		}
		return false;
	}
}
