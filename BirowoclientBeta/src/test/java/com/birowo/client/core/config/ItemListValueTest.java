package com.birowo.client.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;

class ItemListValueTest {
	@Test
	void keepsSelectedItemsAndDisplaysTheirCount() {
		ItemListValue value = ConfigValues.ofItemList("items", List.of());

		value.items(List.of("minecraft:diamond_sword", "minecraft:air"));

		assertEquals(List.of("minecraft:diamond_sword", "minecraft:air"), value.items());
		assertEquals("2 items", value.display());
	}

	@Test
	void selectedItemsSurviveConfigSerialization() {
		ItemListValue written = ConfigValues.ofItemList("items", List.of());
		JsonObject target = new JsonObject();
		written.items(List.of("minecraft:diamond_sword", "minecraft:air"));
		written.write(target);

		ItemListValue read = ConfigValues.ofItemList("items", List.of());

		assertTrue(read.read(target.get("items")));
		assertEquals(List.of("minecraft:diamond_sword", "minecraft:air"), read.items());
	}
}
