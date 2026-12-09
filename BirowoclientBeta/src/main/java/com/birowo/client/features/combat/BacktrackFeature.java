package com.birowo.client.features.combat;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.BacktrackController;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Delays the target's position packets for a short, configurable interval.
 */
public final class BacktrackFeature extends Feature implements WorldRenderable {
	private final ConfigValue<Double> minRange = setting(ConfigValues.ofDouble("range_min", 1.0D, 0.0D, 10.0D, 0.1D));
	private final ConfigValue<Double> maxRange = setting(ConfigValues.ofDouble("range_max", 5.0D, 0.0D, 10.0D, 0.1D));
	private final ConfigValue<Integer> minLatency = setting(ConfigValues.ofInt("latency_min", 100, 0, 1500));
	private final ConfigValue<Integer> maxLatency = setting(ConfigValues.ofInt("latency_max", 150, 0, 1500));
	private final ConfigValue<Boolean> weaponOnly = setting(ConfigValues.ofBoolean("weapon_only", false));
	private final ConfigValue<Integer> espColor = setting(ConfigValues.ofColor("esp_color", 0x8075FF));
	private final ConfigValue<Boolean> fill = setting(ConfigValues.ofBoolean("fill", false));
	private final ConfigValue<Integer> fillOpacity = setting(ConfigValues.ofInt("fill_opacity", 28, 0, 100));

	public BacktrackFeature() {
		super("backtrack", "Backtrack", "Briefly delays position updates for a recently attacked target.",
				FeatureCategory.COMBAT);
		minRange.format(value -> String.format("%.1f blocks", value));
		maxRange.format(value -> String.format("%.1f blocks", value));
		minLatency.format(value -> value + " ms");
		maxLatency.format(value -> value + " ms");
		fillOpacity.format(value -> value + "%");
	}

	@Override
	protected void onEnable() {
		BacktrackController.reset(false);
		configureController();
	}

	@Override
	protected void onDisable() {
		BacktrackController.disable();
	}

	@Override
	public void onTick() {
		configureController();
		BacktrackController.tick();
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		if (!BacktrackController.hasRenderTarget()) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return;
		}

		Vec3d position = BacktrackController.renderPosition(
				client.getRenderTickCounter().getTickProgress(false));
		Camera camera = client.gameRenderer.getCamera();
		Vec3d cameraPos = camera.getCameraPos();
		Box box = new Box(position.x - 0.25D, position.y, position.z - 0.25D,
				position.x + 0.25D, position.y + 2.0D, position.z + 0.25D)
				.offset(-cameraPos.x, -cameraPos.y, -cameraPos.z);
		if (fill.value() && fillOpacity.value() > 0) {
			VertexConsumer fillConsumer = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());
			int fillArgb = ((fillOpacity.value() * 255 / 100) << 24) | (espColor.value() & 0x00FFFFFF);
			ShapeRenderer.drawBoxFill(fillConsumer, context.matrices().peek(), box.minX, box.minY, box.minZ,
					box.maxX, box.maxY, box.maxZ, fillArgb, fillArgb);
		}
		VertexConsumer consumer = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		ShapeRenderer.drawBoxEdges(consumer, context.matrices().peek(), box.minX, box.minY, box.minZ,
				box.maxX, box.maxY, box.maxZ, 0xFF000000 | (espColor.value() & 0x00FFFFFF), 1.5F);
	}

	private void configureController() {
		BacktrackController.configure(true, minRange.value(), maxRange.value(),
				minLatency.value(), maxLatency.value(), weaponOnly.value());
	}
}
