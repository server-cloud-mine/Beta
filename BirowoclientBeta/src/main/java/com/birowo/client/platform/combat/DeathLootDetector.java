package com.birowo.client.platform.combat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;

/**
 * Detects valuable nearby drops that indicate a recent player death.
 */
public final class DeathLootDetector {
	private DeathLootDetector() {
	}

	public static boolean isLootNearby(BlockPos pos) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return false;
		}

		int count = 0;
		for (Entity entity : client.world.getEntities()) {
			if (entity instanceof ItemEntity item && item.getY() >= pos.getY()
					&& isValuable(item.getStack().getItem())
					&& item.squaredDistanceTo(pos.toCenterPos()) <= 225.0D
					&& ++count > 3) {
				return true;
			}
		}
		return false;
	}

	private static boolean isValuable(Item item) {
		return item == Items.DIAMOND_HELMET || item == Items.DIAMOND_CHESTPLATE
				|| item == Items.DIAMOND_LEGGINGS || item == Items.DIAMOND_BOOTS
				|| item == Items.NETHERITE_HELMET || item == Items.NETHERITE_CHESTPLATE
				|| item == Items.NETHERITE_LEGGINGS || item == Items.NETHERITE_BOOTS
				|| item == Items.DIAMOND_PICKAXE || item == Items.NETHERITE_PICKAXE
				|| item == Items.DIAMOND_SWORD || item == Items.NETHERITE_SWORD
				|| item == Items.DIAMOND_AXE || item == Items.NETHERITE_AXE
				|| item == Items.TOTEM_OF_UNDYING || item == Items.GOLDEN_APPLE
				|| item == Items.ENCHANTED_GOLDEN_APPLE || item == Items.ENDER_PEARL
				|| item == Items.EXPERIENCE_BOTTLE || item == Items.END_CRYSTAL
				|| item == Items.RESPAWN_ANCHOR || item == Items.GLOWSTONE;
	}
}
