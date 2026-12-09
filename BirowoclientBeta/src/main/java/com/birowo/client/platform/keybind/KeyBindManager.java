package com.birowo.client.platform.keybind;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;

import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.keybind.KeyBind;
import com.birowo.client.core.keybind.KeyBindFactory;
import com.birowo.client.platform.sound.FeatureToggleSound;

/**
 * Creates Minecraft key bindings and dispatches their press events.
 *
 * <p>The manager is the single owner of every binding it creates. Presses are consumed here, once
 * per tick, so a feature can never steal a press from the action it registered.
 */
public final class KeyBindManager implements KeyBindFactory {
	private final KeyBinding.Category category;
	private final List<MinecraftKeyBind> bindings = new ArrayList<>();
	private final Map<String, MinecraftKeyBind> featureBindings = new HashMap<>();
	private final Map<String, MinecraftKeyBind> bindingsById = new HashMap<>();

	/**
	 * @param categoryPath the path of the key bind category, relative to the {@code birowo}
	 *                     namespace
	 */
	public KeyBindManager(String categoryPath) {
		this.category = KeyBinding.Category.create(Identifier.of("birowo", categoryPath));
	}

	@Override
	public KeyBind bind(String id, String translationKey, int defaultKeyCode, Runnable onPressed) {
		return register(id, translationKey, defaultKeyCode, onPressed);
	}

	public void bindHold(String id, String translationKey, int defaultKeyCode) {
		register(id, translationKey, defaultKeyCode, null);
	}

	public void bindFeature(Feature feature, int defaultKeyCode) {
		MinecraftKeyBind keyBind = register("toggle_" + feature.id(),
				"key.birowo.toggle." + feature.id(), defaultKeyCode, () -> {
					feature.toggle();
					FeatureToggleSound.play(feature.enabled());
				});
		featureBindings.put(feature.id(), keyBind);
	}

	public String featureBindingName(Feature feature) {
		MinecraftKeyBind binding = featureBindings.get(feature.id());
		return binding == null ? "Unbound" : binding.displayName();
	}

	public boolean hasFeatureBinding(Feature feature) {
		return featureBindings.containsKey(feature.id());
	}

	public boolean isDown(String id) {
		MinecraftKeyBind binding = bindingsById.get(id);
		return binding != null && binding.isDown();
	}

	public void bindFeatureKey(Feature feature, KeyInput input) {
		MinecraftKeyBind binding = featureBindings.get(feature.id());
		if (binding != null) {
			binding.setKey(InputUtil.fromKeyCode(input));
		}
	}

	public void bindFeatureMouse(Feature feature, int button) {
		MinecraftKeyBind binding = featureBindings.get(feature.id());
		if (binding != null) {
			binding.setKey(InputUtil.Type.MOUSE.createFromCode(button));
		}
	}

	public void clearFeatureBinding(Feature feature) {
		MinecraftKeyBind binding = featureBindings.get(feature.id());
		if (binding != null) {
			binding.setKey(InputUtil.UNKNOWN_KEY);
		}
	}

	private MinecraftKeyBind register(String id, String translationKey, int defaultKeyCode, Runnable onPressed) {
		KeyBinding binding = new KeyBinding(translationKey, defaultKeyCode, category);
		KeyBindingHelper.registerKeyBinding(binding);

		MinecraftKeyBind keyBind = new MinecraftKeyBind(id, binding, onPressed);
		bindings.add(keyBind);
		bindingsById.put(id, keyBind);
		return keyBind;
	}

	/**
	 * Dispatches the press of every binding that was pressed since the last tick.
	 */
	public void onTick() {
		for (MinecraftKeyBind binding : bindings) {
			if (binding.wasPressed()) {
				binding.press();
			}
		}
	}
}
