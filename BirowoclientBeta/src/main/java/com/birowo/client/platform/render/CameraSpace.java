package com.birowo.client.platform.render;

import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.core.gui.Easing;

/**
 * The sides of the camera, and the turning of the world about them.
 *
 * <p>What lies behind the camera cannot be drawn: the game cuts it away, because a thing behind
 * the eye has no place on the screen. A block that is behind the player is therefore not drawn
 * where it is, but where it would be if the player turned around and looked at it.
 *
 * <p>The turning is done about the upper side of the camera, so that the world keeps its shape:
 * a block that is behind the player is turned about the vertical axis of the camera until it
 * lies in front of it. The turning grows as the block goes further behind, so that a block at
 * the side of the player is still where it is and a block straight behind is turned all the way
 * round. Nothing jumps when the player turns, because the turning changes slowly.
 *
 * <p>The block is not exactly where it is: it is where it would be seen from. The overlay is
 * therefore a picture of the world around the player rather than a picture of what is in front
 * of the camera, which is what an overlay of this kind is for.
 */
public final class CameraSpace {
	/**
	 * The angle at which a thing is directly beside the camera, in degrees.
	 */
	private static final double SIDE_ANGLE = 90.0D;

	/**
	 * The angle a thing that is straight behind the camera is turned by, in degrees.
	 */
	private static final double FULL_TURN = 180.0D;

	private CameraSpace() {
	}

	/**
	 * The sides of the camera, worked out once.
	 *
	 * <p>The sides do not change while the camera stands still, so they are worked out once for
	 * the frame and used for every block of it. Nothing is made while the blocks are turned,
	 * because the world is drawn again on every frame.
	 *
	 * @param camera the camera of the client
	 * @return the sides of the camera
	 */
	public static Basis basis(Camera camera) {
		return new Basis(right(camera), up(camera), CameraView.forward(camera));
	}

	/**
	 * The side of the camera, which is the side of the screen.
	 *
	 * @param camera the camera of the client
	 * @return the direction to the right of the camera, as a vector of the world
	 */
	public static Vec3d right(Camera camera) {
		double yaw = Math.toRadians(camera.getYaw());

		return new Vec3d(-Math.cos(yaw), 0.0D, -Math.sin(yaw));
	}

	/**
	 * The upper side of the camera.
	 *
	 * @param camera the camera of the client
	 * @return the direction above the camera, as a vector of the world
	 */
	public static Vec3d up(Camera camera) {
		return right(camera).crossProduct(CameraView.forward(camera));
	}

	/**
	 * The sides of the camera.
	 */
	public static final class Basis {
		/**
		 * The direction to the right of the camera.
		 */
		private final Vec3d right;

		/**
		 * The direction above the camera.
		 */
		private final Vec3d up;

		/**
		 * The direction the camera looks at.
		 */
		private final Vec3d forward;

		/**
		 * @param right   the direction to the right of the camera
		 * @param up      the direction above the camera
		 * @param forward the direction the camera looks at
		 */
		public Basis(Vec3d right, Vec3d up, Vec3d forward) {
			this.right = right;
			this.up = up;
			this.forward = forward;
		}

		/**
		 * How far a thing that is behind the camera has to be turned to be seen.
		 *
		 * @param x how far the thing is to the right of the camera
		 * @param y how far the thing is above the camera
		 * @param z how far the thing is in front of the camera
		 * @return the angle the thing is turned by, in degrees; zero when it is in front
		 */
		public double turn(double x, double y, double z) {
			double across = x * right.x + y * right.y + z * right.z;
			double depth = x * forward.x + y * forward.y + z * forward.z;
			double angle = Math.toDegrees(Math.atan2(across, depth));

			if (Math.abs(angle) <= SIDE_ANGLE) {
				return 0.0D;
			}

			double behind = (Math.abs(angle) - SIDE_ANGLE) / SIDE_ANGLE;

			return Math.signum(angle) * FULL_TURN * Easing.smoothStep((float) behind);
		}

		/**
		 * Turns a place about the upper side of the camera.
		 *
		 * @param x        how far the place is to the right of the camera
		 * @param y        how far the place is above the camera
		 * @param z        how far the place is in front of the camera
		 * @param degrees  the angle the place is turned by, in degrees
		 * @param out      the place after the turning, three numbers
		 */
		public void turn(double x, double y, double z, double degrees, double[] out) {
			if (degrees == 0.0D) {
				out[0] = x;
				out[1] = y;
				out[2] = z;
				return;
			}

			double across = x * right.x + y * right.y + z * right.z;
			double height = x * up.x + y * up.y + z * up.z;
			double depth = x * forward.x + y * forward.y + z * forward.z;

			double radians = Math.toRadians(degrees);
			double cos = Math.cos(radians);
			double sin = Math.sin(radians);

			double turnedAcross = across * cos - depth * sin;
			double turnedDepth = across * sin + depth * cos;

			out[0] = right.x * turnedAcross + up.x * height + forward.x * turnedDepth;
			out[1] = right.y * turnedAcross + up.y * height + forward.y * turnedDepth;
			out[2] = right.z * turnedAcross + up.z * height + forward.z * turnedDepth;
		}
	}
}
