package com.birowo.client.features.render;

/**
 * The part of a player that a line points at.
 *
 * <p>The head is the part of a player that is worth aiming at, so a line points at it by
 * default. The middle of the body and the feet are there for the times when the whole of a
 * player is of interest.
 */
public enum PlayerTarget {
	/**
	 * The head of the player, which is where the eyes are.
	 */
	HEAD("Head"),

	/**
	 * The middle of the player.
	 */
	BODY("Body"),

	/**
	 * The feet of the player.
	 */
	FEET("Feet");

	private final String displayName;

	PlayerTarget(String displayName) {
		this.displayName = displayName;
	}

	/**
	 * @return the label shown in the interface
	 */
	public String displayName() {
		return displayName;
	}
}
