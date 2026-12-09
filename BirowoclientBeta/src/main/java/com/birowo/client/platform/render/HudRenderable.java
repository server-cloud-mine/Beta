package com.birowo.client.platform.render;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

/**
 * Implemented by features that draw on the HUD layer.
 */
public interface HudRenderable {
	/**
	 * @return whether the renderer should apply the feature-wide HUD offset
	 */
	default boolean usesFeatureLayoutOffset() {
		return true;
	}

	/**
	 * Draws on the HUD.
	 *
	 * @param context     the draw context of the current frame
	 * @param tickCounter the tick counter of the current frame
	 */
	void onHudRender(DrawContext context, RenderTickCounter tickCounter);
}
