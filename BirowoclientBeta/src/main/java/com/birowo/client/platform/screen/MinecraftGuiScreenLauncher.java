package com.birowo.client.platform.screen;

import net.minecraft.client.MinecraftClient;

import com.birowo.client.core.gui.GuiHost;
import com.birowo.client.core.gui.GuiScreenLauncher;
import com.birowo.client.platform.keybind.KeyBindManager;

/**
 * Opens the interface on the screen of the game.
 *
 * <p>The launcher owns the screen that is currently open, so that the interface can be closed
 * again without the caller having to know how it was opened.
 */
public final class MinecraftGuiScreenLauncher implements GuiScreenLauncher {
	private final KeyBindManager keyBindManager;
	private ClickGuiScreen screen;

	public MinecraftGuiScreenLauncher(KeyBindManager keyBindManager) {
		this.keyBindManager = keyBindManager;
	}

	@Override
	public void open(GuiHost host) {
		MinecraftClient client = MinecraftClient.getInstance();

		// The key opens the interface and closes it again, rather than opening a second one on
		// top of the first.
		if (screen != null && client.currentScreen == screen) {
			screen.requestClose();
			return;
		}

		ClickGuiScreen opened = new ClickGuiScreen(client, host, keyBindManager);

		screen = opened;
		client.setScreen(opened);
	}

	@Override
	public void close() {
		MinecraftClient client = MinecraftClient.getInstance();

		if (screen != null && client.currentScreen == screen) {
			screen.requestClose();
		}
	}
}
