package com.birowo.client.platform.combat;

import java.util.List;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * Predicts a living entity's collision-constrained position over a small number of ticks.
 */
public final class CrystalAuraPredictionController {
	private CrystalAuraPredictionController() {
	}

	public static Prediction predict(LivingEntity entity, int ticks) {
		MinecraftClient client = MinecraftClient.getInstance();
		Vec3d position = entity.getEntityPos();
		double x = position.x - entity.lastX;
		double y = position.y - entity.lastY;
		double z = position.z - entity.lastZ;
		if (!Double.isFinite(x + y + z) || x * x + y * y + z * z > 4.0D) {
			x = 0.0D;
			y = 0.0D;
			z = 0.0D;
		}

		Box box = entity.getBoundingBox();
		int horizon = Math.max(1, Math.min(10, ticks));
		for (int tick = 0; tick < horizon; tick++) {
			Vec3d requested = new Vec3d(x, y, z);
			Vec3d moved = Entity.adjustMovementForCollisions(entity, requested, box, client.world, List.of());
			box = box.offset(moved);
			boolean verticalCollision = Math.abs(moved.y - requested.y) > 1.0E-6D;
			boolean landed = verticalCollision && requested.y < 0.0D;
			if (Math.abs(moved.x - requested.x) > 1.0E-6D) {
				x = 0.0D;
			}
			if (Math.abs(moved.z - requested.z) > 1.0E-6D) {
				z = 0.0D;
			}
			if (verticalCollision) {
				y = 0.0D;
			}
			y = (y - 0.08D) * 0.98D;
			double friction = landed ? 0.546D : 0.91D;
			x *= friction;
			z *= friction;
		}

		return new Prediction(new Vec3d((box.minX + box.maxX) * 0.5D, box.minY,
				(box.minZ + box.maxZ) * 0.5D), box);
	}

	public record Prediction(Vec3d feet, Box box) {
	}
}
