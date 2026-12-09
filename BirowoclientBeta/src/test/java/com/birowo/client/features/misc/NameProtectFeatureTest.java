package com.birowo.client.features.misc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

class NameProtectFeatureTest {
	@Test
	void replacesWholeNamesWithoutChangingCaseSensitivity() {
		assertEquals("Hello You and Player1!",
				NameProtectFeature.replaceNames("Hello Steve and Alex!", Map.of("Steve", "You", "Alex", "Player1")));
		assertEquals("Steve123 joined", NameProtectFeature.replaceNames("Steve123 joined", Map.of("Steve", "You")));
	}

	@Test
	void replacesLongerOverlappingNamesFirst() {
		assertEquals("Player2, Player1 watched",
				NameProtectFeature.replaceNames("Alex joined, Alex watched",
						Map.of("Alex", "Player1", "Alex joined", "Player2")));
	}
}
