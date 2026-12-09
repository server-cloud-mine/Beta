package com.birowo.client.core.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GuiLayoutStoreTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	void restoresSavedPanelPositionsFromOlderLayoutVersions() throws Exception {
		Path file = temporaryDirectory.resolve("gui-layout.json");
		Files.writeString(file, """
				{
				  "version": 2,
				  "panels": {
				    "render": { "x": 241, "y": 73, "collapsed": true }
				  }
				}
				""");
		PanelState panel = new PanelState("render", 0, 0);

		assertFalse(new GuiLayoutStore(file).load(List.of(panel)));

		assertTrue(panel.placed());
		assertEquals(241, panel.restingX());
		assertEquals(73, panel.restingY());
		assertTrue(panel.collapsed());
	}

	@Test
	void savesAndRestoresPanelPositions() {
		Path file = temporaryDirectory.resolve("gui-layout.json");
		PanelState moved = new PanelState("combat", 0, 0);
		moved.moveTo(187, 94);
		moved.setCollapsed(true);
		moved.setVisible(true);
		PanelState hidden = new PanelState("render", 0, 0);

		new GuiLayoutStore(file).save(List.of(moved, hidden));

		PanelState restored = new PanelState("combat", 0, 0);
		PanelState restoredHidden = new PanelState("render", 0, 0);
		assertTrue(new GuiLayoutStore(file).load(List.of(restored, restoredHidden)));

		assertEquals(187, restored.restingX());
		assertEquals(94, restored.restingY());
		assertTrue(restored.collapsed());
		assertTrue(restored.visible());
		assertFalse(restoredHidden.visible());
	}
}
