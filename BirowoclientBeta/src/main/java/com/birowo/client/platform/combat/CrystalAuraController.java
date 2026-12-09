package com.birowo.client.platform.combat;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * An owner-scoped request channel for other combat features that direct crystal actions.
 */
public final class CrystalAuraController {
	public enum Action {
		AUTO,
		PLACE_CRYSTAL,
		BREAK_CRYSTAL,
		PLACE_OBSIDIAN
	}

	private Object owner;
	private Request request;

	public synchronized boolean submit(Object owner, Request request) {
		if (owner == null || request == null || this.owner != null && this.owner != owner) {
			return false;
		}
		this.owner = owner;
		this.request = request;
		return true;
	}

	public synchronized void release(Object owner) {
		if (owner != null && this.owner == owner) {
			this.owner = null;
			this.request = null;
		}
	}

	public synchronized Request request() {
		return request;
	}

	public synchronized boolean active() {
		return owner != null && request != null;
	}

	public record Request(LivingEntity target, BlockPos base, Action action, EndCrystalEntity crystal,
			BlockPos support, Direction supportFace, int predictTicks, boolean hold, boolean trustObsidian) {
		public Request {
			if (target == null || action == null) {
				throw new IllegalArgumentException("A crystal controller request needs a target and action");
			}
			if ((support == null) != (supportFace == null)) {
				throw new IllegalArgumentException("A support block and its face must be supplied together");
			}
			if (action == Action.PLACE_OBSIDIAN && (base == null || support == null)) {
				throw new IllegalArgumentException("An obsidian request needs a base and support face");
			}
			if ((action == Action.PLACE_CRYSTAL || action == Action.BREAK_CRYSTAL) && base == null && crystal == null) {
				throw new IllegalArgumentException("A crystal request needs a base or crystal");
			}
		}

		public static Request automatic(LivingEntity target, int predictTicks) {
			return new Request(target, null, Action.AUTO, null, null, null, predictTicks, false, false);
		}
	}
}
