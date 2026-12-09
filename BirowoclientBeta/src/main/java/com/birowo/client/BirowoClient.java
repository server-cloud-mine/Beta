package com.birowo.client;

import java.nio.file.Path;

import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.birowo.client.core.command.CommandManager;
import com.birowo.client.core.config.ConfigStore;
import com.birowo.client.core.config.DeferredWriter;
import com.birowo.client.core.event.EventBus;
import com.birowo.client.core.event.FeatureToggleEvent;
import com.birowo.client.core.event.TickEvent;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureRegistry;
import com.birowo.client.core.gui.ClientGuiHost;
import com.birowo.client.core.gui.GuiLayoutStore;
import com.birowo.client.core.gui.GuiScreenLauncher;
import com.birowo.client.features.client.ClientHudFeature;
import com.birowo.client.features.client.PlayerRadarFeature;
import com.birowo.client.features.combat.JumpResetFeature;
import com.birowo.client.features.combat.KnockbackDelayFeature;
import com.birowo.client.features.combat.AnchorMacroFeature;
import com.birowo.client.features.combat.AimAssistFeature;
import com.birowo.client.features.combat.AutoCrystalFeature;
import com.birowo.client.features.combat.AutoInventoryTotemFeature;
import com.birowo.client.features.combat.AutoHitCrystalFeature;
import com.birowo.client.features.combat.AutoMaceFeature;
import com.birowo.client.features.combat.BacktrackFeature;
import com.birowo.client.features.combat.CriticalsFeature;
import com.birowo.client.features.combat.SafeAnchorFeature;
import com.birowo.client.features.combat.ShieldBreakerFeature;
import com.birowo.client.features.combat.TriggerBotFeature;
import com.birowo.client.features.combat.WTapFeature;
import com.birowo.client.features.misc.AntiVanishFeature;
import com.birowo.client.features.misc.AntiTrapFeature;
import com.birowo.client.features.misc.AutoToolFeature;
import com.birowo.client.features.misc.CrystalOptimizerFeature;
import com.birowo.client.features.misc.FastExpFeature;
import com.birowo.client.features.misc.NameProtectFeature;
import com.birowo.client.features.misc.RelogMetaFeature;
import com.birowo.client.features.misc.SwingSpeedFeature;
import com.birowo.client.features.movement.FreeCamFeature;
import com.birowo.client.features.movement.SprintFeature;
import com.birowo.client.features.render.AmbianceFeature;
import com.birowo.client.features.render.BlockEspFeature;
import com.birowo.client.features.render.ChunkFinderV2;
import com.birowo.client.features.render.ElytraPickerFeature;
import com.birowo.client.features.render.ItemModelFeature;
import com.birowo.client.features.render.LightDebugFeature;
import com.birowo.client.features.render.NetheriteFinderFeature;
import com.birowo.client.features.render.PlayerEspFeature;
import com.birowo.client.features.render.SpawnerNotifierFeature;
import com.birowo.client.features.render.SusChunkFinderV2;
import com.birowo.client.features.render.TargetFeature;
import com.birowo.client.features.render.TracerFeature;
import com.birowo.client.platform.command.ClientCommands;
import com.birowo.client.platform.command.HelpCommand;
import com.birowo.client.platform.command.ListCommand;
import com.birowo.client.platform.command.ToggleCommand;
import com.birowo.client.platform.keybind.KeyBindManager;
import com.birowo.client.platform.render.HudRenderable;
import com.birowo.client.platform.render.RenderDispatcher;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.screen.HudLayoutScreen;
import com.birowo.client.platform.screen.IntroScreen;
import com.birowo.client.platform.screen.JoinLogoOverlay;
import com.birowo.client.platform.screen.MinecraftGuiScreenLauncher;
import com.birowo.client.platform.sound.IntroSound;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;

/**
 * Entry point of the client.
 *
 * <p>Wiring lives here and nowhere else: the core has no Minecraft dependency, the platform holds
 * every Minecraft-facing service, and a feature is a plain object that the registry drives.
 *
 * <p>The client itself owns no feature. A feature is registered with the
 * {@link FeatureRegistry}, and the registry is what the interface, the commands and the
 * configuration file work on.
 */
public final class BirowoClient implements ClientModInitializer {
	/**
	 * The mod identifier, used for the config file and the translation namespace.
	 */
	public static final String MOD_ID = "birowo";

	/**
	 * The key the interface is opened with.
	 */
	private static final int OPEN_INTERFACE_KEY = GLFW.GLFW_KEY_R;

	private static final Logger LOGGER = LoggerFactory.getLogger("BirowoClient");

	private final EventBus eventBus = new EventBus();
	private final FeatureRegistry featureRegistry = new FeatureRegistry(eventBus);
	private final CommandManager commandManager = new CommandManager();
	private final KeyBindManager keyBindManager = new KeyBindManager("keys");

	private long tickCount;

	private boolean introPending;

	@Override
	public void onInitializeClient() {
		WorldLayers.initialize();
		RenderDispatcher renderDispatcher = new RenderDispatcher(featureRegistry);

		GuiScreenLauncher guiLauncher = new MinecraftGuiScreenLauncher(keyBindManager);
		GuiLayoutStore guiLayoutStore = new GuiLayoutStore(guiLayoutPath());
		ClientGuiHost guiHost = new ClientGuiHost(featureRegistry, guiLauncher, guiLayoutStore);

		// The interface is the window through which the features are seen, so it is not a feature
		// of its own: it is opened by a key binding and it lists whatever is registered.
		keyBindManager.bind("clickgui", "key.birowo.clickgui", OPEN_INTERFACE_KEY, guiHost::open);

		commandManager.register(new ToggleCommand(featureRegistry));
		commandManager.register(new ListCommand(featureRegistry));
		commandManager.register(new HelpCommand(commandManager));

		ClientCommands.register(commandManager);

		// The features are registered here and nowhere else: the interface, the commands and the
		// configuration file all work on whatever is in the registry.
		ClientHudFeature clientHud = new ClientHudFeature(eventBus, featureRegistry);
		featureRegistry.register(clientHud);
		clientHud.setEnabled(true);
		keyBindManager.bind("hud_layout", "key.birowo.hud_layout", GLFW.GLFW_KEY_H, () -> {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client.currentScreen == null) {
				client.setScreen(new HudLayoutScreen(null, clientHud, featureRegistry.features()));
			}
		});
		featureRegistry.register(new PlayerRadarFeature());
		featureRegistry.register(new AimAssistFeature());
		AnchorMacroFeature anchorMacro = new AnchorMacroFeature();
		featureRegistry.register(anchorMacro);
		keyBindManager.bind("anchor_macro_place", "key.birowo.anchor_macro_place",
				GLFW.GLFW_KEY_UNKNOWN, anchorMacro::requestPlace);
		featureRegistry.register(new AutoHitCrystalFeature());
		featureRegistry.register(new AutoCrystalFeature());
		featureRegistry.register(new AutoInventoryTotemFeature());
		AutoMaceFeature autoMace = new AutoMaceFeature(() -> keyBindManager.isDown("automace_stun_slam"));
		featureRegistry.register(autoMace);
		keyBindManager.bindHold("automace_stun_slam", "key.birowo.automace_stun_slam",
				GLFW.GLFW_KEY_UNKNOWN);
		featureRegistry.register(new SafeAnchorFeature());
		featureRegistry.register(new BacktrackFeature());
		featureRegistry.register(new KnockbackDelayFeature());
		featureRegistry.register(new JumpResetFeature());
		featureRegistry.register(new CriticalsFeature());
		featureRegistry.register(new ShieldBreakerFeature());
		featureRegistry.register(new TriggerBotFeature());
		featureRegistry.register(new WTapFeature());
		featureRegistry.register(new SprintFeature());
		featureRegistry.register(new AutoToolFeature());
		featureRegistry.register(new AntiTrapFeature());
		featureRegistry.register(new FastExpFeature());
		featureRegistry.register(new CrystalOptimizerFeature());
		featureRegistry.register(new AntiVanishFeature());
		featureRegistry.register(new NameProtectFeature());
		featureRegistry.register(new RelogMetaFeature());
		featureRegistry.register(new SwingSpeedFeature());
		featureRegistry.register(new BlockEspFeature());
		featureRegistry.register(new NetheriteFinderFeature());
		featureRegistry.register(new PlayerEspFeature());
		featureRegistry.register(new AmbianceFeature());
		featureRegistry.register(new ItemModelFeature());
		featureRegistry.register(new TracerFeature());
		featureRegistry.register(new TargetFeature());
		featureRegistry.register(new LightDebugFeature());
		featureRegistry.register(new ChunkFinderV2());
		featureRegistry.register(new SusChunkFinderV2());
		featureRegistry.register(new SpawnerNotifierFeature());
		featureRegistry.register(new ElytraPickerFeature());
		featureRegistry.register(new FreeCamFeature());

		for (Feature feature : featureRegistry.features()) {
			if (feature instanceof HudRenderable) {
				feature.initializeHudLayout();
			}
		}

		registerFeatureKeyBinds();

		// The start of the tick is used rather than the end so that whatever a feature does in a
		// tick is picked up by the movement packet sent later in the same tick.
		ClientTickEvents.START_CLIENT_TICK.register(this::onStartTick);
		ClientTickEvents.END_CLIENT_TICK.register(this::onEndTick);
		WorldRenderEvents.AFTER_ENTITIES.register(renderDispatcher::onWorldRender);

		// The overlay is drawn after the vanilla HUD elements so that it sits above the world but
		// below the chat.
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS,
				Identifier.of(MOD_ID, "overlay"),
				(context, tickCounter) -> renderDispatcher.onHudRender(context, tickCounter));

		// The logo of the client is shown when the player joins a server. It is drawn on the HUD
		// rather than as a screen, so that the player can play while it is on screen.
		JoinLogoOverlay joinLogo = new JoinLogoOverlay();

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> joinLogo.start());

		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS,
				Identifier.of(MOD_ID, "join_logo"),
				(context, tickCounter) -> joinLogo.render(context));

		ConfigStore configStore = new ConfigStore(configPath());
		configStore.load(featureRegistry.features());
		clientHud.enableNotifications();

		// The file is written by a thread of its own, so that switching a feature on or off
		// does not hold the game up while the disk is being written to.
		DeferredWriter writer = new DeferredWriter(() -> configStore.save(featureRegistry.features()));
		for (Feature feature : featureRegistry.features()) {
			feature.setSettingsSaveRequest(writer::request);
		}

		// Subscribed after the load so that restoring the saved state does not immediately write
		// it back; only a genuine toggle from here on changes the file.
		eventBus.subscribe(FeatureToggleEvent.class, event -> writer.request());
		// The animation is played once, when the game opens. It waits for the first tick so that
		// it is played over the title screen rather than under it.
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> introPending = true);

		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			writer.flush();
			writer.close();
			configStore.save(featureRegistry.features());
			guiHost.saveLayout();
		});

		LOGGER.info("BirowoClient ready with {} features", featureRegistry.features().size());
	}

	private void registerFeatureKeyBinds() {
		for (Feature feature : featureRegistry.features()) {
			int defaultKey = feature.id().equals("freecam") ? GLFW.GLFW_KEY_V : GLFW.GLFW_KEY_UNKNOWN;
			keyBindManager.bindFeature(feature, defaultKey);
		}
	}

	private void onStartTick(MinecraftClient client) {
		keyBindManager.onTick();
		eventBus.post(new TickEvent(tickCount++));
	}

	private void onEndTick(MinecraftClient client) {
		if (!introPending) {
			return;
		}

		introPending = false;
		client.setScreen(new IntroScreen(client.currentScreen));

		// The sound of the introduction is played with the animation, so that the client is
		// heard as well as seen.
		IntroSound.play(client);
	}

	private static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json");
	}

	private static Path guiLayoutPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + "_gui.json");
	}
}
