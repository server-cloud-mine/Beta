package com.birowo.client.features.render;

public enum TargetMode {
	GHOST("Ghost"),
	SQUARE("Square");

	private final String displayName;

	TargetMode(String displayName) {
		this.displayName = displayName;
	}

	public String displayName() {
		return displayName;
	}
}
