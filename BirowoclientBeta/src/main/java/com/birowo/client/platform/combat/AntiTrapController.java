package com.birowo.client.platform.combat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EntityType;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.registry.Registries;

/**
 * Shares AntiTrap's packet policy with the network-handler mixin.
 */
public final class AntiTrapController {
	private static volatile boolean enabled;
	private static volatile boolean armorStands;
	private static volatile boolean minecarts;
	private static volatile boolean itemFrames;
	private static volatile boolean boats;
	private static volatile boolean endCrystals;
	private static volatile boolean cancelSpawnPackets;
	private static volatile boolean antiSign;
	private static volatile double range;

	private AntiTrapController() {
	}

	public static void configure(boolean enabled, boolean armorStands, boolean minecarts, boolean itemFrames,
			boolean boats, boolean endCrystals, boolean cancelSpawnPackets, boolean antiSign, double range) {
		AntiTrapController.enabled = enabled;
		AntiTrapController.armorStands = armorStands;
		AntiTrapController.minecarts = minecarts;
		AntiTrapController.itemFrames = itemFrames;
		AntiTrapController.boats = boats;
		AntiTrapController.endCrystals = endCrystals;
		AntiTrapController.cancelSpawnPackets = cancelSpawnPackets;
		AntiTrapController.antiSign = antiSign;
		AntiTrapController.range = Math.max(0.0D, range);
	}

	public static boolean cancelSpawn(EntitySpawnS2CPacket packet) {
		if (!enabled || !cancelSpawnPackets) {
			return false;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null) {
			return false;
		}

		EntityType<?> type = packet.getEntityType();
		String path = Registries.ENTITY_TYPE.getId(type).getPath();
		boolean selected = armorStands && path.equals("armor_stand")
				|| minecarts && path.contains("minecart")
				|| itemFrames && (path.equals("item_frame") || path.equals("glow_item_frame"))
				|| boats && (path.endsWith("_boat") || path.endsWith("_raft"))
				|| endCrystals && path.equals("end_crystal");
		if (!selected) {
			return false;
		}

		double dx = packet.getX() - client.player.getX();
		double dy = packet.getY() - client.player.getY();
		double dz = packet.getZ() - client.player.getZ();
		return dx * dx + dy * dy + dz * dz <= range * range;
	}

	public static boolean cancelSignEditor() {
		return enabled && antiSign;
	}
}
