package com.birowo.client.features.render;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Marks the entity under the crosshair with a smoothly animated target effect.
 */
public final class TargetFeature extends Feature implements WorldRenderable {
	private static final int RING_SEGMENTS = 48;
	private static final int ORBIT_SEGMENTS = 32;
	private static final double FADE_IN_SECONDS = 0.18D;
	private static final double FADE_OUT_SECONDS = 0.24D;
	private static final double MAX_FRAME_SECONDS = 0.1D;

	private final ConfigValue<TargetMode> mode = setting(ConfigValues.ofEnum("mode", TargetMode.GHOST));
	private final ConfigValue<Integer> colour = setting(ConfigValues.ofColor("colour", 0x4D9BFF));
	private final ConfigValue<Integer> lineWidth = setting(ConfigValues.ofInt("line_width", 2, 1, 6));
	private final ConfigValue<Double> animationSpeed = setting(
			ConfigValues.ofDouble("animation_speed", 0.65D, 0.1D, 2.0D, 0.05D));
	private final ConfigValue<Boolean> throughWalls = setting(ConfigValues.ofBoolean("through_walls", true));

	private Entity trackedTarget;
	private float visibility;
	private long previousRenderNanos;
	private long animationStartNanos;
	private Vec3d smoothedCenter;
	private double targetWidth;
	private double targetHeight;

	public TargetFeature() {
		super("targetesp", "Target", "Marks the entity under the crosshair with an animated target effect.",
				FeatureCategory.RENDER);
		mode.format(TargetMode::displayName);
		animationSpeed.format(value -> String.format(java.util.Locale.ROOT, "%.2f", value));
	}

	@Override
	protected void onEnable() {
		trackedTarget = null;
		visibility = 0.0F;
		previousRenderNanos = 0L;
		animationStartNanos = System.nanoTime();
		smoothedCenter = null;
	}

	@Override
	protected void onDisable() {
		trackedTarget = null;
		visibility = 0.0F;
		previousRenderNanos = 0L;
		smoothedCenter = null;
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();

		if (client.player == null || client.world == null) {
			trackedTarget = null;
			smoothedCenter = null;
			visibility = 0.0F;
			return;
		}

		long now = System.nanoTime();
		double elapsed = previousRenderNanos == 0L ? 0.0D
				: Math.min((now - previousRenderNanos) / 1_000_000_000.0D, MAX_FRAME_SECONDS);
		previousRenderNanos = now;

		Entity target = target(client);
		if (target != null) {
			trackedTarget = target;
			updateTargetPosition(client, target, elapsed);
		}

		double fadeDuration = target == null ? FADE_OUT_SECONDS : FADE_IN_SECONDS;
		float step = (float) (1.0D - Math.exp(-elapsed / fadeDuration));
		float targetVisibility = target == null ? 0.0F : 1.0F;
		visibility += (targetVisibility - visibility) * step;

		if (trackedTarget == null || (target == null && visibility < 0.01F)) {
			trackedTarget = null;
			visibility = 0.0F;
			return;
		}

		drawTarget(context, client, now);
	}

	private void updateTargetPosition(MinecraftClient client, Entity target, double elapsed) {
		float tickDelta = client.getRenderTickCounter().getTickProgress(false);
		double x = MathHelper.lerp(tickDelta, target.lastRenderX, target.getX());
		double y = MathHelper.lerp(tickDelta, target.lastRenderY, target.getY());
		double z = MathHelper.lerp(tickDelta, target.lastRenderZ, target.getZ());
		Box box = target.getBoundingBox();
		Vec3d center = new Vec3d(x, y + (box.maxY - box.minY) * 0.5D, z);
		targetWidth = Math.max(box.maxX - box.minX, box.maxZ - box.minZ);
		targetHeight = box.maxY - box.minY;

		if (smoothedCenter == null || smoothedCenter.squaredDistanceTo(center) > 2500.0D) {
			smoothedCenter = center;
			return;
		}

		double follow = 1.0D - Math.exp(-elapsed * 14.0D);
		smoothedCenter = smoothedCenter.add(center.subtract(smoothedCenter).multiply(follow));
	}

	private void drawTarget(WorldRenderContext context, MinecraftClient client, long now) {
		Camera camera = client.gameRenderer.getCamera();
		Vec3d eye = camera.getCameraPos();
		MatrixStack.Entry entry = context.matrices().peek();
		VertexConsumer consumer = context.consumers()
				.getBuffer(throughWalls.value() ? WorldLayers.linesNoDepth() : WorldLayers.linesWithDepth());

		double centerX = smoothedCenter.x - eye.x;
		double centerY = smoothedCenter.y - eye.y;
		double centerZ = smoothedCenter.z - eye.z;
		float seconds = (now - animationStartNanos) / 1_000_000_000.0F;
		float phase = seconds * animationSpeed.value().floatValue() * (float) (Math.PI * 2.0D);
		float width = Math.max(1.0F, lineWidth.value());
		int baseColour = colour.value() | 0xFF000000;

		if (mode.value() == TargetMode.GHOST) {
			drawGhost(consumer, entry, centerX, centerY, centerZ, phase, width, baseColour);
		} else {
			drawSquare(consumer, entry, camera, centerX, centerY, centerZ, phase, width, baseColour);
		}
	}

	private void drawGhost(VertexConsumer consumer, MatrixStack.Entry entry, double centerX, double centerY,
			double centerZ, float phase, float width, int baseColour) {
		double radius = Math.max(0.3D, targetWidth * 0.8D);
		double verticalStep = targetHeight / 4.0D;

		for (int orbit = 0; orbit < 4; orbit++) {
			double orbitPhase = phase * (orbit % 2 == 0 ? 1.0D : -1.35D) + orbit * 0.8D;
			double tilt = (orbit % 2 == 0 ? 1.0D : -1.0D) * 0.42D;
			double orbitY = centerY - targetHeight * 0.5D + verticalStep * (orbit + 0.5D);
			Vec3d previous = null;

			for (int segment = 0; segment <= ORBIT_SEGMENTS; segment++) {
				double angle = orbitPhase + Math.toRadians(-110.0D + 220.0D * segment / ORBIT_SEGMENTS);
				double x = Math.cos(angle) * radius;
				double z = Math.sin(angle) * radius;
				Vec3d point = new Vec3d(centerX + x, orbitY + Math.sin(angle) * tilt, centerZ + z);

				if (previous != null) {
					float progress = segment / (float) ORBIT_SEGMENTS;
					float pulse = 0.55F + 0.45F * (float) Math.sin(progress * Math.PI);
					int argb = withOpacity(baseColour, visibility * pulse);
					ShapeRenderer.drawSegment(consumer, entry, previous.x, previous.y, previous.z, point.x,
							point.y, point.z, argb, width);
				}
				previous = point;
			}
		}

		ShapeRenderer.drawRing(consumer, entry, centerX, centerY - targetHeight * 0.5D + 0.025D, centerZ,
				radius * 0.72D, withOpacity(baseColour, visibility * 0.72F), width, RING_SEGMENTS);
	}

	private void drawSquare(VertexConsumer consumer, MatrixStack.Entry entry, Camera camera, double centerX,
			double centerY, double centerZ, float phase, float width, int baseColour) {
		Quaternionf rotation = camera.getRotation();
		Vector3f right = rotation.transform(new Vector3f(1.0F, 0.0F, 0.0F));
		Vector3f up = rotation.transform(new Vector3f(0.0F, 1.0F, 0.0F));
		double spin = phase * 0.55D;
		double cosine = Math.cos(spin);
		double sine = Math.sin(spin);
		double half = Math.max(0.35D, targetHeight * 0.42D) * visibility;
		double[][] corners = new double[4][3];

		for (int corner = 0; corner < 4; corner++) {
			double horizontal = (corner == 0 || corner == 3) ? -half : half;
			double vertical = (corner < 2) ? -half : half;
			double rotatedHorizontal = horizontal * cosine - vertical * sine;
			double rotatedVertical = horizontal * sine + vertical * cosine;
			corners[corner][0] = centerX + right.x * rotatedHorizontal + up.x * rotatedVertical;
			corners[corner][1] = centerY + right.y * rotatedHorizontal + up.y * rotatedVertical;
			corners[corner][2] = centerZ + right.z * rotatedHorizontal + up.z * rotatedVertical;
		}

		for (int corner = 0; corner < 4; corner++) {
			double[] from = corners[corner];
			double[] to = corners[(corner + 1) % 4];
			float glow = 0.6F + 0.4F * (float) Math.sin(phase + corner * Math.PI * 0.5D);
			ShapeRenderer.drawSegment(consumer, entry, from[0], from[1], from[2], to[0], to[1], to[2],
					withOpacity(baseColour, visibility * glow), width);
		}
	}

	private int withOpacity(int rgb, float opacity) {
		int alpha = Math.round(MathHelper.clamp(opacity, 0.0F, 1.0F) * 255.0F);
		return (alpha << 24) | (rgb & 0x00FFFFFF);
	}

	private Entity target(MinecraftClient client) {
		HitResult hit = client.crosshairTarget;
		if (!(hit instanceof EntityHitResult entityHit)) {
			return null;
		}

		Entity target = entityHit.getEntity();
		return target != client.player && target.isAlive() ? target : null;
	}
}
