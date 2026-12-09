package com.birowo.client.core.config;

import java.util.List;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

/**
 * A setting that stores chosen items by identifier.
 */
public final class ItemListValue extends ConfigValue<List<String>> implements ItemListSetting {
	private static final Gson GSON = new Gson();

	ItemListValue(String key, List<String> defaultValue) {
		super(key, List.copyOf(defaultValue),
				GSON.getAdapter(new TypeToken<List<String>>() { }));
		format(items -> items.size() + (items.size() == 1 ? " item" : " items"));
	}

	@Override
	public List<String> items() {
		return value();
	}

	@Override
	public void items(List<String> items) {
		set(List.copyOf(items));
	}
}
