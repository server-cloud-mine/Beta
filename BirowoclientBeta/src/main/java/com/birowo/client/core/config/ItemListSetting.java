package com.birowo.client.core.config;

import java.util.List;

/**
 * A setting that holds the identifiers of the chosen items.
 */
public interface ItemListSetting {
	List<String> items();

	void items(List<String> items);
}
