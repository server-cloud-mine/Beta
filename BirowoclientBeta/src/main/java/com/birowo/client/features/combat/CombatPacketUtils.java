package com.birowo.client.features.combat;

import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.platform.mixin.PlayerInteractEntityPacketAccessor;

final class CombatPacketUtils {
	private CombatPacketUtils() {
	}

	static boolean isAttack(PlayerInteractEntityC2SPacket packet) {
		AttackProbe probe = new AttackProbe();
		packet.handle(probe);
		return probe.attack;
	}

	static int entityId(PlayerInteractEntityC2SPacket packet) {
		return ((PlayerInteractEntityPacketAccessor) packet).birowo$getEntityId();
	}

	private static final class AttackProbe implements PlayerInteractEntityC2SPacket.Handler {
		private boolean attack;

		@Override
		public void interact(Hand hand) {
		}

		@Override
		public void attack() {
			attack = true;
		}

		@Override
		public void interactAt(Hand hand, Vec3d position) {
		}
	}
}
