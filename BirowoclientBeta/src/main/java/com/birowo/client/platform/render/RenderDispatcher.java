package com.birowo.client.platform.render;

import org.joml.Matrix3x2fStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureRegistry;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

/**
 * Routes the game's render passes to the features that implement them.
 *
 * <p>A feature that throws while rendering is logged and skipped: a single broken overlay must not
 * take the whole frame — or the game — down with it.
 */
public final class RenderDispatcher {
	private static final Logger LOGGER = LoggerFactory.getLogger("BirowoClient/RenderDispatcher");
	private static final float MAX_FRAME_SECONDS = 0.1F;

	private final FeatureRegistry featureRegistry;
	private long previousHudFrameNanos;

	/**
	 * @param featureRegistry the registry holding the features to dispatch to
	 */
	public RenderDispatcher(FeatureRegistry featureRegistry) {
		this.featureRegistry = featureRegistry;
	}

	/**
	 * Draws the HUD layer of every feature that implements {@link HudRenderable}.
	 *
	 * <p>Every enabled feature is given its frame hook first, so that a feature can advance its
	 * animations before anything is drawn.
	 *
	 * <p>Nothing is drawn while a screen of the game is open. The overlay of a feature may hold
	 * a great many blocks, and drawing all of them again behind a screen that covers the whole
	 * of the screen is work that nobody sees. The features are still given their frame hook, so
	 * that they keep up with the game while a screen is open.
	 *
	 * @param context     the draw context of the current frame
	 * @param tickCounter the tick counter of the current frame
	 */
	public void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
		boolean drawing = MinecraftClient.getInstance().currentScreen == null;
		long now = System.nanoTime();
		float deltaSeconds = previousHudFrameNanos == 0L ? 0.0F
				: Math.min(MAX_FRAME_SECONDS, (now - previousHudFrameNanos) / 1_000_000_000.0F);
		previousHudFrameNanos = now;

		for (Feature feature : featureRegistry.features()) {
			if (!feature.enabled()) {
				continue;
			}

			try {
				feature.onRender();
			} catch (Throwable t) {
				LOGGER.error("Feature {} failed to render", feature.id(), t);
			}

			if (!(feature instanceof HudRenderable renderable)) {
				continue;
			}

			feature.initializeHudLayout();
			int offsetX = renderable.usesFeatureLayoutOffset()
					? feature.updateHudOffsetX(deltaSeconds)
					: 0;
			int offsetY = renderable.usesFeatureLayoutOffset()
					? feature.updateHudOffsetY(deltaSeconds)
					: 0;
			if (!drawing) {
				continue;
			}

			Matrix3x2fStack matrices = context.getMatrices();
			matrices.pushMatrix();
			try {
				matrices.translate(offsetX, offsetY);
				renderable.onHudRender(context, tickCounter);
			} catch (Throwable t) {
				LOGGER.error("Feature {} failed to render on the HUD", feature.id(), t);
			} finally {
				matrices.popMatrix();
			}
		}

	}

	/**
	 * Draws the world layer of every feature that implements {@link WorldRenderable}.
	 *
	 * <p>Nothing is drawn while a screen of the game is open, for the same reason as on the
	 * screen.
	 *
	 * @param context the render context of the current frame
	 */
	public void onWorldRender(WorldRenderContext context) {
		boolean drawing = MinecraftClient.getInstance().currentScreen == null;

		for (Feature feature : featureRegistry.features()) {
			if (!feature.enabled() || !drawing || !(feature instanceof WorldRenderable renderable)) {
				continue;
			}

			try {
				renderable.onWorldRender(context);
			} catch (Throwable t) {
				LOGGER.error("Feature {} failed to render in the world", feature.id(), t);
			}
		}
	}
}
