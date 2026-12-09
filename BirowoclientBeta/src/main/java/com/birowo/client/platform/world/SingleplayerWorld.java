package com.birowo.client.platform.world;

import net.minecraft.client.MinecraftClient;

public final class SingleplayerWorld {
	private SingleplayerWorld() {
	}

	public static boolean isReady(MinecraftClient client) {
		return client.isInSingleplayer() && client.player != null && client.world != null;
	}
}
