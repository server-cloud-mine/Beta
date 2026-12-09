package com.birowo.client.features.misc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.MutableText;
import net.minecraft.text.PlainTextContent;
import net.minecraft.text.Text;
import net.minecraft.text.TextContent;
import net.minecraft.text.TranslatableTextContent;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

/**
 * Replaces the player's name and, optionally, other player names in rendered text.
 */
public final class NameProtectFeature extends Feature {
	private static volatile NameProtectFeature instance;

	private final ConfigValue<String> alias = setting(ConfigValues.ofString("alias", "You"));
	private final ConfigValue<Boolean> hideOthers = setting(ConfigValues.ofBoolean("hide_others", false));
	private final ConfigValue<Boolean> hideFriends = setting(ConfigValues.ofBoolean("hide_friends", false));
	private final ConfigValue<String> friendNames = setting(ConfigValues.ofString("friend_names", ""));
	private volatile Map<String, String> replacements = Map.of();

	public NameProtectFeature() {
		super("nameprotect", "Name Protect", "Hides player names in chat and on-screen text.",
				FeatureCategory.MISC);
		instance = this;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		String username = client.getSession().getUsername();
		if (username == null || username.isBlank()) {
			replacements = Map.of();
			return;
		}

		Map<String, String> names = new LinkedHashMap<>();
		String shownAlias = alias.value().isBlank() ? "You" : alias.value();
		names.put(username, shownAlias);

		if (hideFriends.value()) {
			TreeSet<String> friends = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
			for (String name : friendNames.value().split(",")) {
				String friend = name.trim();
				if (!friend.isEmpty() && !friend.equalsIgnoreCase(username)) {
					friends.add(friend);
				}
			}

			int number = 1;
			for (String friend : friends) {
				names.put(friend, "Friend" + number++);
			}
		}

		if (hideOthers.value()) {
			TreeSet<String> players = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
			if (client.getNetworkHandler() != null) {
				for (PlayerListEntry entry : client.getNetworkHandler().getPlayerList()) {
					if (entry != null && entry.getProfile() != null) {
						players.add(entry.getProfile().name());
					}
				}
			}
			if (client.world != null) {
				client.world.getPlayers().forEach(player -> players.add(player.getGameProfile().name()));
			}

			int number = 1;
			for (String player : players) {
				if (!alreadyHidden(names, player)) {
					names.put(player, "Player" + number++);
				}
			}
		}

		replacements = Collections.unmodifiableMap(names);
	}

	/**
	 * Replaces player names in a text tree without losing its styles or translations.
	 */
	public static Text protect(Text text) {
		NameProtectFeature feature = instance;
		if (text == null || feature == null || !feature.enabled()) {
			return text;
		}

		Map<String, String> names = feature.replacements;
		if (names.isEmpty()) {
			return text;
		}

		return rewrite(text, names);
	}

	/**
	 * Replaces whole player-name tokens, preferring longer names when one contains another.
	 */
	static String replaceNames(String text, Map<String, String> replacements) {
		List<Map.Entry<String, String>> ordered = new ArrayList<>(replacements.entrySet());
		ordered.sort(Comparator.<Map.Entry<String, String>>comparingInt(entry -> entry.getKey().length())
				.reversed());

		String result = text;
		for (Map.Entry<String, String> entry : ordered) {
			result = replaceWholeName(result, entry.getKey(), entry.getValue());
		}
		return result;
	}

	private static Text rewrite(Text text, Map<String, String> names) {
		TextContent content = text.getContent();
		TextContent rewritten = rewriteContent(content, names);
		MutableText result = MutableText.of(rewritten).setStyle(text.getStyle());

		for (Text sibling : text.getSiblings()) {
			result.append(rewrite(sibling, names));
		}

		return result;
	}

	private static TextContent rewriteContent(TextContent content, Map<String, String> names) {
		if (content instanceof PlainTextContent plain) {
			String replaced = replaceNames(plain.string(), names);
			return replaced.equals(plain.string()) ? content : PlainTextContent.of(replaced);
		}

		if (content instanceof TranslatableTextContent translated) {
			Object[] args = translated.getArgs();
			if (args == null || args.length == 0) {
				return content;
			}

			Object[] rewritten = null;
			for (int index = 0; index < args.length; index++) {
				Object value = args[index];
				Object replacement = value;
				if (value instanceof Text argument) {
					replacement = rewrite(argument, names);
				} else if (value instanceof String string) {
					replacement = replaceNames(string, names);
				}

				if (replacement != value) {
					if (rewritten == null) {
						rewritten = args.clone();
					}
					rewritten[index] = replacement;
				}
			}

			return rewritten == null ? content
					: new TranslatableTextContent(translated.getKey(), translated.getFallback(), rewritten);
		}

		return content;
	}

	private static String replaceWholeName(String text, String name, String replacement) {
		if (name.isEmpty()) {
			return text;
		}

		String lowerText = text.toLowerCase(Locale.ROOT);
		String lowerName = name.toLowerCase(Locale.ROOT);
		StringBuilder output = null;
		int copiedThrough = 0;

		for (int found = lowerText.indexOf(lowerName); found >= 0;
				found = lowerText.indexOf(lowerName, found + lowerName.length())) {
			int end = found + name.length();
			boolean leftBoundary = found == 0 || !isNameCharacter(text.charAt(found - 1));
			boolean rightBoundary = end == text.length() || !isNameCharacter(text.charAt(end));
			if (!leftBoundary || !rightBoundary) {
				continue;
			}

			if (output == null) {
				output = new StringBuilder(text.length() + replacement.length());
			}
			output.append(text, copiedThrough, found).append(replacement);
			copiedThrough = end;
		}

		if (output == null) {
			return text;
		}

		return output.append(text, copiedThrough, text.length()).toString();
	}

	private static boolean isNameCharacter(char value) {
		return Character.isLetterOrDigit(value) || value == '_';
	}

	private static boolean alreadyHidden(Map<String, String> names, String player) {
		return names.keySet().stream().anyMatch(name -> name.equalsIgnoreCase(player));
	}
}
