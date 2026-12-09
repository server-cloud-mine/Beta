package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.block.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;

import com.birowo.client.features.render.ChunkFinderV2;

@Mixin(ClientWorld.class)
public abstract class ChunkFinderV2BlockChangeMixin {
	@Unique
	private BlockState birowo$chunkFinderOldState;

	@Inject(method = "setBlockState", at = @At("HEAD"), require = 1, expect = 1)
	private void birowo$rememberChunkFinderState(BlockPos pos, BlockState state, int flags,
			int maxUpdateDepth, CallbackInfoReturnable<Boolean> info) {
		this.birowo$chunkFinderOldState = ((ClientWorld) (Object) this).getBlockState(pos);
	}

	@Inject(method = "setBlockState", at = @At("RETURN"), require = 1, expect = 1)
	private void birowo$notifyChunkFinder(BlockPos pos, BlockState state, int flags,
			int maxUpdateDepth, CallbackInfoReturnable<Boolean> info) {
		if (!info.getReturnValueZ()) {
			return;
		}

		BlockState previous = this.birowo$chunkFinderOldState;
		if (previous != null && previous != state) {
			ChunkFinderV2.onBlockStateChanged(pos, previous, state);
		}
	}
}
