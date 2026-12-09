package com.birowo.client.platform.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.Vec3d;

/**
 * The turning of the world about the camera has to be right in every case, so it is tested
 * without a game.
 */
class CameraSpaceTest {
	private static final double TOLERANCE = 0.0001D;

	/**
	 * The sides of a camera that looks towards positive Z, which is what a camera with a yaw of
	 * zero does.
	 */
	private static CameraSpace.Basis basis() {
		return new CameraSpace.Basis(new Vec3d(-1.0D, 0.0D, 0.0D), new Vec3d(0.0D, 1.0D, 0.0D),
				new Vec3d(0.0D, 0.0D, 1.0D));
	}

	@Test
	void leavesAThingThatIsInFrontAlone() {
		CameraSpace.Basis basis = basis();

		assertEquals(0.0D, basis.turn(0.0D, 0.0D, 10.0D), TOLERANCE);
	}

	@Test
	void leavesAThingThatIsAtTheSideAlone() {
		CameraSpace.Basis basis = basis();

		assertEquals(0.0D, basis.turn(-10.0D, 0.0D, 0.0D), TOLERANCE);
		assertEquals(0.0D, basis.turn(10.0D, 0.0D, 0.0D), TOLERANCE);
	}

	@Test
	void turnsAThingThatIsBehindAllTheWayRound() {
		CameraSpace.Basis basis = basis();

		// A thing that is straight behind is turned by half a turn.
		assertEquals(180.0D, basis.turn(0.0D, 0.0D, -10.0D), TOLERANCE);

		double[] out = new double[3];
		basis.turn(0.0D, 0.0D, -10.0D, 180.0D, out);

		// It ends up straight in front, at the same distance.
		assertEquals(0.0D, out[0], TOLERANCE);
		assertEquals(0.0D, out[1], TOLERANCE);
		assertEquals(10.0D, out[2], TOLERANCE);
	}

	@Test
	void turnsAThingThatIsBehindLessTheFurtherToTheSideItIs() {
		CameraSpace.Basis basis = basis();

		// A thing that is behind and to the side is turned less than half a turn, so that it
		// moves towards the front without jumping.
		double angle = basis.turn(-10.0D, 0.0D, -10.0D);

		assertTrue(angle > 0.0D && angle < 180.0D, "the thing should be turned part of the way");

		double[] out = new double[3];
		basis.turn(-10.0D, 0.0D, -10.0D, angle, out);

		// It is now in front of the camera, and it is still on the same side.
		assertTrue(out[0] < 0.0D, "the thing should still be on the right of the camera");
		assertTrue(out[2] > 0.0D, "the thing should now be in front of the camera");
	}

	@Test
	void keepsTheDistanceOfAThingThatIsTurned() {
		CameraSpace.Basis basis = basis();

		double[] out = new double[3];
		basis.turn(-10.0D, 4.0D, -10.0D, 90.0D, out);

		double before = Math.sqrt(100.0D + 16.0D + 100.0D);
		double after = Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]);

		assertEquals(before, after, TOLERANCE);
	}

	@Test
	void keepsTheHeightOfAThingThatIsTurned() {
		CameraSpace.Basis basis = basis();

		double[] out = new double[3];
		basis.turn(-10.0D, 4.0D, -10.0D, 90.0D, out);

		assertEquals(4.0D, out[1], TOLERANCE);
	}
}
