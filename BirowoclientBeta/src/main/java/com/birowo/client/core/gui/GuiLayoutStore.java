package com.birowo.client.core.gui;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.birowo.client.core.feature.FeatureCategory;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

/**
 * Reads and writes the layout of the interface.
 *
 * <p>Panel positions are stored apart from the feature settings because they belong to the
 * interface rather than to any feature. Entries the current build does not know about are kept
 * verbatim, so a panel that is added and later removed does not cost the user the rest of their
 * layout.
 */
public final class GuiLayoutStore {
	private static final Logger LOGGER = LoggerFactory.getLogger("BirowoClient/GuiLayoutStore");

	private static final String PANELS_KEY = "panels";
	private static final String X_KEY = "x";
	private static final String Y_KEY = "y";
	private static final String COLLAPSED_KEY = "collapsed";
	private static final String VISIBLE_KEY = "visible";
	private static final String VERSION_KEY = "version";

	/**
	 * The version of the layout file.
	 *
	 * <p>The version is raised whenever the default layout changes shape, because positions that
	 * were chosen for the old layout would put the panels on top of each other.
	 */
	private static final int VERSION = 3;

	private final Path file;
	private final Gson gson = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();

	/**
	 * @param file the file to read from and write to
	 */
	public GuiLayoutStore(Path file) {
		this.file = file;
	}

	/**
	 * Restores the position, collapsed state, and visibility of every given panel.
	 *
	 * @param panels the panels to restore
	 * @return whether saved category visibility was found
	 */
	public boolean load(Collection<PanelState> panels) {
		JsonObject root = read();

		if (root == null) {
			return false;
		}

		JsonElement panelsElement = root.get(PANELS_KEY);

		if (panelsElement == null || !panelsElement.isJsonObject()) {
			return false;
		}

		JsonObject stored = panelsElement.getAsJsonObject();
		boolean visibilityLoaded = false;

		// The panel coordinates have stayed compatible across layout versions. Keep reading them
		// when the GUI changes so a version bump never silently resets a user's positions.
		for (PanelState panel : panels) {
			JsonElement entry = stored.get(panel.id());

			if (entry == null || !entry.isJsonObject()) {
				continue;
			}

			JsonObject node = entry.getAsJsonObject();
			JsonElement x = node.get(X_KEY);
			JsonElement y = node.get(Y_KEY);
			JsonElement collapsed = node.get(COLLAPSED_KEY);
			JsonElement visible = node.get(VISIBLE_KEY);

			if (x != null && x.isJsonPrimitive() && x.getAsJsonPrimitive().isNumber()
					&& y != null && y.isJsonPrimitive() && y.getAsJsonPrimitive().isNumber()) {
				panel.snapTo(x.getAsInt(), y.getAsInt());
			}

			if (collapsed != null && collapsed.isJsonPrimitive() && collapsed.getAsJsonPrimitive().isBoolean()) {
				panel.setCollapsed(collapsed.getAsBoolean());
			}

			if (visible != null && visible.isJsonPrimitive() && visible.getAsJsonPrimitive().isBoolean()) {
				panel.setVisible(visible.getAsBoolean());
				visibilityLoaded |= isCategoryPanel(panel.id());
			}
		}

		return visibilityLoaded;
	}

	private boolean isCategoryPanel(String id) {
		for (FeatureCategory category : FeatureCategory.values()) {
			if (GuiPanelIds.forCategory(category).equals(id)) {
				return true;
			}
		}

		return false;
	}

	/**
	 * Writes the position, collapsed state, and visibility of every given panel.
	 *
	 * @param panels the panels to persist
	 */
	public void save(Collection<PanelState> panels) {
		JsonObject root = read();
		JsonObject stored = new JsonObject();
		JsonElement panelsElement = root == null ? null : root.get(PANELS_KEY);

		if (panelsElement != null && panelsElement.isJsonObject()) {
			stored = panelsElement.getAsJsonObject();
		}

		for (PanelState panel : panels) {
			JsonObject node = new JsonObject();
			JsonElement existing = stored.get(panel.id());

			if (existing != null && existing.isJsonObject()) {
				node = existing.getAsJsonObject();
			}

			if (panel.placed()) {
				node.addProperty(X_KEY, panel.restingX());
				node.addProperty(Y_KEY, panel.restingY());
				node.addProperty(COLLAPSED_KEY, panel.collapsed());
			}
			node.addProperty(VISIBLE_KEY, panel.visible());
			stored.add(panel.id(), node);
		}

		JsonObject output = root == null ? new JsonObject() : root;
		output.addProperty(VERSION_KEY, VERSION);
		output.add(PANELS_KEY, stored);
		write(output);
	}

	private JsonObject read() {
		if (!Files.isRegularFile(file)) {
			return null;
		}

		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			JsonElement parsed = JsonParser.parseReader(reader);

			if (!parsed.isJsonObject()) {
				return null;
			}

			return parsed.getAsJsonObject();
		} catch (JsonParseException e) {
			LOGGER.warn("Interface layout file {} could not be parsed; using the default layout", file, e);
			return null;
		} catch (IOException e) {
			LOGGER.warn("Interface layout file {} could not be read; using the default layout", file, e);
			return null;
		}
	}

	private void write(JsonObject root) {
		try {
			Path parent = file.getParent();

			if (parent != null) {
				Files.createDirectories(parent);
			}

			Path temporary = file.resolveSibling(file.getFileName() + ".tmp");

			try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
				gson.toJson(root, writer);
			}

			Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.error("Interface layout file {} could not be written", file, e);
		}
	}
}
