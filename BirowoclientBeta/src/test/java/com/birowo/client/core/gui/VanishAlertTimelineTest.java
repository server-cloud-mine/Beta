package com.birowo.client.core.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class VanishAlertTimelineTest {
	private final VanishAlertTimeline timeline = new VanishAlertTimeline();

	@Test
	void revealsTheHeadAndOverlapsTheWarningNearTheEnd() {
		assertEquals(1.5D, VanishAlertTimeline.HEAD_END);
		VanishAlertTimeline.Frame frame = timeline.frameAt(0.5D);
		VanishAlertTimeline.Frame impact = timeline.frameAt(0.1D);
		VanishAlertTimeline.Frame overlap = timeline.frameAt(1.4D);
		VanishAlertTimeline.Frame settled = timeline.frameAt(VanishAlertTimeline.HEAD_END);

		assertEquals(20.0D / 47.0D, frame.headScale());
		assertTrue(frame.headAlpha() > 0.0D);
		assertEquals(0.0D, frame.shakeAmount());
		assertTrue(impact.impactAlpha() > 0.0D);
		assertTrue(impact.shakeAmount() > 0.0D);
		assertTrue(overlap.headAlpha() > 0.0D);
		assertTrue(overlap.watchingAlpha() > 0.0D);
		assertEquals(0.0D, settled.headAlpha());
		assertEquals(0.0D, settled.shakeAmount());
		assertEquals(0.0D, frame.watchingAlpha());
		assertEquals(0.0D, frame.goodLuckAlpha());
	}

	@Test
	void showsWatchingMessageBeforeGoodLuck() {
		VanishAlertTimeline.Frame headReveal = timeline.frameAt(1.5D);
		VanishAlertTimeline.Frame watching = timeline.frameAt(2.0D);
		VanishAlertTimeline.Frame transition = timeline.frameAt(4.5D);
		VanishAlertTimeline.Frame goodLuck = timeline.frameAt(5.2D);

		assertEquals(0.0D, headReveal.headAlpha());
		assertTrue(headReveal.watchingAlpha() > 0.0D);
		assertTrue(watching.watchingAlpha() > 0.0D);
		assertEquals(0.0D, watching.goodLuckAlpha());
		assertEquals(0.0D, transition.watchingAlpha());
		assertEquals(0.0D, transition.goodLuckAlpha());
		assertEquals(0.0D, goodLuck.watchingAlpha());
		assertTrue(goodLuck.goodLuckAlpha() > 0.0D);
	}

	@Test
	void fadesTheAlertOutAtTheEnd() {
		VanishAlertTimeline.Frame fading = timeline.frameAt(8.0D);
		VanishAlertTimeline.Frame finished = timeline.frameAt(VanishAlertTimeline.END);

		assertEquals(0.0D, fading.headAlpha());
		assertTrue(fading.goodLuckAlpha() > 0.0D && fading.goodLuckAlpha() < 1.0D);
		assertFalse(fading.finished());
		assertEquals(0.0D, finished.headAlpha());
		assertEquals(0.0D, finished.goodLuckAlpha());
		assertTrue(finished.finished());
	}

	@Test
	void movesThePlayerHeadFromAboveTheScreenToBelowIt() {
		double headSize = 400.0D;
		double screenHeight = 720.0D;

		assertEquals(-headSize, timeline.headY(0.0D, headSize, screenHeight));
		assertTrue(timeline.headY(0.75D, headSize, screenHeight) > 0.0D);
		assertEquals(screenHeight, timeline.headY(VanishAlertTimeline.HEAD_END, headSize, screenHeight));
	}

	@Test
	void spiralsTheHeadInwardWhileItFalls() {
		double headSize = 400.0D;
		double screenWidth = 1280.0D;
		double centerX = screenWidth / 2.0D;

		assertTrue(timeline.headX(0.0D, headSize, screenWidth) < centerX);
		assertTrue(timeline.headX(0.3D, headSize, screenWidth) > centerX);
		assertEquals(centerX, timeline.headX(VanishAlertTimeline.HEAD_END, headSize, screenWidth));
	}

	@Test
	void alertPhasesNeverOverlap() {
		for (double elapsed = 0.0D; elapsed < VanishAlertTimeline.END; elapsed += 0.01D) {
			VanishAlertTimeline.Frame frame = timeline.frameAt(elapsed);

			assertFalse(frame.headAlpha() > 0.0D && frame.goodLuckAlpha() > 0.0D);
			assertFalse(frame.watchingAlpha() > 0.0D && frame.goodLuckAlpha() > 0.0D);
			assertFalse(frame.phase() == VanishAlertTimeline.Phase.WARNING && frame.goodLuckAlpha() > 0.0D);
			assertFalse(frame.phase() == VanishAlertTimeline.Phase.GOOD_LUCK && frame.watchingAlpha() > 0.0D);
		}
	}
}