package com.birowo.client.features.render;

import java.util.Locale;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;

/**
 * Registers one of a finder feature's settings in the normal feature configuration.
 */
final class FeatureSetting<T> {
	private final ConfigValue<T> value;

	private FeatureSetting(ConfigValue<T> value) {
		this.value = value;
	}

	static FeatureSetting<Boolean> bool(Feature feature, String name, boolean defaultValue) {
		return new FeatureSetting<>(feature.settings().register(
				ConfigValues.ofBoolean(key(name), defaultValue)));
	}

	static FeatureSetting<Integer> integer(Feature feature, String name, int defaultValue,
			int minimum, int maximum) {
		return new FeatureSetting<>(feature.settings().register(
				ConfigValues.ofInt(key(name), defaultValue, minimum, maximum)));
	}

	static FeatureSetting<Double> decimal(Feature feature, String name, double defaultValue,
			double minimum, double maximum, double step) {
		return new FeatureSetting<>(feature.settings().register(
				ConfigValues.ofDouble(key(name), defaultValue, minimum, maximum, step)));
	}

	static <E extends Enum<E>> FeatureSetting<E> choice(Feature feature, String name, E defaultValue) {
		return new FeatureSetting<>(feature.settings().register(
				ConfigValues.ofEnum(key(name), defaultValue)));
	}

	T getValue() {
		return value.value();
	}

	boolean isEnabled() {
		return Boolean.TRUE.equals(value.value());
	}

	String getCurrentOption() {
		Object selected = value.value();
		return selected instanceof Enum<?> option ? option.name() : String.valueOf(selected);
	}

	private static String key(String name) {
		return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
	}
}
