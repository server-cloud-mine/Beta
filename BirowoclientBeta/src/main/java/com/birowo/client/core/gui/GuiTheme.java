package com.birowo.client.core.gui;

/**
 * The visual language of the interface: palette and metrics.
 *
 * <p>Every dimension is expressed in scaled GUI pixels, the same space the game's own screens use,
 * so the interface scales with the player's GUI scale setting.
 *
 * <p>The palette pairs near-black surfaces with a restrained cyan accent and neutral text.
 */
public final class GuiTheme {
	private GuiTheme() {
	}

	// Palette ---------------------------------------------------------------------------------

	/**
	 * The colour the screen is dimmed with, behind the panels.
	 */
	public static final int BACKDROP = 0x7206090D;

	/**
	 * The fill colour of a panel body.
	 */
	public static final int PANEL_BACKGROUND = 0xB21A1D22;

	/**
	 * The fill colour at the top of a panel header.
	 */
	public static final int PANEL_HEADER_TOP = 0xB21A1D22;

	/**
	 * The fill colour at the bottom of a panel header.
	 */
	public static final int PANEL_HEADER_BOTTOM = 0xB21A1D22;

	/**
	 * The colour of a panel border.
	 */
	public static final int PANEL_BORDER = 0xFF252A31;

	/**
	 * The colour of the border of a panel that the cursor is over.
	 */
	public static final int PANEL_BORDER_ACTIVE = 0xFF287E91;

	/**
	 * The colour of the soft shadow drawn under a panel.
	 */
	public static final int PANEL_SHADOW = 0x60000000;

	/**
	 * The colour of the text of an enabled feature and of the category names.
	 */
	public static final int PRIMARY_TEXT = 0xFFE7EAEE;

	/**
	 * The colour of secondary text, such as a feature that is turned off.
	 */
	public static final int SECONDARY_TEXT = 0xFF929AA5;

	/**
	 * The accent colour, used for the active state of a toggle and of a feature.
	 */
	public static final int ACCENT = 0xFF35C8E8;

	/**
	 * The accent colour where it is darkest, used for the bottom of a gradient.
	 */
	public static final int ACCENT_DEEP = 0xFF12697A;

	/**
	 * The accent colour where it is brightest, used for the top of a gradient.
	 */
	public static final int ACCENT_BRIGHT = 0xFF8AE8F5;

	/**
	 * The colour of the glow around an active element.
	 */
	public static final int ACCENT_GLOW = 0x5935C8E8;

	/**
	 * The colour of the toggle that is off.
	 */
	public static final int TOGGLE_OFF = 0xFF68717D;

	/**
	 * The colour of the track of a toggle that is off.
	 */
	public static final int TOGGLE_OFF_TRACK = 0xFF252A31;

	/**
	 * The colour of the track of a toggle that is on.
	 */
	public static final int TOGGLE_ON_TRACK = 0xFF145565;

	/**
	 * The colour of the row highlight drawn under the cursor.
	 */
	public static final int ROW_HOVER = 0x2035C8E8;

	/**
	 * The fill of a feature row that is enabled.
	 */
	public static final int MODULE_ACTIVE_FILL = 0x5035C8E8;

	/**
	 * The colour of the separator drawn between the header and the body of a panel.
	 */
	public static final int SEPARATOR = 0xFF20242A;

	/**
	 * The colour of the text shown in the search field when it is empty.
	 */
	public static final int PLACEHOLDER = 0xFF68717D;

	/**
	 * The colour of the border of the search field when it has focus.
	 */
	public static final int FOCUS_BORDER = 0xFF35C8E8;

	/**
	 * The fill colour of the tooltip that describes a feature.
	 */
	public static final int TOOLTIP_BACKGROUND = 0xF00D1219;

	/**
	 * The colour of the border of the tooltip that describes a feature.
	 */
	public static final int TOOLTIP_BORDER = 0xFF303943;

	// Metrics ---------------------------------------------------------------------------------

	/**
	 * The width of a category panel, in scaled GUI pixels.
	 */
	public static final int PANEL_WIDTH = 120;

	/**
	 * The height of a panel header, in scaled GUI pixels.
	 */
	public static final int PANEL_HEADER_HEIGHT = 18;

	/**
	 * The height of a feature row, in scaled GUI pixels.
	 */
	public static final int ROW_HEIGHT = 16;

	/**
	 * The padding between the edge of a panel and its content.
	 */
	public static final int PANEL_PADDING = 6;

	/**
	 * The gap between two panels of the default row.
	 */
	public static final int PANEL_GAP = 8;

	/**
	 * The corner radius of a panel, a toggle and the search field.
	 */
	public static final int CORNER_RADIUS = 8;

	/**
	 * The corner radius of a category panel.
	 */
	public static final int PANEL_RADIUS = 6;

	/**
	 * The width of the accent bar drawn at the left of the header of a panel, in scaled GUI pixels.
	 */
	public static final int ACCENT_BAR_WIDTH = 3;

	/**
	 * The width of a toggle, in scaled GUI pixels.
	 */
	public static final int TOGGLE_WIDTH = 26;

	/**
	 * The height of a toggle, in scaled GUI pixels.
	 */
	public static final int TOGGLE_HEIGHT = 14;

	/**
	 * The diameter of the knob of a toggle, in scaled GUI pixels.
	 */
	public static final int TOGGLE_KNOB = 9;

	/**
	 * The height of the search field, in scaled GUI pixels.
	 */
	public static final int SEARCH_FIELD_HEIGHT = 32;

	/**
	 * The height of a row in the search result list, in scaled GUI pixels.
	 */
	public static final int SEARCH_ROW_HEIGHT = 26;

	/**
	 * The maximum height of a panel body before it starts to scroll, in scaled GUI pixels.
	 */
	public static final int MAX_BODY_HEIGHT = 460;

	/**
	 * The size of a category icon, in scaled GUI pixels. The glyphs are seven pixels wide.
	 */
	public static final int ICON_SIZE = 8;

	/**
	 * The size of the picture of a category, in scaled GUI pixels. An item is a square of sixteen
	 * pixels, so this is the size it is drawn at.
	 */
	public static final int CATEGORY_ICON_SIZE = 16;

	/**
	 * The gap between the icon of a header and its title, in scaled GUI pixels.
	 */
	public static final int ICON_GAP = 8;

	/**
	 * The scale a panel grows from while it opens.
	 */
	public static final float OPEN_MIN_SCALE = 0.96F;

	/**
	 * The scale the settings panel grows from while it opens.
	 */
	public static final float SETTINGS_MIN_SCALE = 0.94F;

	/**
	 * The maximum width of a panel that may be visible on screen, in scaled GUI pixels.
	 */
	public static final int EDGE_MARGIN = 4;
}
