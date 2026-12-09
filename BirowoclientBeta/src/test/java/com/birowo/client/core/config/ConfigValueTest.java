package com.birowo.client.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The tests of the slider of a setting.
 */
class ConfigValueTest {
	private enum Mode {
		FIRST,
		SECOND
	}

	@Test
	@DisplayName("a setting without a range is not moved with a slider")
	void withoutARange() {
		ConfigValue<Integer> value = ConfigValues.ofInt("distance", 64);

		assertFalse(value.slider());
		assertEquals(0.0D, value.sliderFraction(), 0.0001D);
		assertFalse(value.slideTo(0.5D));
		assertEquals(64, value.value());
	}

	@Test
	@DisplayName("a hidden setting stays configurable but is omitted from the settings panel")
	void hiddenFromSettings() {
		ConfigValue<Integer> value = ConfigValues.ofInt("layout_x", 64).hideFromSettings();

		assertFalse(value.visibleInSettings());
		assertEquals(64, value.value());
		value.set(128);
		assertEquals(128, value.value());
	}

	@Test
	@DisplayName("a setting can be shown only while its controlling setting is enabled")
	void conditionallyVisible() {
		AtomicBoolean enabled = new AtomicBoolean();
		ConfigValue<Integer> color = ConfigValues.ofColor("color", 0xFF8376FC)
				.visibleWhen(enabled::get);

		assertFalse(color.visibleInSettings());
		enabled.set(true);
		assertTrue(color.visibleInSettings());
	}

	@Test
	@DisplayName("a text setting can be edited without changing other setting types")
	void textCanBeEdited() {
		ConfigValue<String> names = ConfigValues.ofString("names", "Owner");
		ConfigValue<Boolean> enabled = ConfigValues.ofBoolean("enabled", true);

		assertTrue(names.setText("Owner,Admin"));
		assertEquals("Owner,Admin", names.value());
		assertFalse(enabled.setText("false"));
		assertTrue(enabled.value());
	}

	@Test
	@DisplayName("a colour setting can be selected from the palette")
	void colorCanBeSelected() {
		ConfigValue<Integer> color = ConfigValues.ofColor("color", 0x112233);
		ConfigValue<Integer> number = ConfigValues.ofInt("number", 0x112233);

		assertTrue(color.colorSetting());
		color.setColor(0x35C8E8);
		assertEquals(0x35C8E8, color.value());
		assertFalse(number.colorSetting());
	}

	@Test
	@DisplayName("a dropdown can select one of its own enum choices")
	void enumChoiceCanBeSelected() {
		ConfigValue<Mode> mode = ConfigValues.ofEnum("mode", Mode.FIRST);

		assertTrue(mode.enumSetting());
		assertTrue(mode.selectEnum(Mode.SECOND));
		assertEquals(Mode.SECOND, mode.value());
		assertFalse(mode.selectEnum(Thread.State.NEW));
		assertEquals(Mode.SECOND, mode.value());
	}

	@Test
	@DisplayName("a setting with a range is moved with a slider")
	void withARange() {
		ConfigValue<Integer> value = ConfigValues.ofInt("distance", 64, 8, 256);

		assertTrue(value.slider());
		assertEquals((64.0D - 8.0D) / (256.0D - 8.0D), value.sliderFraction(), 0.0001D);

		assertTrue(value.slideTo(0.0D));
		assertEquals(8, value.value());

		assertTrue(value.slideTo(1.0D));
		assertEquals(256, value.value());

		assertFalse(value.slideTo(1.5D));
		assertEquals(256, value.value());
	}

	@Test
	@DisplayName("a setting never leaves its range")
	void neverLeavesItsRange() {
		ConfigValue<Integer> value = ConfigValues.ofInt("distance", 64, 8, 256);

		value.shift(1, 1000);
		assertEquals(256, value.value());

		value.shift(-1, 1000);
		assertEquals(8, value.value());
	}

	@Test
	@DisplayName("a setting with a step moves in steps of that step")
	void movesInSteps() {
		ConfigValue<Integer> value = ConfigValues.ofInt("alpha", 100, 0, 255, 5);

		value.shift(1, 1);
		assertEquals(105, value.value());

		value.shift(-1, 2);
		assertEquals(95, value.value());
	}

	@Test
	@DisplayName("a setting of a fraction moves in steps of a tenth")
	void fractionsMoveInTenths() {
		ConfigValue<Double> value = ConfigValues.ofDouble("fade", 3.0D);

		value.shift(1, 1);
		assertEquals(3.1D, value.value(), 0.0001D);
	}

	@Test
	@DisplayName("a setting of a fraction with a range moves in steps of its own step")
	void fractionsMoveInTheirOwnSteps() {
		ConfigValue<Double> value = ConfigValues.ofDouble("fade", 3.0D, 0.0D, 32.0D, 0.5D);

		value.shift(1, 1);
		assertEquals(3.5D, value.value(), 0.0001D);

		value.slideTo(0.5D);
		assertEquals(16.0D, value.value(), 0.0001D);
	}
}
