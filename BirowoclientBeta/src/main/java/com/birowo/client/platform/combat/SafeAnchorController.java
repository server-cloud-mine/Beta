package com.birowo.client.platform.combat;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Tracks anchors placed by the local player for SafeAnchor.
 */
public final class SafeAnchorController {
	private static boolean enabled;
	private static boolean onlyOwn;
	private static boolean legitMode;
	private static World trackedWorld;
	private static BlockPos lastPlacedAnchor;
	private static final Set<BlockPos> OWN_ANCHORS = new HashSet<>();

	private SafeAnchorController() {
	}

	public static void configure(boolean enabled, boolean onlyOwn, boolean legitMode) {
		SafeAnchorController.enabled = enabled;
		SafeAnchorController.onlyOwn = onlyOwn;
		SafeAnchorController.legitMode = legitMode;
	}

	public static void onBlockInteraction(PlayerEntity player, Hand hand, BlockHitResult hit) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!enabled || player != client.player || client.world == null
				|| !player.getStackInHand(hand).isOf(Items.RESPAWN_ANCHOR)) {
			return;
		}

		syncWorld(client.world);
		BlockPos hitPos = hit.getBlockPos();
		BlockPos placePos = client.world.getBlockState(hitPos).isOf(Blocks.RESPAWN_ANCHOR)
				|| client.world.getBlockState(hitPos).isOf(Blocks.FIRE)
				|| client.world.getBlockState(hitPos).isReplaceable()
						? hitPos
						: hitPos.offset(hit.getSide());
		lastPlacedAnchor = placePos.toImmutable();
		OWN_ANCHORS.add(lastPlacedAnchor);
	}

	public static BlockPos lastPlacedAnchor() {
		return lastPlacedAnchor;
	}

	public static boolean isOwnAnchor(BlockPos pos) {
		return OWN_ANCHORS.contains(pos);
	}

	public static boolean onlyOwn() {
		return onlyOwn;
	}

	public static boolean legitMode() {
		return legitMode;
	}

	public static void remove(BlockPos pos) {
		OWN_ANCHORS.remove(pos);
		if (pos.equals(lastPlacedAnchor)) {
			lastPlacedAnchor = null;
		}
	}

	public static void reset(World world) {
		trackedWorld = world;
		lastPlacedAnchor = null;
		OWN_ANCHORS.clear();
	}

	public static void syncWorld(World world) {
		if (trackedWorld != world) {
			reset(world);
		}
	}
}
