package com.birowo.client.features.combat;

import java.util.concurrent.ThreadLocalRandom;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil.Key;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.client.util.InputUtil;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.mixin.KeyBindingAccessor;

/**
 * Runs the source WTap cycle from actual outgoing entity-attack packets.
 */
public final class WTapFeature extends Feature {
	private static WTapFeature instance;

	private final ConfigValue<Integer> chance = setting(ConfigValues.ofInt("chance", 90, 0, 100));
	private final ConfigValue<Integer> releaseDelay = setting(ConfigValues.ofInt("release_delay", 0, 0, 500, 50));
	private final ConfigValue<Integer> holdMin = setting(ConfigValues.ofInt("hold_min", 50, 0, 400, 10));
	private final ConfigValue<Integer> holdMax = setting(ConfigValues.ofInt("hold_max", 100, 0, 400, 10));
	private final ConfigValue<Boolean> selectHits = setting(ConfigValues.ofBoolean("select_hits", true));

	private final WTapCycle cycle = new WTapCycle();
	private long tickCounter;
	private ClientPlayerEntityHolder activePlayer;

	public WTapFeature() {
		super("wtap", "WTap", "Briefly releases forward after a sprint hit to improve knockback.", FeatureCategory.COMBAT);
		instance = this;
	}

	public static void onPacketSend(Packet<?> outgoing) {
		WTapFeature feature = instance;
		MinecraftClient client = MinecraftClient.getInstance();
		if (feature == null || !feature.enabled()
				|| !(outgoing instanceof PlayerInteractEntityC2SPacket packet)
				|| !CombatPacketUtils.isAttack(packet)) {
			return;
		}

		PlayerEntity player = client.player;
		if (player == null || client.world == null || client.options == null || !client.isOnThread()
				|| client.currentScreen != null || !feature.cycle.isIdle()) {
			return;
		}
		Entity target = client.world.getEntityById(CombatPacketUtils.entityId(packet));
		if (!(target instanceof PlayerEntity victim) || !victim.isAlive()
				|| !KnockbackMath.isSprintHitReady(player.isSprinting(), player.getAttackCooldownProgress(0.5F))
				|| !isKeyHeld(client, client.options.forwardKey)
				|| feature.selectHits.value() && !feature.canTargetTakeKnockback(client, victim)
				|| !KnockbackMath.rollPercentChance(feature.chance.value(), ThreadLocalRandom.current().nextDouble())) {
			return;
		}

		ThreadLocalRandom random = ThreadLocalRandom.current();
		double holdMillis = KnockbackMath.lerpClamped(feature.holdMin.value(), feature.holdMax.value(), random.nextDouble());
		int releaseTicks = KnockbackMath.msToTicks(feature.releaseDelay.value());
		int holdTicks = KnockbackMath.msToTicks(holdMillis);
		if (feature.cycle.armTap(feature.tickCounter, releaseTicks, holdTicks)) {
			feature.activePlayer = new ClientPlayerEntityHolder(player);
		}
	}

	@Override
	public void onTick() {
		tickCounter++;
		MinecraftClient client = MinecraftClient.getInstance();
		if (cycle.isIdle()) {
			return;
		}
		PlayerEntity player = activePlayer == null ? null : activePlayer.player();
		if (player == null || client.player != player || client.options == null) {
			restoreForwardKey(client);
			cycle.reset();
			activePlayer = null;
			return;
		}
		if (client.currentScreen != null) {
			restoreForwardKey(client);
			cycle.reset();
			activePlayer = null;
			return;
		}

		KeyBinding forward = client.options.forwardKey;
		WTapCycle.Step step = cycle.advanceTap(tickCounter, isKeyHeld(client, forward));
		switch (step) {
			case RELEASE, HOLD -> forward.setPressed(false);
			case REPRESS -> {
				forward.setPressed(isKeyHeld(client, forward));
				activePlayer = null;
			}
			case NONE -> {
			}
		}
	}

	@Override
	protected void onDisable() {
		restoreForwardKey(MinecraftClient.getInstance());
		cycle.reset();
		activePlayer = null;
	}

	private boolean canTargetTakeKnockback(MinecraftClient client, LivingEntity target) {
		int pingMillis = 0;
		if (client.getNetworkHandler() != null) {
			var entry = client.getNetworkHandler().getPlayerListEntry(client.player.getUuid());
			if (entry != null) {
				pingMillis = Math.max(0, entry.getLatency());
			}
		}
		int clientHurtWindow = Math.max(0, Math.round(pingMillis / 50.0F));
		return KnockbackMath.isAtMostBound(Math.max(0, target.timeUntilRegen - 10), clientHurtWindow);
	}

	private void restoreForwardKey(MinecraftClient client) {
		if (cycle.isReleased() && client.options != null) {
			client.options.forwardKey.setPressed(client.currentScreen == null
					&& isKeyHeld(client, client.options.forwardKey));
		}
	}

	private static boolean isKeyHeld(MinecraftClient client, KeyBinding keyBinding) {
		if (client.getWindow() == null || !client.isWindowFocused()) {
			return false;
		}
		Key bound = ((KeyBindingAccessor) keyBinding).birowo$getBoundKey();
		if (bound.getCategory() == InputUtil.Type.KEYSYM) {
			return bound.getCode() != InputUtil.UNKNOWN_KEY.getCode()
					&& GLFW.glfwGetKey(client.getWindow().getHandle(), bound.getCode()) == GLFW.GLFW_PRESS;
		}
		return keyBinding.isPressed();
	}

	private record ClientPlayerEntityHolder(PlayerEntity player) {
	}
}
