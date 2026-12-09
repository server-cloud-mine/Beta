package com.birowo.client.core.config;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.TypeAdapter;

/**
 * A single typed, serializable setting of a feature.
 *
 * <p>A value is always present: reading a malformed value from disk leaves the default in place
 * rather than propagating the error, so a corrupt config can never prevent the client from
 * starting.
 *
 * @param <T> the type of the value
 */
public class ConfigValue<T> {
	private final String key;
	private final T defaultValue;
	private final TypeAdapter<T> adapter;

	private T value;
	private Function<T, String> formatter;
	private BooleanSupplier visibilityCondition = () -> true;
	private boolean color;
	private boolean visibleInSettings = true;

	/**
	 * The smallest value the setting may take, or {@code null} when it may not be moved with a
	 * slider.
	 */
	private Double minimum;

	/**
	 * The greatest value the setting may take.
	 */
	private Double maximum;

	/**
	 * How far the value moves at a time when it is moved with a slider or with the arrow keys.
	 */
	private Double step = 1.0D;

	ConfigValue(String key, T defaultValue, TypeAdapter<T> adapter) {
		this.key = Objects.requireNonNull(key, "key");
		this.defaultValue = Objects.requireNonNull(defaultValue, "defaultValue");
		this.adapter = Objects.requireNonNull(adapter, "adapter");
		this.value = defaultValue;
	}

	/**
	 * Gives the setting a range, so that it can be moved with a slider.
	 *
	 * <p>A setting without a range is moved in steps of one, which is what a number without a
	 * range means. A setting with a range is moved in steps of the step that is given, and it may
	 * never leave the range.
	 *
	 * @param minimum the smallest value the setting may take
	 * @param maximum the greatest value the setting may take
	 * @param step    how far the value moves at a time
	 * @return the same instance, for chaining
	 */
	public ConfigValue<T> range(double minimum, double maximum, double step) {
		this.minimum = Math.min(minimum, maximum);
		this.maximum = Math.max(minimum, maximum);
		this.step = step <= 0.0D ? 1.0D : step;
		return this;
	}

	/**
	 * @return whether the setting is moved with a slider
	 */
	public boolean slider() {
		return minimum != null && value instanceof Number;
	}

	/**
	 * @return where the value of the setting sits within its range, between zero and one
	 */
	public double sliderFraction() {
		if (!slider()) {
			return 0.0D;
		}

		double span = maximum - minimum;

		if (span <= 0.0D) {
			return 0.0D;
		}

		return Math.min(1.0D, Math.max(0.0D, (number() - minimum) / span));
	}

	/**
	 * Moves the value to the place the slider is at.
	 *
	 * @param fraction where along the slider the value is, between zero and one
	 * @return whether the value changed
	 */
	@SuppressWarnings("unchecked")
	public boolean slideTo(double fraction) {
		if (!slider()) {
			return false;
		}

		double clamped = Math.min(1.0D, Math.max(0.0D, fraction));
		double raw = minimum + clamped * (maximum - minimum);
		double steps = Math.round((raw - minimum) / step);
		double wanted = minimum + steps * step;
		wanted = Math.min(maximum, Math.max(minimum, wanted));

		if (value instanceof Integer) {
			int number = (int) Math.round(wanted);
			boolean changed = number != (Integer) value;

			set((T) Integer.valueOf(number));
			return changed;
		}

		double number = Math.round(wanted * 1000.0D) / 1000.0D;
		boolean changed = Math.abs(number - (Double) value) > 0.0000001D;

		set((T) Double.valueOf(number));
		return changed;
	}

	/**
	 * @return the value of the setting as a number, or zero when it is not a number
	 */
	private double number() {
		return value instanceof Number number ? number.doubleValue() : 0.0D;
	}

	/**
	 * @return the key this value is stored under in the config file
	 */
	public String key() {
		return key;
	}

	/**
	 * Hides this value from the interactive settings panel while keeping it configurable and
	 * persistent through the normal config store.
	 */
	public ConfigValue<T> hideFromSettings() {
		visibleInSettings = false;
		return this;
	}

	/**
	 * Shows this value in the settings panel only while the condition is true.
	 */
	public ConfigValue<T> visibleWhen(BooleanSupplier condition) {
		visibilityCondition = Objects.requireNonNull(condition, "condition");
		return this;
	}

	public boolean visibleInSettings() {
		return visibleInSettings && visibilityCondition.getAsBoolean();
	}

	/**
	 * @return the current value
	 */
	public T value() {
		return value;
	}

	/**
	 * Sets the value.
	 *
	 * @param value the new value, never {@code null}
	 */
	public void set(T value) {
		this.value = Objects.requireNonNull(value, "value");
	}

	/**
	 * Marks this integer setting as a colour so the interface can present a palette.
	 */
	public void markAsColor() {
		if (!(value instanceof Integer)) {
			throw new IllegalStateException("A colour setting must contain an integer");
		}
		color = true;
	}

	public boolean colorSetting() {
		return color;
	}

	public boolean enumSetting() {
		return value instanceof Enum<?>;
	}

	@SuppressWarnings("unchecked")
	public void setColor(int value) {
		if (!color) {
			throw new IllegalStateException("This setting is not a colour");
		}
		set((T) Integer.valueOf(value));
	}

	@SuppressWarnings("unchecked")
	public boolean selectEnum(Enum<?> selection) {
		if (!(value instanceof Enum<?> current)
				|| selection == null || selection.getDeclaringClass() != current.getDeclaringClass()) {
			return false;
		}
		set((T) selection);
		return true;
	}

	/**
	 * Replaces the value when this setting contains text.
	 *
	 * @param text the new text
	 * @return whether this setting is a text value
	 */
	@SuppressWarnings("unchecked")
	public boolean setText(String text) {
		if (!(value instanceof String)) {
			return false;
		}

		set((T) Objects.requireNonNull(text, "text"));
		return true;
	}

	/**
	 * Sets the way the value is written for the reader of the interface.
	 *
	 * @param formatter the formatter, or {@code null} to show the value as it is
	 */
	public void format(Function<T, String> formatter) {
		this.formatter = formatter;
	}

	/**
	 * @return the value as it is shown in the settings of the interface
	 */
	public String display() {
		return formatter == null ? String.valueOf(value) : formatter.apply(value);
	}

	/**
	 * Writes this value into the given JSON object.
	 *
	 * @param target the object to write into
	 */
	void write(JsonObject target) {
		JsonElement encoded;

		try {
			encoded = adapter.toJsonTree(value);
		} catch (RuntimeException e) {
			// A value the adapter cannot encode must not cost the user their whole config file.
			encoded = adapter.toJsonTree(defaultValue);
		}

		target.add(key, encoded);
	}

	/**
	 * Moves the value one step in the given direction.
	 *
	 * <p>Booleans turn on and off, numbers move by one step and enumerations move to the next or
	 * the previous constant. A value that has no meaningful direction, such as a string, is left
	 * alone.
	 *
	 * @param direction the direction to move the value in; positive moves forward
	 * @return whether the value changed
	 */
	public boolean shift(int direction) {
		return shift(direction, 1);
	}

	/**
	 * Moves the value by the given number of steps in the given direction.
	 *
	 * @param direction the direction to move the value in; positive moves forward
	 * @param steps     the number of steps to move the value by
	 * @return whether the value changed
	 */
	@SuppressWarnings("unchecked")
	public boolean shift(int direction, int steps) {
		Object current = value;

		if (current instanceof Boolean flag) {
			set((T) (direction > 0 ? Boolean.TRUE : Boolean.FALSE));
			return true;
		}

		if (current instanceof Integer number) {
			int moved = minimum == null ? number + direction * steps : clampToRange(number + direction * steps * step);

			set((T) Integer.valueOf(moved));
			return true;
		}

		if (current instanceof Double number) {
			double moved = minimum == null
					? number + direction * steps * 0.1D
					: Math.min(maximum, Math.max(minimum, number + direction * steps * step));

			set((T) Double.valueOf(Math.round(moved * 1000.0D) / 1000.0D));
			return true;
		}

		if (current instanceof Enum<?> constant) {
			Object[] constants = constant.getDeclaringClass().getEnumConstants();
			int index = Math.floorMod(constant.ordinal() + direction * steps, constants.length);
			set((T) constants[index]);
			return true;
		}

		return false;
	}

	/**
	 * Keeps a number within the range of the setting.
	 *
	 * @param number the number to keep within the range
	 * @return the number, moved into the range
	 */
	private int clampToRange(double number) {
		if (minimum == null) {
			return (int) number;
		}

		return (int) Math.round(Math.min(maximum, Math.max(minimum, number)));
	}

	/**
	 * Reads this value from the given JSON element, keeping the current value if the element does
	 * not match the expected type.
	 *
	 * @param element the element to read
	 * @return {@code true} if the element was applied
	 */
	boolean read(JsonElement element) {
		T parsed;

		try {
			parsed = adapter.fromJsonTree(element);
		} catch (RuntimeException e) {
			return false;
		}

		if (parsed == null) {
			return false;
		}

		this.value = parsed;
		return true;
	}
}
