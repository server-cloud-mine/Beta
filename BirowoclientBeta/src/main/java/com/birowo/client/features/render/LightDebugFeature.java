package com.birowo.client.features.render;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Shows the block-light level of loaded positions as translucent coloured cubes.
 *
 * <p>Chunks are scanned nearest-first, with an eight-chunk and two-millisecond budget per tick.
 * Results are refreshed periodically and discarded when they move outside the current view
 * distance.
 */
public final class LightDebugFeature extends Feature implements WorldRenderable {
	private static final int MAX_CHUNKS_PER_TICK = 8;
	private static final long SCAN_BUDGET_NANOS = 2_000_000L;
	private static final long RESCAN_INTERVAL_MILLIS = 20_000L;
	private static final int ALPHA = 77;
	private static final int[] NONE = new int[0];
	private static final int[] DARK = {10, 40, 130};
	private static final int[] MID = {120, 190, 255};
	private static final int[] BRIGHT = {255, 255, 255};

	private final Map<Long, int[]> litByChunk = new LinkedHashMap<>();
	private final Map<Long, Long> scannedAt = new HashMap<>();
	private final BlockPos.Mutable probe = new BlockPos.Mutable();

	private ClientWorld world;
	private ScanCursor scan;

	public LightDebugFeature() {
		super("lightdebug", "LightDebug", "Shows block-light levels in nearby loaded chunks.",
				FeatureCategory.RENDER);
	}

	@Override
	protected void onEnable() {
		clear();
	}

	@Override
	protected void onDisable() {
		clear();
		world = null;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();

		if (client.player == null || client.world == null) {
			clear();
			world = null;
			return;
		}

		ClientWorld currentWorld = client.world;

		if (currentWorld != world) {
			clear();
			world = currentWorld;
		}

		ChunkPos centre = client.player.getChunkPos();
		int radius = client.options.getViewDistance().getValue();
		litByChunk.keySet().removeIf(key -> !inRange(key, centre, radius));
		scannedAt.keySet().removeIf(key -> !inRange(key, centre, radius));

		if (scan != null && !inRange(scan.key, centre, radius)) {
			scannedAt.remove(scan.key);
			scan = null;
		}

		long now = System.currentTimeMillis();
		long deadline = System.nanoTime() + SCAN_BUDGET_NANOS;
		int startedChunks = 0;

		while (System.nanoTime() < deadline && startedChunks < MAX_CHUNKS_PER_TICK) {
			if (scan == null) {
				long key = nearestPending(currentWorld, centre, radius, now);
				if (key == Long.MIN_VALUE) {
					break;
				}

				WorldChunk chunk = currentWorld.getChunkManager().getChunk(
						ChunkPos.getPackedX(key), ChunkPos.getPackedZ(key), ChunkStatus.FULL, false)
						instanceof WorldChunk loadedChunk ? loadedChunk : null;
				scannedAt.put(key, now);
				startedChunks++;

				if (chunk == null) {
					continue;
				}

				scan = new ScanCursor(key, chunk, currentWorld.getBottomY());
			}

			WorldChunk loaded = currentWorld.getChunkManager().getChunk(
					ChunkPos.getPackedX(scan.key), ChunkPos.getPackedZ(scan.key), ChunkStatus.FULL, false)
					instanceof WorldChunk loadedChunk ? loadedChunk : null;

			if (loaded != scan.chunk) {
				scannedAt.remove(scan.key);
				scan = null;
				continue;
			}

			if (!scan.advance(currentWorld, probe, deadline)) {
				break;
			}

			litByChunk.put(scan.key, scan.finish());
			scan = null;
		}
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		if (litByChunk.isEmpty()) {
			return;
		}

		MinecraftClient client = MinecraftClient.getInstance();

		if (client.player == null || client.world == null) {
			return;
		}

		Vec3d camera = client.gameRenderer.getCamera().getCameraPos();
		MatrixStack.Entry entry = context.matrices().peek();
		VertexConsumer consumer = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());
		int bottomY = client.world.getBottomY();

		for (Map.Entry<Long, int[]> chunk : litByChunk.entrySet()) {
			int startX = ChunkPos.getPackedX(chunk.getKey()) << 4;
			int startZ = ChunkPos.getPackedZ(chunk.getKey()) << 4;

			for (int packed : chunk.getValue()) {
				int x = startX + (packed & 15);
				int z = startZ + (packed >>> 4 & 15);
				int y = bottomY + (packed >>> 8 & 511);
				int color = colourFor(packed >>> 17 & 15);

				ShapeRenderer.drawBoxFill(consumer, entry,
						x - camera.x, y - camera.y, z - camera.z,
						x + 1.0D - camera.x, y + 1.0D - camera.y, z + 1.0D - camera.z,
						color, color);
			}
		}
	}

	private void clear() {
		litByChunk.clear();
		scannedAt.clear();
		scan = null;
	}

	private long nearestPending(ClientWorld world, ChunkPos centre, int radius, long now) {
		long best = Long.MIN_VALUE;
		int bestDistance = Integer.MAX_VALUE;

		for (int x = centre.x - radius; x <= centre.x + radius; x++) {
			for (int z = centre.z - radius; z <= centre.z + radius; z++) {
				int dx = x - centre.x;
				int dz = z - centre.z;
				int distance = dx * dx + dz * dz;

				if (distance >= bestDistance || !world.isChunkLoaded(x, z)) {
					continue;
				}

				long key = ChunkPos.toLong(x, z);
				Long lastScan = scannedAt.get(key);

				if (lastScan != null && now - lastScan < RESCAN_INTERVAL_MILLIS) {
					continue;
				}

				best = key;
				bestDistance = distance;
			}
		}

		return best;
	}

	private static boolean inRange(long key, ChunkPos centre, int radius) {
		return Math.max(Math.abs(ChunkPos.getPackedX(key) - centre.x),
				Math.abs(ChunkPos.getPackedZ(key) - centre.z)) <= radius;
	}

	private static int colourFor(int level) {
		int[] from = level < 8 ? DARK : MID;
		int[] to = level < 8 ? MID : BRIGHT;
		double t = level < 8 ? (level - 1) / 7.0D : (level - 8) / 7.0D;

		int red = interpolate(from[0], to[0], t);
		int green = interpolate(from[1], to[1], t);
		int blue = interpolate(from[2], to[2], t);

		return ALPHA << 24 | red << 16 | green << 8 | blue;
	}

	private static int interpolate(int from, int to, double amount) {
		return (int) Math.round(from + (to - from) * amount);
	}

	private static boolean isEmpty(ChunkSection[] sections, int index) {
		return index < 0 || index >= sections.length || sections[index] == null || sections[index].isEmpty();
	}

	private static final class ScanCursor {
		private final long key;
		private final WorldChunk chunk;
		private final ChunkSection[] sections;
		private final int bottomY;
		private int sectionIndex;
		private int blockIndex;
		private int[] found = new int[64];
		private int count;

		private ScanCursor(long key, WorldChunk chunk, int bottomY) {
			this.key = key;
			this.chunk = chunk;
			this.sections = chunk.getSectionArray();
			this.bottomY = bottomY;
		}

		private boolean advance(ClientWorld world, BlockPos.Mutable probe, long deadline) {
			ChunkPos position = chunk.getPos();

			while (sectionIndex < sections.length) {
				if (isEmpty(sections, sectionIndex)
						&& isEmpty(sections, sectionIndex - 1)
						&& isEmpty(sections, sectionIndex + 1)) {
					sectionIndex++;
					blockIndex = 0;
					continue;
				}

				int baseY = bottomY + (sectionIndex << 4);
				while (blockIndex < 4096) {
					if ((blockIndex & 255) == 0 && System.nanoTime() >= deadline) {
						return false;
					}

					int index = blockIndex++;
					int x = index & 15;
					int z = index >>> 4 & 15;
					int y = index >>> 8;
					int level = world.getLightLevel(LightType.BLOCK,
							probe.set(position.getStartX() + x, baseY + y, position.getStartZ() + z));

					if (level == 0) {
						continue;
					}

					if (count == found.length) {
						found = Arrays.copyOf(found, count * 2);
					}

					found[count++] = x | z << 4 | (baseY + y - bottomY) << 8 | level << 17;
				}

				sectionIndex++;
				blockIndex = 0;
			}

			return true;
		}

		private int[] finish() {
			return count == 0 ? NONE : Arrays.copyOf(found, count);
		}
	}
}
