package com.birowo.client.features.combat;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.block.Blocks;
import net.minecraft.block.RespawnAnchorBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

/**
 * Places, charges, and detonates respawn anchors at the block under the crosshair.
 */
public final class AnchorMacroFeature extends Feature {
	private enum SwapMode {
		NONE,
		SWAP,
		SILENT
	}

	private final ConfigValue<Boolean> onlyOwnAnchors = setting(ConfigValues.ofBoolean("only_own_anchors", false));
	private final ConfigValue<Integer> minDelay = setting(ConfigValues.ofInt("delay_min", 30, 0, 200));
	private final ConfigValue<Integer> maxDelay = setting(ConfigValues.ofInt("delay_max", 50, 0, 200));
	private final ConfigValue<Boolean> place = setting(ConfigValues.ofBoolean("place", true));
	private final ConfigValue<SwapMode> placeSwap = setting(ConfigValues.ofEnum("place_swap", SwapMode.NONE));
	private final ConfigValue<Boolean> placeSwapBack = setting(ConfigValues.ofBoolean("place_swap_back", true));
	private final ConfigValue<Boolean> glowstone = setting(ConfigValues.ofBoolean("glowstone", true));
	private final ConfigValue<SwapMode> glowstoneSwap = setting(ConfigValues.ofEnum("glowstone_swap", SwapMode.NONE));
	private final ConfigValue<Boolean> glowstoneSwapBack = setting(ConfigValues.ofBoolean("glowstone_swap_back", true));
	private final ConfigValue<Boolean> onlyOnPlaceBind = setting(ConfigValues.ofBoolean("only_on_place_bind", false));
	private final ConfigValue<Boolean> explode = setting(ConfigValues.ofBoolean("explode", true));
	private final ConfigValue<SwapMode> explodeSwap = setting(ConfigValues.ofEnum("explode_swap", SwapMode.NONE));
	private final ConfigValue<Integer> explodeSlot = setting(ConfigValues.ofInt("explode_slot", 1, 1, 9));
	private final ConfigValue<Boolean> explodeSwapBack = setting(ConfigValues.ofBoolean("explode_swap_back", true));

	private final Set<BlockPos> ownAnchors = new HashSet<>();
	private final Set<BlockPos> bindPlacedAnchors = new HashSet<>();
	private boolean placeRequested;
	private int restoreSlot = -1;
	private long nextActionAt;

	public AnchorMacroFeature() {
		super("anchormacro", "AnchorMacro", "Automates anchor placement, charging, and detonation.",
				FeatureCategory.COMBAT);
		minDelay.format(value -> value + " ms");
		maxDelay.format(value -> value + " ms");
		explodeSlot.format(value -> "Slot " + value);
	}

	public void requestPlace() {
		if (enabled()) {
			placeRequested = true;
		}
	}

	@Override
	protected void onEnable() {
		ownAnchors.clear();
		bindPlacedAnchors.clear();
		placeRequested = false;
		restoreSlot = -1;
		nextActionAt = 0L;
	}

	@Override
	protected void onDisable() {
		restoreSlotIfNeeded();
		ownAnchors.clear();
		bindPlacedAnchors.clear();
		placeRequested = false;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || client.interactionManager == null
				|| client.currentScreen != null || !client.isWindowFocused() || client.player.isUsingItem()) {
			placeRequested = false;
			return;
		}

		restoreSlotIfNeeded();
		ownAnchors.removeIf(pos -> !client.world.getBlockState(pos).isOf(Blocks.RESPAWN_ANCHOR));
		bindPlacedAnchors.removeIf(pos -> !client.world.getBlockState(pos).isOf(Blocks.RESPAWN_ANCHOR));
		if (System.currentTimeMillis() < nextActionAt) {
			return;
		}
		scheduleNextAction();

		boolean acted;
		if (place.value()) {
			acted = tryPlace(client);
		} else {
			placeRequested = false;
			acted = false;
		}
		if (!acted) {
			acted = glowstone.value() && tryCharge(client);
		}
		if (!acted && explode.value()) {
			tryExplode(client);
		}
	}

	private boolean tryPlace(MinecraftClient client) {
		if (!placeRequested || !(client.crosshairTarget instanceof BlockHitResult hit)
				|| hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}

		placeRequested = false;
		BlockPos hitPos = hit.getBlockPos();
		boolean emptyAnchor = client.world.getBlockState(hitPos).isOf(Blocks.RESPAWN_ANCHOR)
				&& client.world.getBlockState(hitPos).get(RespawnAnchorBlock.CHARGES) == 0;
		Item requiredItem = emptyAnchor ? Items.GLOWSTONE : Items.RESPAWN_ANCHOR;
		boolean swapped = withItem(client, requiredItem, placeSwap.value(), placeSwapBack.value(),
				() -> client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit));
		if (!swapped) {
			return false;
		}

		if (!emptyAnchor) {
			BlockPos anchorPos = hitPos.offset(hit.getSide());
			ownAnchors.add(anchorPos);
			bindPlacedAnchors.add(anchorPos);
		}
		return true;
	}

	private boolean tryCharge(MinecraftClient client) {
		if (!(client.crosshairTarget instanceof BlockHitResult hit)
				|| hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		BlockPos pos = hit.getBlockPos();
		if (!client.world.getBlockState(pos).isOf(Blocks.RESPAWN_ANCHOR)
				|| client.world.getBlockState(pos).get(RespawnAnchorBlock.CHARGES) != 0
				|| onlyOwnAnchors.value() && !ownAnchors.contains(pos)
				|| onlyOnPlaceBind.value() && !bindPlacedAnchors.contains(pos)) {
			return false;
		}

		return withItem(client, Items.GLOWSTONE, glowstoneSwap.value(), glowstoneSwapBack.value(),
				() -> client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit));
	}

	private boolean tryExplode(MinecraftClient client) {
		if (!(client.crosshairTarget instanceof BlockHitResult hit)
				|| hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		BlockPos pos = hit.getBlockPos();
		if (!client.world.getBlockState(pos).isOf(Blocks.RESPAWN_ANCHOR)
				|| client.world.getBlockState(pos).get(RespawnAnchorBlock.CHARGES) == 0
				|| onlyOwnAnchors.value() && !ownAnchors.contains(pos)) {
			return false;
		}
		if (explodeSwap.value() == SwapMode.NONE
				&& client.player.getInventory().getSelectedSlot() != explodeSlot.value() - 1) {
			return false;
		}

		return withSlot(client, explodeSlot.value() - 1, explodeSwap.value(), explodeSwapBack.value(),
				() -> client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit));
	}

	private boolean withItem(MinecraftClient client, Item item, SwapMode mode, boolean swapBack,
			java.util.function.Supplier<ActionResult> action) {
		if (mode == SwapMode.NONE) {
			return client.player.getMainHandStack().isOf(item) && action.get().isAccepted();
		}

		int slot = findHotbarItem(client, item);
		return slot >= 0 && withSlot(client, slot, mode, swapBack, action);
	}

	private boolean withSlot(MinecraftClient client, int slot, SwapMode mode, boolean swapBack,
			java.util.function.Supplier<ActionResult> action) {
		int current = client.player.getInventory().getSelectedSlot();
		if (slot == current || mode == SwapMode.NONE) {
			return action.get().isAccepted();
		}

		if (mode == SwapMode.SWAP) {
			client.player.getInventory().setSelectedSlot(slot);
			try {
				return action.get().isAccepted();
			} finally {
				if (swapBack) {
					restoreSlot = current;
				}
			}
		}

		client.player.getInventory().setSelectedSlot(slot);
		client.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
		try {
			return action.get().isAccepted();
		} finally {
			client.player.getInventory().setSelectedSlot(current);
			client.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(current));
		}
	}

	private int findHotbarItem(MinecraftClient client, Item item) {
		for (int slot = 0; slot < 9; slot++) {
			if (client.player.getInventory().getStack(slot).isOf(item)) {
				return slot;
			}
		}
		return -1;
	}

	private void restoreSlotIfNeeded() {
		if (restoreSlot < 0) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != null) {
			client.player.getInventory().setSelectedSlot(restoreSlot);
		}
		restoreSlot = -1;
	}

	private void scheduleNextAction() {
		int minimum = Math.min(minDelay.value(), maxDelay.value());
		int maximum = Math.max(minDelay.value(), maxDelay.value());
		nextActionAt = System.currentTimeMillis()
				+ ThreadLocalRandom.current().nextLong(minimum, maximum + 1L);
	}
}
