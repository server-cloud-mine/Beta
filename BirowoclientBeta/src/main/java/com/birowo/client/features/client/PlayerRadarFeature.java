package com.birowo.client.features.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.platform.render.HudRenderable;
import com.birowo.client.platform.screen.GuiShapes;

/**
 * Draws nearby players on a compact, circular top-down radar.
 */
public final class PlayerRadarFeature extends Feature implements HudRenderable {
	private final ConfigValue<Integer> xPosition = setting(ConfigValues.ofInt("x_position", 12, 0, 1000));
	private final ConfigValue<Integer> yPosition = setting(ConfigValues.ofInt("y_position", 54, 0, 1000));
	private final ConfigValue<Integer> size = setting(ConfigValues.ofInt("size", 108, 72, 180));
	private final ConfigValue<Integer> range = setting(ConfigValues.ofInt("range", 64, 16, 256, 16));
	private final ConfigValue<Boolean> rotateWithPlayer = setting(ConfigValues.ofBoolean("rotate_with_player", true));
	private final ConfigValue<Integer> playerColor = setting(ConfigValues.ofColor("player_color", 0xFF7FBBFF));

	public PlayerRadarFeature() {
		super("playerradar", "Player Radar", "Shows nearby players on a circular radar.", FeatureCategory.CLIENT);
	}

	@Override
	public void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			return;
		}

		int diameter = Math.max(72, Math.min(180, size.value()));
		int radius = diameter / 2;
		int x = Math.max(0, Math.min(1000, xPosition.value()));
		int y = Math.max(0, Math.min(1000, yPosition.value()));
		int centerX = x + radius;
		int centerY = y + radius + 8;
		int availableWidth = context.getScaledWindowWidth();
		int availableHeight = context.getScaledWindowHeight();
		if (centerX - radius < 0 || centerY + radius > availableHeight || centerX + radius > availableWidth) {
			return;
		}

		context.drawTextWithShadow(client.textRenderer, Text.literal("PLAYER RADAR"),
				centerX - client.textRenderer.getWidth("PLAYER RADAR") / 2, y, GuiTheme.SECONDARY_TEXT);

		GuiShapes.fillCircle(context, centerX, centerY, radius, 0xFF26364A);
		GuiShapes.fillCircle(context, centerX, centerY, radius - 2, 0xD90B1018);
		drawRing(context, centerX, centerY, radius * 2 / 3, 0x664D9BFF);
		drawRing(context, centerX, centerY, radius / 3, 0x554D9BFF);
		GuiShapes.fillRect(context, centerX - radius + 5, centerY, (radius - 5) * 2, 1, 0x665C718B);
		GuiShapes.fillRect(context, centerX, centerY - radius + 5, 1, (radius - 5) * 2, 0x665C718B);
		GuiShapes.fillCircle(context, centerX, centerY, 3, GuiTheme.ACCENT_BRIGHT);

		float tickDelta = client.getRenderTickCounter().getTickProgress(false);
		double localX = MathHelper.lerp((double) tickDelta, client.player.lastRenderX, client.player.getX());
		double localZ = MathHelper.lerp((double) tickDelta, client.player.lastRenderZ, client.player.getZ());
		double yaw = Math.toRadians(client.player.getYaw());
		double maxDistance = Math.max(16, Math.min(256, range.value()));
		double mapRadius = radius - 14.0D;

		for (AbstractClientPlayerEntity player : client.world.getPlayers()) {
			if (player == client.player || !player.isAlive()) {
				continue;
			}

			double playerX = MathHelper.lerp((double) tickDelta, player.lastRenderX, player.getX());
			double playerZ = MathHelper.lerp((double) tickDelta, player.lastRenderZ, player.getZ());
			double deltaX = playerX - localX;
			double deltaZ = playerZ - localZ;
			double right;
			double forward;

			if (rotateWithPlayer.value()) {
				right = -Math.cos(yaw) * deltaX - Math.sin(yaw) * deltaZ;
				forward = -Math.sin(yaw) * deltaX + Math.cos(yaw) * deltaZ;
			} else {
				right = deltaX;
				forward = -deltaZ;
			}

			double distance = Math.hypot(right, forward);
			double scale = mapRadius / maxDistance;
			double pointX = right * scale;
			double pointY = -forward * scale;
			if (distance > maxDistance) {
				double clamp = mapRadius / distance;
				pointX = right * clamp;
				pointY = -forward * clamp;
			}

			int markerX = centerX + (int) Math.round(pointX);
			int markerY = centerY + (int) Math.round(pointY);
			GuiShapes.fillCircle(context, markerX, markerY, 7, 0xFF000000 | playerColor.value() & 0x00FFFFFF);
			drawPlayerHead(context, player.getSkin().body().texturePath(), markerX - 6, markerY - 6, 12);
		}
	}

	private static void drawPlayerHead(DrawContext context, Identifier skin, int x, int y, int headSize) {
		context.drawTexture(RenderPipelines.GUI_TEXTURED, skin,
				x, y, 8.0F, 8.0F, headSize, headSize, 8, 8, 64, 64);
		context.drawTexture(RenderPipelines.GUI_TEXTURED, skin,
				x, y, 40.0F, 8.0F, headSize, headSize, 8, 8, 64, 64);
	}

	private static void drawRing(DrawContext context, int centerX, int centerY, int radius, int color) {
		GuiShapes.fillCircle(context, centerX, centerY, radius, color);
		GuiShapes.fillCircle(context, centerX, centerY, Math.max(1, radius - 1), 0xD90B1018);
	}
}
