package com.birowo.client.features.render;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.Entity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.util.ScreenProjection;
import com.birowo.client.platform.render.HudRenderable;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.ViewProjection;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Finds armor stands carrying elytra and can automatically retrieve them.
 */
public final class ElytraPickerFeature extends Feature implements WorldRenderable, HudRenderable {
	private static final long PICKUP_RETRY_MS = 1_000L;

	private final ConfigValue<Integer> colour = setting(ConfigValues.ofColor("colour", 0x55D6FF));
	private final ConfigValue<Integer> fillAlpha = setting(ConfigValues.ofInt("fill_alpha", 28, 0, 255));
	private final ConfigValue<Boolean> fill = setting(ConfigValues.ofBoolean("fill", true));
	private final ConfigValue<Boolean> tracer = setting(ConfigValues.ofBoolean("tracer", false));
	private final ConfigValue<Boolean> autoPickup = setting(ConfigValues.ofBoolean("auto_pickup", false));
	private final ConfigValue<Integer> maxDistance = setting(ConfigValues.ofInt("max_distance", 4, 1, 6));

	private final Map<UUID, Long> lastPickupAttempt = new HashMap<>();

	public ElytraPickerFeature() {
		super("elytra-picker", "Elytra Picker",
				"Highlights armor stands and item frames carrying elytra and can automatically pick them up.",
				FeatureCategory.MISC);
	}

	@Override
	protected void onDisable() {
		lastPickupAttempt.clear();
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!autoPickup.value() || client.player == null || client.world == null
				|| client.interactionManager == null || client.currentScreen != null
				|| !client.player.getMainHandStack().isEmpty() || client.player.getInventory().getEmptySlot() < 0) {
			return;
		}

		long now = System.currentTimeMillis();
		lastPickupAttempt.entrySet().removeIf(entry -> now - entry.getValue() > PICKUP_RETRY_MS * 10);
		Entity nearest = null;
		double nearestDistanceSquared = (double) maxDistance.value() * maxDistance.value();
		for (var entity : client.world.getEntities()) {
			if (!holdsElytra(entity)) {
				continue;
			}
			double distanceSquared = client.player.squaredDistanceTo(entity);
			if (!isWithinPickupDistance(distanceSquared, maxDistance.value())
					|| distanceSquared > nearestDistanceSquared
					|| now - lastPickupAttempt.getOrDefault(entity.getUuid(), 0L) < PICKUP_RETRY_MS) {
				continue;
			}
			nearest = entity;
			nearestDistanceSquared = distanceSquared;
		}

		if (nearest == null) {
			return;
		}

		if (nearest instanceof ItemFrameEntity) {
			client.interactionManager.attackEntity(client.player, nearest);
			client.player.swingHand(Hand.MAIN_HAND);
		} else if (nearest instanceof ArmorStandEntity stand) {
			Vec3d hitPosition = new Vec3d(stand.getX(),
					stand.getY() + stand.getHeight() * 0.72D, stand.getZ());
			client.interactionManager.interactEntityAtLocation(client.player, stand,
					new EntityHitResult(stand, hitPosition), Hand.MAIN_HAND);
		}
		lastPickupAttempt.put(nearest.getUuid(), now);
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			return;
		}

		Camera camera = client.gameRenderer.getCamera();
		Vec3d eye = camera.getCameraPos();
		MatrixStack.Entry entry = context.matrices().peek();
		VertexConsumer lines = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		VertexConsumer fills = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());
		int argb = colour.value() | 0xFF000000;
		int fillColour = (argb & 0x00FFFFFF) | fillAlpha.value() << 24;

		for (var entity : client.world.getEntities()) {
			if (!holdsElytra(entity)) {
				continue;
			}

			Box box = entity.getBoundingBox();
			ShapeRenderer.drawBoxEdges(lines, entry,
					box.minX - eye.x, box.minY - eye.y, box.minZ - eye.z,
					box.maxX - eye.x, box.maxY - eye.y, box.maxZ - eye.z, argb, 1.5F);
			if (fill.value()) {
				ShapeRenderer.drawBoxFill(fills, entry,
						box.minX - eye.x, box.minY - eye.y, box.minZ - eye.z,
						box.maxX - eye.x, box.maxY - eye.y, box.maxZ - eye.z, fillColour, fillColour);
			}

			if (tracer.value()) {
				Vec3d target = new Vec3d(entity.getX(), entity.getY() + entity.getHeight() * 0.5D, entity.getZ());
				ShapeRenderer.drawSegment(lines, entry,
						0.0D, 0.0D, 0.0D, target.x - eye.x, target.y - eye.y, target.z - eye.z, argb, 1.2F);
			}
		}
	}

	@Override
	public void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			return;
		}

		int width = context.getScaledWindowWidth();
		int height = context.getScaledWindowHeight();
		int textColour = colour.value() | 0xFF000000;
		for (var entity : client.world.getEntities()) {
			if (!holdsElytra(entity)) {
				continue;
			}

			Vec3d target = new Vec3d(entity.getX(), entity.getY() + entity.getHeight() + 0.2D, entity.getZ());
			ScreenProjection.ScreenPoint projected = ViewProjection.project(client, target, width, height);
			if (projected == null) {
				continue;
			}
			double distance = Math.sqrt(client.player.squaredDistanceTo(entity));
			String label = (entity instanceof ItemFrameEntity ? "ELYTRA FRAME " : "ELYTRA STAND ")
					+ Math.round(distance) + "m";
			context.drawTextWithShadow(client.textRenderer, label,
					(int) projected.x() - client.textRenderer.getWidth(label) / 2,
					(int) projected.y() - client.textRenderer.fontHeight / 2, textColour);
		}
	}

	private static boolean holdsElytra(Entity entity) {
		if (!entity.isAlive()) {
			return false;
		}
		if (entity instanceof ArmorStandEntity stand) {
			return stand.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA);
		}
		return entity instanceof ItemFrameEntity itemFrame && itemFrame.getHeldItemStack().isOf(Items.ELYTRA);
	}

	static boolean isWithinPickupDistance(double distanceSquared, int maxDistance) {
		return distanceSquared <= (double) maxDistance * maxDistance;
	}
}
