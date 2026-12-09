package com.birowo.client.core.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.birowo.client.core.event.EventBus;
import com.birowo.client.core.feature.FeatureRegistry;

class ClientGuiHostTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	void closingTheGuiPersistsVisibleCategoriesAndPanelPositions() {
		Path file = temporaryDirectory.resolve("gui-layout.json");
		ClientGuiHost host = createHost(file);
		PanelState combat = panel(host, "combat");
		PanelState render = panel(host, "render");
		PanelState settings = panel(host, GuiPanelIds.SETTINGS);
		combat.moveTo(187, 94);
		combat.setVisible(true);
		render.moveTo(320, 94);
		render.setVisible(true);
		settings.moveTo(412, 126);

		host.onGuiClosed();

		ClientGuiHost reopened = createHost(file);
		assertTrue(panel(reopened, "combat").visible());
		assertTrue(panel(reopened, "render").visible());
		assertEquals(187, panel(reopened, "combat").restingX());
		assertEquals(94, panel(reopened, "combat").restingY());
		assertEquals(320, panel(reopened, "render").restingX());
		assertEquals(412, panel(reopened, GuiPanelIds.SETTINGS).restingX());
		assertEquals(126, panel(reopened, GuiPanelIds.SETTINGS).restingY());

		host.saveLayout();
		reopened.saveLayout();
	}

	private ClientGuiHost createHost(Path file) {
		GuiScreenLauncher launcher = new GuiScreenLauncher() {
			@Override
			public void open(GuiHost host) {
			}

			@Override
			public void close() {
			}
		};
		return new ClientGuiHost(new FeatureRegistry(new EventBus()), launcher, new GuiLayoutStore(file));
	}

	private PanelState panel(ClientGuiHost host, String id) {
		return host.panels().stream()
				.filter(panel -> panel.id().equals(id))
				.findFirst()
				.orElseThrow();
	}
}
