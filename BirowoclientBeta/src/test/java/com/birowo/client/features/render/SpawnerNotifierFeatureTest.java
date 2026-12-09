package com.birowo.client.features.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SpawnerNotifierFeatureTest {
	@Test
	void formatsCommonSpawnerEntityIdsForLabels() {
		assertEquals("Iron Golem", SpawnerNotifierFeature.formatMobId("iron_golem"));
		assertEquals("Zombie", SpawnerNotifierFeature.formatMobId("zombie"));
		assertEquals("Pig", SpawnerNotifierFeature.formatMobId("pig"));
		assertEquals("Skeleton", SpawnerNotifierFeature.formatMobId("skeleton"));
	}
}
