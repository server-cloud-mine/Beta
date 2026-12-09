package com.birowo.client.platform.combat;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReferenceArray;

import net.minecraft.item.ItemStack;

/**
 * Bridges inventory packet confirmations and the optional keyboard-input hook.
 */
public final class AutoInventoryTotemController {
	private static final int INVENTORY_SIZE = 46;
	private static final AtomicLongArray SLOT_REVISIONS = new AtomicLongArray(INVENTORY_SIZE);
	private static final AtomicReferenceArray<ItemStack> LAST_SERVER_STACKS =
			new AtomicReferenceArray<>(INVENTORY_SIZE);
	private static final AtomicLong FULL_SYNC_REVISION = new AtomicLong();
	private static volatile boolean freezeMovement;

	private AutoInventoryTotemController() {
	}

	public static void onSlotUpdate(int syncId, int handlerSlot, ItemStack stack) {
		int inventorySlot = syncId == -2
				? handlerSlot >= 0 && handlerSlot <= 40 ? handlerSlot : -1
				: inventorySlot(syncId, handlerSlot);
		if (inventorySlot < 0 || inventorySlot >= INVENTORY_SIZE || stack == null) {
			return;
		}
		LAST_SERVER_STACKS.set(inventorySlot, stack.copy());
		SLOT_REVISIONS.incrementAndGet(inventorySlot);
	}

	public static void onFullInventoryUpdate(int syncId) {
		if (syncId == 0) {
			FULL_SYNC_REVISION.incrementAndGet();
		}
	}

	public static void onPlayerInventoryUpdate(int inventorySlot, ItemStack stack) {
		onSlotUpdate(-2, inventorySlot, stack);
	}

	public static long slotRevision(int inventorySlot) {
		return inventorySlot < 0 || inventorySlot >= INVENTORY_SIZE
				? 0L : SLOT_REVISIONS.get(inventorySlot);
	}

	public static long fullSyncRevision() {
		return FULL_SYNC_REVISION.get();
	}

	public static ItemStack lastServerStack(int inventorySlot) {
		if (inventorySlot < 0 || inventorySlot >= INVENTORY_SIZE) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = LAST_SERVER_STACKS.get(inventorySlot);
		return stack == null ? ItemStack.EMPTY : stack.copy();
	}

	public static int inventorySlot(int syncId, int handlerSlot) {
		if (syncId != 0) {
			return -1;
		}
		if (handlerSlot >= 9 && handlerSlot <= 35) {
			return handlerSlot;
		}
		if (handlerSlot >= 36 && handlerSlot <= 44) {
			return handlerSlot - 36;
		}
		return handlerSlot == 45 ? 40 : -1;
	}

	public static void freezeMovement() {
		freezeMovement = true;
	}

	public static void clearMovementFreeze() {
		freezeMovement = false;
	}

	public static boolean shouldFreezeMovement() {
		return freezeMovement;
	}
}
