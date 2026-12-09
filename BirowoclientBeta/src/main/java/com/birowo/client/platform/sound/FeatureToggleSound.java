package com.birowo.client.platform.sound;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.AbstractSoundInstance;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.random.Random;

/**
 * Plays the feature-toggle sound after a feature is toggled by the user.
 */
public final class FeatureToggleSound {
	private static final Logger LOGGER = LoggerFactory.getLogger("BirowoClient/FeatureToggleSound");
	private static final Identifier SOUND = Identifier.of("birowo", "toggle");
	private static final Identifier HOVER_SOUND = Identifier.of("birowo", "module_hover");
	private static boolean warnedMissing;
	private static boolean warnedHoverMissing;

	private FeatureToggleSound() {
	}

	public static void play(boolean enabled) {
		play(SOUND, 1.0F, false);
	}

	public static void playModuleHover() {
		play(HOVER_SOUND, 0.9F, true);
	}

	private static void play(Identifier sound, float volume, boolean hover) {
		MinecraftClient client = MinecraftClient.getInstance();
		SoundManager manager = client.getSoundManager();
		if (manager.get(sound) == null) {
			if (hover ? !warnedHoverMissing : !warnedMissing) {
				LOGGER.warn("The {} sound is missing", hover ? "module-hover" : "feature-toggle");
				if (hover) {
					warnedHoverMissing = true;
				} else {
					warnedMissing = true;
				}
			}
			return;
		}
		manager.play(new UiSound(sound, volume));
	}

	private static final class UiSound extends AbstractSoundInstance {
		private UiSound(Identifier sound, float volume) {
			super(sound, SoundCategory.UI, Random.create());
			this.volume = volume;
			pitch = 1.0F;
			relative = true;
			attenuationType = AttenuationType.NONE;
		}
	}
}
