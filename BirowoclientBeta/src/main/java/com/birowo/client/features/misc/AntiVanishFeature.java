package com.birowo.client.features.misc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.concurrent.ConcurrentHashMap;

import org.joml.Matrix3x2fStack;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.gui.GuiColors;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.core.gui.VanishAlertTimeline;
import com.birowo.client.platform.render.HudRenderable;
import com.birowo.client.platform.screen.GuiShapes;

/**
 * Tracks configured players that appear as spectators or invisible and alerts on each new detection.
 */
public final class AntiVanishFeature extends Feature implements HudRenderable {
	private static final long GONE_GRACE_NANOS = 3_000_000_000L;
	private static final long GONE_HISTORY_NANOS = 15_000_000_000L;
	private static final long VANISH_CONFIRM_NANOS = 1_000_000_000L;
	private static final long TAB_HIDE_CONFIRM_NANOS = 1_000_000_000L;
	private static final long DEPARTURE_GRACE_NANOS = 5_000_000_000L;
	private static final float HEAD_SKIN_SCALE = 20.0F / 47.0F;
	private static final int TRACKER_WIDTH = 224;
	private static final int TRACKER_ROW_HEIGHT = 15;
	private static final int TRACKER_PADDING = 8;

	private final ConfigValue<String> playerNames = setting(ConfigValues.ofString("player_names", "Owner,Admin"));
	private final ConfigValue<Boolean> detectSpectators = setting(ConfigValues.ofBoolean("detect_spectators", true));
	private final ConfigValue<Boolean> detectInvisible = setting(ConfigValues.ofBoolean("detect_invisible", true));
	private final ConfigValue<Boolean> detectVanish = setting(ConfigValues.ofBoolean("detect_vanish", true));
	private final ConfigValue<Integer> maxDistance = setting(ConfigValues.ofInt("max_distance", 64, 0, 256));

	private final Map<String, TrackedPlayer> trackedPlayers = new HashMap<>();
	private final Map<UUID, KnownPlayer> knownPlayers = new HashMap<>();
	private static final Map<UUID, PendingTabHide> pendingTabHides = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> packetDepartures = new ConcurrentHashMap<>();
	private final ArrayDeque<Alert> alertQueue = new ArrayDeque<>();
	private final VanishAlertTimeline alertTimeline = new VanishAlertTimeline();

	private ClientWorld observedWorld;
	private ClientPlayNetworkHandler observedHandler;
	private Alert activeAlert;
	private long alertStartedNanos;
	private PlayerEntityModel playerHeadModel;

	public AntiVanishFeature() {
		super("antivanish", "Anti-Vanish", "Warns when configured players appear as spectator, invisible, or vanished.",
				FeatureCategory.MISC);
		maxDistance.format(value -> value == 0 ? "Off (unlimited)" : value + " blocks");
		playerNames.format(value -> {
			int count = parseNames(value).size();
			return count == 0 ? "None selected" : count + (count == 1 ? " player" : " players");
		});
	}

	public ConfigValue<String> playerNamesSetting() {
		return playerNames;
	}

	public String configuredPlayerNames() {
		return playerNames.value();
	}

	public void setConfiguredPlayerNames(String names) {
		if (!playerNames.setText(names)) {
			throw new IllegalStateException("Anti-Vanish player names setting is not text");
		}
	}

	public static void observePlayerListPacket(net.minecraft.network.packet.s2c.play.PlayerListS2CPacket packet) {
		if (packet == null) {
			return;
		}

		if (packet.getActions().contains(net.minecraft.network.packet.s2c.play.PlayerListS2CPacket.Action.UPDATE_LISTED)) {
			long now = System.nanoTime();
			for (net.minecraft.network.packet.s2c.play.PlayerListS2CPacket.Entry entry : packet.getEntries()) {
				if (entry != null && !entry.listed()) {
					String name = entry.profile() == null ? null : entry.profile().name();
					if (name != null && !name.isBlank()) {
						pendingTabHides.putIfAbsent(entry.profileId(), new PendingTabHide(name, now));
					}
				} else if (entry != null && entry.listed()) {
					pendingTabHides.remove(entry.profileId());
				}
			}
		}
	}

	public static void observePlayerRemovePacket(net.minecraft.network.packet.s2c.play.PlayerRemoveS2CPacket packet) {
		if (packet == null) {
			return;
		}

		long until = System.nanoTime() + DEPARTURE_GRACE_NANOS;
		for (UUID uuid : packet.profileIds()) {
			packetDepartures.put(uuid, until);
			pendingTabHides.remove(uuid);
		}
	}

	@Override
	protected void onDisable() {
		clearSession();
		observedWorld = null;
		observedHandler = null;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		ClientPlayNetworkHandler handler = client.getNetworkHandler();

		if (client.player == null || client.world == null) {
			clearSession();
			observedWorld = null;
			observedHandler = null;
			return;
		}

		if (observedWorld != client.world || observedHandler != handler) {
			clearSession();
			observedWorld = client.world;
			observedHandler = handler;
		}

		Set<String> watchedNames = parseNames(playerNames.value());
		if (watchedNames.isEmpty()
				|| (!detectSpectators.value() && !detectInvisible.value() && !detectVanish.value())) {
			clearSession();
			return;
		}

		long now = System.nanoTime();
		Map<String, Detection> detections = collectDetections(client, watchedNames, now);

		for (Map.Entry<UUID, PendingTabHide> entry : pendingTabHides.entrySet()) {
			PendingTabHide pending = entry.getValue();
			String key = normalizeName(pending.name());
			if (!watchedNames.contains(key)) {
				pendingTabHides.remove(entry.getKey());
				continue;
			}

			Long departureUntil = packetDepartures.get(entry.getKey());
			boolean genuinelyDeparted = departureUntil != null && departureUntil >= now;
			KnownPlayer known = knownPlayers.get(entry.getKey());
			if (!genuinelyDeparted && known != null && isWithinMaxDistance(client, known.position())
					&& isPluginVanishConfirmed(true, pending.hiddenAtNanos(), now)) {
				detections.putIfAbsent(key, new Detection(pending.name(), known.skinTexture(), known.position()));
			}
		}
		packetDepartures.entrySet().removeIf(entry -> entry.getValue() < now);
		pendingTabHides.entrySet().removeIf(entry -> !watchedNames.contains(normalizeName(entry.getValue().name()))
				|| entry.getValue().hiddenAtNanos() < now - 60_000_000_000L);
		List<Map.Entry<String, Detection>> orderedDetections = new ArrayList<>(detections.entrySet());
		orderedDetections.sort(Map.Entry.comparingByKey());

		for (Map.Entry<String, Detection> entry : orderedDetections) {
			String key = entry.getKey();
			Detection detection = entry.getValue();
			TrackedPlayer tracked = trackedPlayers.computeIfAbsent(key,
					ignored -> new TrackedPlayer(detection.name(), detection.skinTexture()));
			boolean newlyDetected = !tracked.watching;

			tracked.name = detection.name();
			tracked.skinTexture = detection.skinTexture();
			tracked.lastDetectedNanos = now;
			tracked.watching = true;
			tracked.goneSinceNanos = 0L;

			if (newlyDetected) {
				alertQueue.addLast(new Alert(key, detection.name(), detection.skinTexture()));
			}
		}

		for (Map.Entry<String, TrackedPlayer> entry : trackedPlayers.entrySet()) {
			TrackedPlayer tracked = entry.getValue();
			if (tracked.watching && !detections.containsKey(entry.getKey())
					&& now - tracked.lastDetectedNanos >= GONE_GRACE_NANOS) {
				tracked.watching = false;
				tracked.goneSinceNanos = now;
			}
		}

		trackedPlayers.entrySet().removeIf(entry -> !watchedNames.contains(entry.getKey())
				|| !isKnownPlayerWithinMaxDistance(client, entry.getKey())
				|| !entry.getValue().watching && entry.getValue().goneSinceNanos > 0L
						&& now - entry.getValue().goneSinceNanos >= GONE_HISTORY_NANOS);
		alertQueue.removeIf(alert -> !watchedNames.contains(alert.key())
				|| !isKnownPlayerWithinMaxDistance(client, alert.key()));
		if (activeAlert != null && (!watchedNames.contains(activeAlert.key())
				|| !isKnownPlayerWithinMaxDistance(client, activeAlert.key()))) {
			activeAlert = null;
		}

		startNextAlert(client, now);
	}

	private Map<String, Detection> collectDetections(MinecraftClient client, Set<String> watchedNames, long now) {
		Map<String, Detection> detected = new HashMap<>();
		Map<UUID, PlayerListEntry> playerEntries = new HashMap<>();
		Set<UUID> listedPlayerIds = new HashSet<>();
		ClientPlayNetworkHandler handler = client.getNetworkHandler();

		if (handler != null) {
			for (PlayerListEntry entry : handler.getPlayerList()) {
				UUID uuid = entry.getProfile().id();
				if (uuid.equals(client.player.getUuid())) {
					continue;
				}
				String name = entry.getProfile().name();
				if (name != null && watchedNames.contains(normalizeName(name))) {
					playerEntries.put(uuid, entry);
				}
			}

			for (PlayerListEntry entry : handler.getListedPlayerListEntries()) {
				UUID uuid = entry.getProfile().id();
				String name = entry.getProfile().name();
				if (!uuid.equals(client.player.getUuid()) && name != null
						&& watchedNames.contains(normalizeName(name))) {
					listedPlayerIds.add(uuid);
					KnownPlayer known = knownPlayers.get(uuid);
					knownPlayers.put(uuid, new KnownPlayer(name,
							entry.getSkinTextures().body().texturePath(), now,
							known == null ? null : known.position()));
				}
			}
		}

		knownPlayers.entrySet().removeIf(entry -> !watchedNames.contains(normalizeName(entry.getValue().name())));

		for (AbstractClientPlayerEntity player : client.world.getPlayers()) {
			if (player == client.player) {
				continue;
			}

			String name = player.getName().getString();
			String key = normalizeName(name);
			if (!watchedNames.contains(key)) {
				continue;
			}

			UUID uuid = player.getUuid();
			PlayerListEntry entry = playerEntries.get(uuid);
			KnownPlayer known = knownPlayers.get(uuid);
			Identifier skinTexture = known != null ? known.skinTexture() : player.getSkin().body().texturePath();
			long lastListedNanos = known != null ? known.lastListedNanos() : now;
			Vec3d position = new Vec3d(player.getX(), player.getY(), player.getZ());
			knownPlayers.put(uuid, new KnownPlayer(name, skinTexture, lastListedNanos, position));
			boolean spectator = detectSpectators.value()
					&& (player.isSpectator() || entry != null && entry.getGameMode() == GameMode.SPECTATOR);
			boolean invisible = detectInvisible.value() && player.isInvisible();
			boolean vanished = detectVanish.value() && known != null && !listedPlayerIds.contains(uuid)
					&& isTabVanishConfirmed(true, false, true, known.lastListedNanos(), now);
			if ((spectator || invisible || vanished) && isWithinMaxDistance(client, position)) {
				detected.put(key, new Detection(name, skinTexture, position));
			}
		}

		if (detectSpectators.value()) {
			for (Map.Entry<UUID, PlayerListEntry> playerEntry : playerEntries.entrySet()) {
				PlayerListEntry entry = playerEntry.getValue();
				if (entry.getGameMode() == GameMode.SPECTATOR) {
					KnownPlayer known = knownPlayers.get(playerEntry.getKey());
					if (known != null && isWithinMaxDistance(client, known.position())) {
						detected.putIfAbsent(normalizeName(entry.getProfile().name()), new Detection(entry.getProfile().name(),
								entry.getSkinTextures().body().texturePath(), known.position()));
					}
				}
			}
		}

		return detected;
	}

	private boolean isKnownPlayerWithinMaxDistance(MinecraftClient client, String key) {
		return knownPlayers.values().stream()
				.filter(known -> normalizeName(known.name()).equals(key))
				.anyMatch(known -> isWithinMaxDistance(client, known.position()));
	}

	private boolean isWithinMaxDistance(MinecraftClient client, Vec3d position) {
		return client.player != null && isWithinMaxDistance(
				new Vec3d(client.player.getX(), client.player.getY(), client.player.getZ()),
				position, maxDistance.value());
	}

	static boolean isWithinMaxDistance(Vec3d playerPosition, Vec3d targetPosition, int maximumDistance) {
		return targetPosition != null && (maximumDistance <= 0
				|| playerPosition.squaredDistanceTo(targetPosition) <= (double) maximumDistance * maximumDistance);
	}

	static boolean isTabVanishConfirmed(boolean previouslyListed, boolean currentlyListed,
			boolean entityPresent, long lastListedNanos, long now) {
		return previouslyListed && !currentlyListed && entityPresent
				&& now - lastListedNanos >= VANISH_CONFIRM_NANOS;
	}

	static boolean isPluginVanishConfirmed(boolean tabHidden, long hiddenAtNanos, long now) {
		return tabHidden && now - hiddenAtNanos >= TAB_HIDE_CONFIRM_NANOS;
	}

	private void startNextAlert(MinecraftClient client, long now) {
		if (activeAlert != null || alertQueue.isEmpty()) {
			return;
		}

		activeAlert = alertQueue.removeFirst();
		alertStartedNanos = now;
		if (client.player != null) {
			client.player.playSound(SoundEvents.ENTITY_ELDER_GUARDIAN_CURSE, 1.0F, 1.0F);
		}
	}

	private void clearSession() {
		trackedPlayers.clear();
		knownPlayers.clear();
		alertQueue.clear();
		activeAlert = null;
		alertStartedNanos = 0L;
		pendingTabHides.clear();
		packetDepartures.clear();
	}

	@Override
	public void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (activeAlert != null) {
			renderAlert(context, client);
		}

		renderTracker(context, client);
	}

	private void renderAlert(DrawContext context, MinecraftClient client) {
		double elapsedSeconds = Math.max(0L, System.nanoTime() - alertStartedNanos) / 1_000_000_000.0D;
		VanishAlertTimeline.Frame frame = alertTimeline.frameAt(elapsedSeconds);
		if (frame.finished()) {
			activeAlert = null;
			return;
		}

		int screenWidth = context.getScaledWindowWidth();
		int screenHeight = context.getScaledWindowHeight();
		if (frame.overlayAlpha() > 0.0D) {
			context.fill(0, 0, screenWidth, screenHeight,
					GuiColors.withAlpha(0xD8080A12, (float) frame.overlayAlpha()));
		}

		if (frame.headAlpha() > 0.0D) {
			renderPlayerHead(context, screenWidth, screenHeight, frame, elapsedSeconds);
		}
		if (frame.watchingAlpha() > 0.0D) {
			drawCenteredScaled(context, client,
					Text.literal("WATCHING YOU").formatted(Formatting.BOLD, Formatting.ITALIC),
					screenHeight / 2 - 76, 3.8F, 0xFFFF3030, (float) frame.watchingAlpha());
			drawCenteredScaled(context, client,
					Text.literal(activeAlert.name()).formatted(Formatting.BOLD, Formatting.ITALIC),
					screenHeight / 2 + 76, 2.4F, 0xFFFFFFFF, (float) frame.watchingAlpha());
		}
		if (frame.goodLuckAlpha() > 0.0D) {
			drawCenteredScaled(context, client,
					Text.literal("Goodluck Birowo User, Be Careful")
							.formatted(Formatting.BOLD, Formatting.ITALIC),
					screenHeight / 2, 3.2F, 0xFFFFD52A, (float) frame.goodLuckAlpha());
		}
	}

	private void renderPlayerHead(DrawContext context, int screenWidth, int screenHeight,
			VanishAlertTimeline.Frame frame, double elapsedSeconds) {
		float alpha = (float) frame.headAlpha();
		if (alpha <= 0.0F) {
			return;
		}

		int headSize = Math.max(32, Math.round(Math.min(screenWidth, screenHeight) * 0.62F));
		int headX = (int) Math.round(alertTimeline.headX(elapsedSeconds, headSize, screenWidth) - headSize / 2.0D);
		int headY = (int) Math.round(alertTimeline.headY(elapsedSeconds, headSize, screenHeight));

		if (frame.impactAlpha() > 0.0D) {
			context.fill(0, 0, screenWidth, screenHeight,
					GuiColors.withAlpha(0xFFFF172A, (float) frame.impactAlpha() * 0.1F));
		}

		if (playerHeadModel == null) {
			playerHeadModel = new PlayerEntityModel(
					MinecraftClient.getInstance().getLoadedEntityModels()
							.getModelPart(EntityModelLayers.PLAYER),
					false);
		}
		playerHeadModel.setVisible(false);
		playerHeadModel.head.visible = true;
		playerHeadModel.hat.visible = true;

		double rotationProgress = Math.min(1.0D, elapsedSeconds / VanishAlertTimeline.HEAD_END);
		float xRotation = (float) (60.0D - 150.0D * rotationProgress);
		float zRotation = (float) (rotationProgress * 900.0D);
		context.addPlayerSkin(playerHeadModel, activeAlert.skinTexture(),
				headSize / 32.0F * HEAD_SKIN_SCALE,
				xRotation, 180.0F, zRotation,
				headX, headY, headX + headSize, headY + headSize);
	}

	private void renderTracker(DrawContext context, MinecraftClient client) {
		if (trackedPlayers.isEmpty()) {
			return;
		}

		int screenWidth = context.getScaledWindowWidth();
		int screenHeight = context.getScaledWindowHeight();
		int width = Math.min(TRACKER_WIDTH, screenWidth - 16);
		if (width < 120 || screenHeight < 60) {
			return;
		}

		List<TrackedPlayer> players = new ArrayList<>(trackedPlayers.values());
		players.sort((first, second) -> first.name.compareToIgnoreCase(second.name));
		int headerHeight = 24;
		int height = TRACKER_PADDING * 2 + headerHeight + players.size() * TRACKER_ROW_HEIGHT;
		int x = screenWidth - width - 8;
		int y = 8;
		long now = System.nanoTime();

		GuiShapes.softShadow(context, x, y, width, height, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_SHADOW, GuiShapes.SHADOW_LAYERS, 2);
		GuiShapes.fillRounded(context, x, y, width, height, GuiTheme.CORNER_RADIUS, GuiTheme.PANEL_BACKGROUND);
		GuiShapes.fillRoundedTopGradient(context, x, y, width, headerHeight, GuiTheme.CORNER_RADIUS,
				GuiTheme.PANEL_HEADER_TOP, GuiTheme.PANEL_HEADER_BOTTOM);
		GuiShapes.strokeRounded(context, x, y, width, height, GuiTheme.CORNER_RADIUS, GuiTheme.PANEL_BORDER);

		int headerY = y + (headerHeight - client.textRenderer.fontHeight) / 2;
		context.drawTextWithShadow(client.textRenderer,
				Text.literal("ANTI-VANISH TRACKER").formatted(Formatting.BOLD),
				x + TRACKER_PADDING, headerY, GuiTheme.PRIMARY_TEXT);
		String count = Integer.toString(players.size());
		context.drawTextWithShadow(client.textRenderer, Text.literal(count),
				x + width - TRACKER_PADDING - client.textRenderer.getWidth(count), headerY, GuiTheme.ACCENT_BRIGHT);

		int statusWidth = client.textRenderer.getWidth("WATCHING YOU");
		int nameWidth = width - TRACKER_PADDING * 2 - statusWidth - 10;
		int rowY = y + TRACKER_PADDING + headerHeight;
		for (TrackedPlayer tracked : players) {
			boolean watching = tracked.watching;
			String status = watching ? "WATCHING YOU" : "GONE";
			int statusColour = watching ? 0xFF56E38A : 0xFFFF6570;
			float alpha = goneOpacity(tracked, now);
			String name = client.textRenderer.trimToWidth(tracked.name, Math.max(0, nameWidth));

			context.drawTextWithShadow(client.textRenderer, Text.literal(name),
					x + TRACKER_PADDING, rowY, GuiColors.withAlpha(GuiTheme.PRIMARY_TEXT, alpha));
			context.drawTextWithShadow(client.textRenderer, Text.literal(status),
					x + width - TRACKER_PADDING - client.textRenderer.getWidth(status), rowY,
					GuiColors.withAlpha(statusColour, alpha));
			rowY += TRACKER_ROW_HEIGHT;
		}
	}

	private static float goneOpacity(TrackedPlayer tracked, long now) {
		if (tracked.watching || tracked.goneSinceNanos == 0L) {
			return 1.0F;
		}
		long remaining = GONE_HISTORY_NANOS - (now - tracked.goneSinceNanos);
		return Math.max(0.0F, Math.min(1.0F, remaining / 1_500_000_000.0F));
	}

	private static void drawCenteredScaled(DrawContext context, MinecraftClient client, Text text,
			int centerY, float maximumScale, int colour, float alpha) {
		if (alpha <= 0.0F) {
			return;
		}

		int textWidth = client.textRenderer.getWidth(text);
		int screenWidth = context.getScaledWindowWidth();
		float scale = Math.min(maximumScale * 3.0F, (screenWidth - 24.0F) / Math.max(1, textWidth));
		scale = Math.max(0.5F, scale);
		float x = (screenWidth - textWidth * scale) / 2.0F;
		float y = centerY - client.textRenderer.fontHeight * scale / 2.0F;

		Matrix3x2fStack matrices = context.getMatrices();
		matrices.pushMatrix();
		matrices.translate(x, y);
		matrices.scale(scale, scale);
		context.drawTextWithShadow(client.textRenderer, text, 0, 0, GuiColors.withAlpha(colour, alpha));
		matrices.popMatrix();
	}

	private static Set<String> parseNames(String value) {
		return java.util.Arrays.stream(value.split("[,;\\r\\n]"))
				.map(String::trim)
				.filter(name -> !name.isEmpty())
				.map(AntiVanishFeature::normalizeName)
				.collect(Collectors.toCollection(TreeSet::new));
	}

	private static String normalizeName(String name) {
		return name.toLowerCase(Locale.ROOT);
	}

	private record Detection(String name, Identifier skinTexture, Vec3d position) {
	}

	private record Alert(String key, String name, Identifier skinTexture) {
	}

	private record KnownPlayer(String name, Identifier skinTexture, long lastListedNanos, Vec3d position) {
	}

	private record PendingTabHide(String name, long hiddenAtNanos) {
	}

	private static final class TrackedPlayer {
		private String name;
		private Identifier skinTexture;
		private long lastDetectedNanos;
		private long goneSinceNanos;
		private boolean watching;

		private TrackedPlayer(String name, Identifier skinTexture) {
			this.name = name;
			this.skinTexture = skinTexture;
		}
	}
}
