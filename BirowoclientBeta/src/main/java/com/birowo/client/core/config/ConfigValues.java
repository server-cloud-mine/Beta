package com.birowo.client.core.config;

import java.util.List;

import com.google.gson.Gson;
import com.google.gson.TypeAdapter;

/**
 * Factory methods for the setting types a feature can declare.
 *
 * <p>The set of types is deliberately small and fixed: a feature setting is a boolean, a number, a
 * string or an enum choice. Anything richer belongs in feature state, not in the config file.
 */
public final class ConfigValues {
	private static final Gson GSON = new Gson();

	private ConfigValues() {
	}

	/**
	 * @param key          the config key
	 * @param defaultValue the value used when the key is absent
	 * @return a boolean setting
	 */
	public static ConfigValue<Boolean> ofBoolean(String key, boolean defaultValue) {
		return new ConfigValue<>(key, defaultValue, GSON.getAdapter(Boolean.class));
	}

	/**
	 * @param key          the config key
	 * @param defaultValue the value used when the key is absent
	 * @return an integer setting
	 */
	public static ConfigValue<Integer> ofInt(String key, int defaultValue) {
		return new ConfigValue<>(key, defaultValue, GSON.getAdapter(Integer.class));
	}

	/**
	 * An integer setting that is moved with a slider.
	 *
	 * @param key          the config key
	 * @param defaultValue the value used when the key is absent
	 * @param minimum      the smallest value the setting may take
	 * @param maximum      the greatest value the setting may take
	 * @return an integer setting with a range
	 */
	public static ConfigValue<Integer> ofInt(String key, int defaultValue, int minimum, int maximum) {
		return new ConfigValue<>(key, defaultValue, GSON.getAdapter(Integer.class)).range(minimum, maximum, 1.0D);
	}

	/**
	 * An integer setting that is moved with a slider, in steps of more than one.
	 *
	 * @param key          the config key
	 * @param defaultValue the value used when the key is absent
	 * @param minimum      the smallest value the setting may take
	 * @param maximum      the greatest value the setting may take
	 * @param step         how far the value moves at a time
	 * @return an integer setting with a range
	 */
	public static ConfigValue<Integer> ofInt(String key, int defaultValue, int minimum, int maximum, int step) {
		return new ConfigValue<>(key, defaultValue, GSON.getAdapter(Integer.class)).range(minimum, maximum, step);
	}

	/**
	 * A colour setting.
	 *
	 * <p>The colour is stored as an integer with an alpha channel, but it is shown as the six
	 * hexadecimal digits a person can read.
	 *
	 * @param key          the config key
	 * @param defaultValue the colour used when the key is absent, as an ARGB value
	 * @return a colour setting
	 */
	public static ConfigValue<Integer> ofColor(String key, int defaultValue) {
		ConfigValue<Integer> value = new ConfigValue<>(key, defaultValue, GSON.getAdapter(Integer.class));
		value.markAsColor();
		value.format(color -> String.format("#%06X", color & 0xFFFFFF));
		return value;
	}

	/**
	 * @param key          the config key
	 * @param defaultValue the value used when the key is absent
	 * @return a floating-point setting
	 */
	public static ConfigValue<Double> ofDouble(String key, double defaultValue) {
		return new ConfigValue<>(key, defaultValue, GSON.getAdapter(Double.class));
	}

	/**
	 * A floating-point setting that is moved with a slider.
	 *
	 * @param key          the config key
	 * @param defaultValue the value used when the key is absent
	 * @param minimum      the smallest value the setting may take
	 * @param maximum      the greatest value the setting may take
	 * @param step         how far the value moves at a time
	 * @return a floating-point setting with a range
	 */
	public static ConfigValue<Double> ofDouble(String key, double defaultValue, double minimum, double maximum,
			double step) {
		return new ConfigValue<>(key, defaultValue, GSON.getAdapter(Double.class)).range(minimum, maximum, step);
	}

	/**
	 * A list of items, stored by identifier and edited in the item picker.
	 *
	 * @param key          the config key
	 * @param defaultValue the identifiers of the items chosen when the key is absent
	 * @return a list of items
	 */
	public static ItemListValue ofItemList(String key, List<String> defaultValue) {
		return new ItemListValue(key, defaultValue);
	}

	/**
	 * @param key          the config key
	 * @param defaultValue the value used when the key is absent
	 * @return a string setting
	 */
	public static ConfigValue<String> ofString(String key, String defaultValue) {
		return new ConfigValue<>(key, defaultValue, GSON.getAdapter(String.class));
	}

	/**
	 * @param key          the config key
	 * @param defaultValue the value used when the key is absent
	 * @param <E>          the enum type
	 * @return an enum setting, stored by constant name
	 */
	public static <E extends Enum<E>> ConfigValue<E> ofEnum(String key, E defaultValue) {
		@SuppressWarnings("unchecked")
		Class<E> type = (Class<E>) defaultValue.getDeclaringClass();
		TypeAdapter<E> adapter = GSON.getAdapter(type);
		return new ConfigValue<>(key, defaultValue, adapter);
	}
}
