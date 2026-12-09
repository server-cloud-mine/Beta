package com.birowo.client.platform.keybind;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;

import com.birowo.client.core.keybind.KeyBind;

/**
 * A {@link KeyBind} backed by a Minecraft key binding.
 */
public final class MinecraftKeyBind implements KeyBind {
	private final String id;
	private final KeyBinding binding;
	private final Runnable action;

	MinecraftKeyBind(String id, KeyBinding binding, Runnable action) {
		this.id = id;
		this.binding = binding;
		this.action = action;
	}

	@Override
	public String id() {
		return id;
	}

	String displayName() {
		return binding.getBoundKeyLocalizedText().getString();
	}

	void setKey(InputUtil.Key key) {
		binding.setBoundKey(key);
		KeyBinding.updateKeysByCode();
		MinecraftClient.getInstance().options.write();
	}

	/**
	 * @return whether the key was pressed since the last call, consuming the press
	 */
	boolean wasPressed() {
		return binding.wasPressed();
	}

	boolean isDown() {
		return binding.isPressed();
	}

	/**
	 * Runs the action bound to this key.
	 */
	void press() {
		if (action != null) {
			action.run();
		}
	}
}
