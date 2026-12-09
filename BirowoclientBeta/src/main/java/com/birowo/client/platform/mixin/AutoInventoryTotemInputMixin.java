package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.input.KeyboardInput;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.math.Vec2f;

import com.birowo.client.platform.combat.AutoInventoryTotemController;

@Mixin(KeyboardInput.class)
public abstract class AutoInventoryTotemInputMixin {
	@Inject(method = "tick", at = @At("RETURN"), require = 1, expect = 1)
	private void birowo$freezeInventoryMovement(CallbackInfo info) {
		if (!AutoInventoryTotemController.shouldFreezeMovement()) {
			return;
		}
		InputAccessor accessor = (InputAccessor) this;
		accessor.birowo$setPlayerInput(PlayerInput.DEFAULT);
		accessor.birowo$setMovementVector(Vec2f.ZERO);
	}
}
