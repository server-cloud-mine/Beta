package com.birowo.client.features.combat;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.AutoInventoryTotemController;

/**
 * Keeps a totem in the off-hand and optionally maintains a hotbar reserve.
 */
public final class AutoInventoryTotemFeature extends Feature {
	private final ConfigValue<Boolean> legitMode = setting(ConfigValues.ofBoolean("legit_mode", false));
	private final ConfigValue<Boolean> keepReserve = setting(ConfigValues.ofBoolean("keep_reserve", true));
	private final ConfigValue<Integer> totemSlot = setting(ConfigValues.ofInt("totem_slot", 9, 1, 9));
	private final ConfigValue<Boolean> humanize = setting(ConfigValues.ofBoolean("humanize", true));
	private final ConfigValue<Integer> minReaction = setting(ConfigValues.ofInt("min_reaction", 45, 20, 500));
	private final ConfigValue<Integer> maxReaction = setting(ConfigValues.ofInt("max_reaction", 300, 60, 900));
	private final ConfigValue<Integer> swapSpacing = setting(ConfigValues.ofInt("swap_spacing", 1, 0, 10));
	private final ConfigValue<Boolean> clicksOnlyWhenIdle = setting(ConfigValues.ofBoolean("clicks_only_when_idle", false));
	private final ConfigValue<Boolean> moveBypass = setting(ConfigValues.ofBoolean("move_bypass", true));
	private final ConfigValue<Boolean> closeAfterSwap = setting(ConfigValues.ofBoolean("close_after_swap", true));
	private final ConfigValue<Boolean> panicReequip = setting(ConfigValues.ofBoolean("panic_reequip", true));
	private final ConfigValue<Boolean> offhandViaHandSwap = setting(ConfigValues.ofBoolean("offhand_via_hand_swap", true));

	private boolean hadOffhandTotem;
	private boolean reequipPending;
	private double previousHealth;
	private long lastPopAt;
	private long reequipAt;
	private long nextActionAt;
	private long awaitingOffhandUntil;
	private int restoreSlot = -1;
	private int temporarySlot = -1;
	private int restoreSlotAtTick = -1;
	private int tickCount;
	private int legitReadyAtTick = -1;
	private int legitCloseAtTick = -1;
	private boolean legitScreenOpened;
	private PendingSwap pendingSwap;
	private boolean movementFreezePending;
	private int movementFreezeStartedAt;

	public AutoInventoryTotemFeature() {
		super("autoinventorytotem", "AutoInventoryTotem", "Automatically restores popped off-hand totems.",
				FeatureCategory.COMBAT);
		totemSlot.format(value -> "Slot " + value);
		minReaction.format(value -> value + " ms");
		maxReaction.format(value -> value + " ms");
		swapSpacing.format(value -> value + " ticks");
	}

	@Override
	protected void onEnable() {
		resetState();
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != null) {
			hadOffhandTotem = client.player.getInventory().getStack(40).isOf(Items.TOTEM_OF_UNDYING);
			previousHealth = totalHealth(client.player);
			if (!hadOffhandTotem) {
				reequipPending = true;
				reequipAt = System.currentTimeMillis();
			}
		}
	}

	@Override
	protected void onDisable() {
		restoreSelectedSlot(true);
		if (pendingSwap != null) {
			rollbackPendingSwap(MinecraftClient.getInstance());
		}
		AutoInventoryTotemController.clearMovementFreeze();
		MinecraftClient client = MinecraftClient.getInstance();
		if (legitScreenOpened && client.currentScreen instanceof InventoryScreen) {
			client.setScreen(null);
		}
		resetState();
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || client.interactionManager == null) {
			return;
		}
		tickCount++;
		restoreSelectedSlot();
		ClientPlayerEntity player = client.player;
		if (legitScreenOpened && !(client.currentScreen instanceof InventoryScreen)) {
			clearLegitScreenState();
		}
		if (client.currentScreen != null
				&& !(legitMode.value() && legitScreenOpened && client.currentScreen instanceof InventoryScreen)) {
			return;
		}
		if (legitScreenOpened && legitCloseAtTick >= 0 && tickCount >= legitCloseAtTick) {
			client.setScreen(null);
			clearLegitScreenState();
			return;
		}
		long now = System.currentTimeMillis();
		double health = totalHealth(player);
		boolean tookDamage = health + 0.01D < previousHealth;
		previousHealth = health;

		boolean hasOffhandTotem = player.getInventory().getStack(40).isOf(Items.TOTEM_OF_UNDYING);
		if (hadOffhandTotem && !hasOffhandTotem) {
			scheduleReequip(now, tookDamage);
		} else if (!hasOffhandTotem && reequipPending && tookDamage && panicReequip.value()) {
			reequipAt = now;
		}
		hadOffhandTotem = hasOffhandTotem;

		if (hasOffhandTotem) {
			reequipPending = false;
			awaitingOffhandUntil = 0L;
		}
		if (pendingSwap != null && resolvePendingSwap(client, now)) {
			return;
		}
		if (client.currentScreen != null || player.isDead() || player.isSpectator()
				|| player.isUsingItem()) {
			return;
		}
		if (now < nextActionAt) {
			return;
		}

		if (keepReserve.value() && !reserveHasTotem(client)) {
			if (legitMode.value() && !ensureLegitInventory(client)) {
				return;
			}
			if (!canPerformInventoryClick(client)) {
				return;
			}
			if (restockReserve(client)) {
				scheduleLegitScreenClose();
				return;
			}
		}
		if (!hasOffhandTotem && now < awaitingOffhandUntil) {
			return;
		}
		if (now >= awaitingOffhandUntil) {
			awaitingOffhandUntil = 0L;
		}
		if (hasOffhandTotem || !reequipPending || now < reequipAt) {
			return;
		}
		if (offhandViaHandSwap.value() && !legitMode.value() && findHotbarTotem(client) >= 0) {
			equipFromHotbar(client);
			nextActionAt = now + Math.max(100L, swapSpacing.value() * 50L);
			return;
		}
		if (legitMode.value() && !ensureLegitInventory(client)) {
			return;
		}
		if (!canPerformInventoryClick(client)) {
			return;
		}
		if (equipFromHotbar(client) || equipFromStorage(client)) {
			nextActionAt = now + Math.max(100L, swapSpacing.value() * 50L);
			scheduleLegitScreenClose();
		}
	}

	private void scheduleReequip(long now, boolean tookDamage) {
		boolean rapidRepeat = lastPopAt > 0L && now - lastPopAt < 600L;
		lastPopAt = now;
		reequipPending = true;
		if (panicReequip.value() && (rapidRepeat || tookDamage)) {
			reequipAt = now + 50L;
			return;
		}
		if (!humanize.value()) {
			reequipAt = now + 50L;
			return;
		}
		int minimum = Math.max(20, minReaction.value());
		int maximum = Math.max(minimum + 150, maxReaction.value());
		reequipAt = now + ThreadLocalRandom.current().nextLong(minimum, maximum + 1L);
	}

	private boolean equipFromHotbar(MinecraftClient client) {
		int slot = findHotbarTotem(client);
		if (slot < 0) {
			return false;
		}
		if (offhandViaHandSwap.value() && !legitMode.value()) {
			swapWithOffhand(client, slot);
			return true;
		}
		return clickSwap(client, handlerSlotForHotbar(slot), 40);
	}

	private boolean equipFromStorage(MinecraftClient client) {
		int slot = findStorageTotem(client);
		if (slot < 0) {
			return false;
		}
		if (keepReserve.value()) {
			return clickSwap(client, slot, totemSlot.value() - 1);
		}
		return clickSwap(client, slot, 40);
	}

	private boolean restockReserve(MinecraftClient client) {
		int storageSlot = findStorageTotem(client);
		if (storageSlot < 0) {
			return false;
		}
		return clickSwap(client, storageSlot, totemSlot.value() - 1);
	}

	private void swapWithOffhand(MinecraftClient client, int slot) {
		ClientPlayerEntity player = client.player;
		int currentSlot = player.getInventory().getSelectedSlot();
		if (currentSlot != slot) {
			player.getInventory().setSelectedSlot(slot);
			player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
			restoreSlot = currentSlot;
			temporarySlot = slot;
			restoreSlotAtTick = tickCount + 1;
		}
		player.networkHandler.sendPacket(new PlayerActionC2SPacket(
				PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ORIGIN, Direction.DOWN));
		awaitingOffhandUntil = System.currentTimeMillis() + 500L;
	}

	private boolean clickSwap(MinecraftClient client, int slot, int button) {
		if (slot < 0 || slot >= client.player.currentScreenHandler.slots.size()) {
			return false;
		}
		int syncId = client.player.currentScreenHandler.syncId;
		int source = AutoInventoryTotemController.inventorySlot(syncId, slot);
		int destination = button == 40 ? 40 : button;
		if (source < 0 || destination < 0 || destination >= 41) {
			return false;
		}
		PlayerEntity player = client.player;
		ItemStack sourceBefore = player.getInventory().getStack(source).copy();
		ItemStack destinationBefore = player.getInventory().getStack(destination).copy();
		long sourceRevision = AutoInventoryTotemController.slotRevision(source);
		long destinationRevision = AutoInventoryTotemController.slotRevision(destination);
		long fullRevision = AutoInventoryTotemController.fullSyncRevision();
		client.interactionManager.clickSlot(client.player.currentScreenHandler.syncId, slot, button,
				SlotActionType.SWAP, client.player);
		pendingSwap = new PendingSwap(System.currentTimeMillis(), source, destination, sourceBefore,
				destinationBefore, destinationBefore.copy(), sourceBefore.copy(), sourceRevision,
				destinationRevision, fullRevision);
		if (button == 40) {
			awaitingOffhandUntil = System.currentTimeMillis() + 500L;
		}
		if (closeAfterSwap.value()) {
			if (!legitMode.value()) {
				client.player.networkHandler.sendPacket(
						new CloseHandledScreenC2SPacket(client.player.currentScreenHandler.syncId));
			}
		}
		nextActionAt = System.currentTimeMillis() + Math.max(100L, swapSpacing.value() * 50L);
		scheduleLegitScreenClose();
		movementFreezePending = false;
		AutoInventoryTotemController.clearMovementFreeze();
		return true;
	}

	private boolean resolvePendingSwap(MinecraftClient client, long now) {
		PendingSwap pending = pendingSwap;
		long sourceRevision = AutoInventoryTotemController.slotRevision(pending.sourceSlot());
		long destinationRevision = AutoInventoryTotemController.slotRevision(pending.destinationSlot());
		long age = now - pending.sentAt();
		if (AutoInventoryTotemController.fullSyncRevision() > pending.fullSyncRevision()) {
			if (matchesExpected(client, pending)) {
				pendingSwap = null;
				return false;
			}
			pendingSwap = null;
			nextActionAt = Math.max(nextActionAt, now + 150L);
			return true;
		}

		boolean sourceUpdated = sourceRevision > pending.sourceRevision();
		boolean destinationUpdated = destinationRevision > pending.destinationRevision();
		boolean sourceConfirmed = sourceUpdated && ItemStack.areEqual(
				AutoInventoryTotemController.lastServerStack(pending.sourceSlot()), pending.expectedSource());
		boolean destinationConfirmed = destinationUpdated && ItemStack.areEqual(
				AutoInventoryTotemController.lastServerStack(pending.destinationSlot()),
				pending.expectedDestination());
		if (sourceConfirmed && destinationConfirmed) {
			pendingSwap = null;
			return false;
		}
		boolean rejected = sourceUpdated && !sourceConfirmed || destinationUpdated && !destinationConfirmed;
		if (rejected && age >= 60L || age >= 1200L) {
			rollbackPendingSwap(client);
			nextActionAt = Math.max(nextActionAt, now + 150L);
			return true;
		}
		return true;
	}

	private boolean matchesExpected(MinecraftClient client, PendingSwap pending) {
		return ItemStack.areEqual(client.player.getInventory().getStack(pending.sourceSlot()),
				pending.expectedSource())
				&& ItemStack.areEqual(client.player.getInventory().getStack(pending.destinationSlot()),
						pending.expectedDestination());
	}

	private void rollbackPendingSwap(MinecraftClient client) {
		PendingSwap pending = pendingSwap;
		if (pending == null || client.player == null) {
			pendingSwap = null;
			return;
		}
		long sourceRevision = AutoInventoryTotemController.slotRevision(pending.sourceSlot());
		long destinationRevision = AutoInventoryTotemController.slotRevision(pending.destinationSlot());
		ItemStack source = sourceRevision > pending.sourceRevision()
				? AutoInventoryTotemController.lastServerStack(pending.sourceSlot())
				: pending.originalSource();
		ItemStack destination = destinationRevision > pending.destinationRevision()
				? AutoInventoryTotemController.lastServerStack(pending.destinationSlot())
				: pending.originalDestination();
		client.player.getInventory().setStack(pending.sourceSlot(), source.copy());
		client.player.getInventory().setStack(pending.destinationSlot(), destination.copy());
		pendingSwap = null;
	}

	private boolean canPerformInventoryClick(MinecraftClient client) {
		if (legitMode.value()) {
			return legitScreenOpened && client.currentScreen instanceof InventoryScreen
					&& tickCount >= legitReadyAtTick;
		}
		boolean moving = hasMovementInput(client) || horizontalSpeedSquared(client) > 0.0004D;
		if (clicksOnlyWhenIdle.value()) {
			return !moving;
		}
		if (!moveBypass.value() || !moving && !movementFreezePending) {
			AutoInventoryTotemController.clearMovementFreeze();
			movementFreezePending = false;
			return true;
		}
		if (!movementFreezePending) {
			movementFreezePending = true;
			movementFreezeStartedAt = tickCount;
		}
		AutoInventoryTotemController.freezeMovement();
		boolean coastedToStop = client.player.isOnGround() && horizontalSpeedSquared(client) <= 0.0004D;
		if (coastedToStop && tickCount - movementFreezeStartedAt >= 4) {
			movementFreezePending = false;
			AutoInventoryTotemController.clearMovementFreeze();
			return true;
		}
		return false;
	}

	private boolean hasMovementInput(MinecraftClient client) {
		return client.options.forwardKey.isPressed() || client.options.backKey.isPressed()
				|| client.options.leftKey.isPressed() || client.options.rightKey.isPressed()
				|| client.options.jumpKey.isPressed() || client.options.sneakKey.isPressed()
				|| client.options.sprintKey.isPressed();
	}

	private double horizontalSpeedSquared(MinecraftClient client) {
		return client.player.getVelocity().x * client.player.getVelocity().x
				+ client.player.getVelocity().z * client.player.getVelocity().z;
	}

	private boolean reserveHasTotem(MinecraftClient client) {
		return client.player.getInventory().getStack(totemSlot.value() - 1).isOf(Items.TOTEM_OF_UNDYING);
	}

	private int findHotbarTotem(MinecraftClient client) {
		for (int slot = 0; slot < 9; slot++) {
			if (client.player.getInventory().getStack(slot).isOf(Items.TOTEM_OF_UNDYING)) {
				return slot;
			}
		}
		return -1;
	}

	private int findStorageTotem(MinecraftClient client) {
		for (int slot = 9; slot < 36; slot++) {
			if (client.player.getInventory().getStack(slot).isOf(Items.TOTEM_OF_UNDYING)) {
				return slot;
			}
		}
		return -1;
	}

	private int handlerSlotForHotbar(int inventorySlot) {
		return 36 + inventorySlot;
	}

	private boolean ensureLegitInventory(MinecraftClient client) {
		if (client.currentScreen instanceof InventoryScreen) {
			return legitScreenOpened && tickCount >= legitReadyAtTick;
		}
		if (client.currentScreen != null) {
			return false;
		}
		client.setScreen(new InventoryScreen(client.player));
		legitScreenOpened = true;
		legitReadyAtTick = tickCount + 1;
		return false;
	}

	private void scheduleLegitScreenClose() {
		if (legitMode.value() && legitScreenOpened && legitCloseAtTick < 0) {
			legitCloseAtTick = tickCount + 2;
		}
	}

	private void clearLegitScreenState() {
		legitScreenOpened = false;
		legitReadyAtTick = -1;
		legitCloseAtTick = -1;
	}

	private void restoreSelectedSlot() {
		restoreSelectedSlot(false);
	}

	private void restoreSelectedSlot(boolean force) {
		if (restoreSlot < 0 || !force && tickCount < restoreSlotAtTick) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != null && client.player.getInventory().getSelectedSlot() == temporarySlot) {
			client.player.getInventory().setSelectedSlot(restoreSlot);
			client.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(restoreSlot));
		}
		restoreSlot = -1;
		temporarySlot = -1;
		restoreSlotAtTick = -1;
	}

	private void resetState() {
		hadOffhandTotem = false;
		reequipPending = false;
		previousHealth = 0.0D;
		lastPopAt = 0L;
		reequipAt = 0L;
		nextActionAt = 0L;
		awaitingOffhandUntil = 0L;
		restoreSlot = -1;
		temporarySlot = -1;
		restoreSlotAtTick = -1;
		tickCount = 0;
		clearLegitScreenState();
		movementFreezePending = false;
		movementFreezeStartedAt = 0;
		pendingSwap = null;
		AutoInventoryTotemController.clearMovementFreeze();
	}

	private static double totalHealth(PlayerEntity player) {
		return player.getHealth() + player.getAbsorptionAmount();
	}

	private record PendingSwap(long sentAt, int sourceSlot, int destinationSlot, ItemStack originalSource,
			ItemStack originalDestination, ItemStack expectedSource, ItemStack expectedDestination,
			long sourceRevision, long destinationRevision, long fullSyncRevision) {
	}
}
