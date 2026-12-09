package com.birowo.client.features.render;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.config.ItemListValue;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.render.CameraView;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Highlights the selected block types through walls, using the Corz scan and rendering model.
 */
public final class BlockEspFeature extends Feature implements WorldRenderable {
	private static final Logger LOGGER = LoggerFactory.getLogger("BirowoClient/BlockESP");
	private static final int MAXIMUM_BLOCKS = 6000;
	private static final int RESCAN_INTERVAL = 8;
	private static final int CHUNKS_PER_TICK = 12;

	private final ItemListValue blocks = setting(
			ConfigValues.ofItemList("blocks", List.of("minecraft:diamond_ore")));
	private final ConfigValue<Integer> range = setting(
			ConfigValues.ofInt("range", 16, 1, 48));
	private final ConfigValue<Integer> alpha = setting(
			ConfigValues.ofInt("alpha", 90, 1, 255));
	private final ConfigValue<Integer> red = setting(
			ConfigValues.ofInt("red", 0, 0, 255));
	private final ConfigValue<Integer> green = setting(
			ConfigValues.ofInt("green", 200, 0, 255));
	private final ConfigValue<Integer> blue = setting(
			ConfigValues.ofInt("blue", 255, 0, 255));
	private final ConfigValue<Boolean> tracer = setting(
			ConfigValues.ofBoolean("tracer", false));

	private final List<BlockPos> visibleBlocks = new ArrayList<>();
	private final List<BlockPos> scanningBlocks = new ArrayList<>();
	private Set<Block> selectedBlocks = Set.of();
	private List<String> selectedIdentifiers = List.of();

	private ClientWorld world;
	private boolean scanning;
	private int ticksUntilScan;
	private int scannedRange = -1;
	private int minX;
	private int minZ;
	private int maxX;
	private int maxZ;
	private int startChunkX;
	private int endChunkX;
	private int startChunkZ;
	private int endChunkZ;
	private int chunkX;
	private int chunkZ;

	public BlockEspFeature() {
		super("blockesp", "BlockESP",
				"Highlights selected blocks through walls in loaded chunks.",
				FeatureCategory.RENDER);
		blocks.format(value -> value.size() + (value.size() == 1 ? " block" : " blocks"));
		range.format(value -> value + " horizontal blocks");
	}

	@Override
	protected void onEnable() {
		world = null;
		resetScan();
		ticksUntilScan = 0;
		scannedRange = -1;
	}

	@Override
	protected void onDisable() {
		resetScan();
		world = null;
		ticksUntilScan = 0;
		scannedRange = -1;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			resetScan();
			world = null;
			ticksUntilScan = 0;
			return;
		}

		if (world != client.world) {
			world = client.world;
			resetScan();
			ticksUntilScan = 0;
		}

		if (scannedRange != range.value()) {
			scannedRange = range.value();
			resetScan();
			ticksUntilScan = 0;
		}

		refreshSelectedBlocks();
		if (selectedBlocks.isEmpty()) {
			resetScan();
			return;
		}

		if (scanning) {
			advanceScan(client.world);
		} else if (ticksUntilScan > 0) {
			ticksUntilScan--;
		} else {
			startScan(client.player.getBlockPos());
			advanceScan(client.world);
		}
	}

	private void refreshSelectedBlocks() {
		List<String> identifiers = blocks.items();
		if (identifiers.equals(selectedIdentifiers)) {
			return;
		}

		selectedIdentifiers = List.copyOf(identifiers);
		Set<Block> resolved = new LinkedHashSet<>();
		for (String identifier : identifiers) {
			try {
				Item item = Registries.ITEM.get(Identifier.of(identifier));
				if (item != null) {
					Block block = Block.getBlockFromItem(item);
					if (block != Blocks.AIR) {
						resolved.add(block);
					}
				}
			} catch (IllegalArgumentException exception) {
				LOGGER.warn("Ignoring invalid BlockESP block identifier: {}", identifier, exception);
			}
		}

		if (!resolved.equals(selectedBlocks)) {
			selectedBlocks = Set.copyOf(resolved);
			resetScan();
			ticksUntilScan = 0;
		}
	}

	private void startScan(BlockPos playerPos) {
		int radius = range.value();
		minX = playerPos.getX() - radius;
		minZ = playerPos.getZ() - radius;
		maxX = playerPos.getX() + radius;
		maxZ = playerPos.getZ() + radius;
		startChunkX = minX >> 4;
		endChunkX = maxX >> 4;
		startChunkZ = minZ >> 4;
		endChunkZ = maxZ >> 4;
		chunkX = startChunkX;
		chunkZ = startChunkZ;
		scanningBlocks.clear();
		scanning = true;
	}

	private void advanceScan(ClientWorld clientWorld) {
		int chunksRemaining = CHUNKS_PER_TICK;
		while (chunkX <= endChunkX && chunksRemaining > 0) {
			chunksRemaining--;
			if (!clientWorld.isChunkLoaded(chunkX, chunkZ)) {
				advanceChunk();
				continue;
			}

			WorldChunk chunk = clientWorld.getChunk(chunkX, chunkZ);
			if (chunk == null) {
				advanceChunk();
				continue;
			}

			scanChunk(chunk);
			if (scanningBlocks.size() >= MAXIMUM_BLOCKS) {
				finishScan();
				return;
			}

			advanceChunk();
		}

		if (chunkX > endChunkX) {
			finishScan();
		}
	}

	private void advanceChunk() {
		if (++chunkZ > endChunkZ) {
			chunkZ = startChunkZ;
			chunkX++;
		}
	}

	private void scanChunk(WorldChunk chunk) {
		ChunkSection[] sections = chunk.getSectionArray();
		for (int sectionIndex = 0; sectionIndex < sections.length; sectionIndex++) {
			scanSection(chunk, sections[sectionIndex], sectionIndex);
			if (scanningBlocks.size() >= MAXIMUM_BLOCKS) {
				return;
			}
		}
	}

	private void scanSection(WorldChunk chunk, ChunkSection section, int sectionIndex) {
		int sectionY = chunk.getBottomY() + (sectionIndex << 4);
		if (section == null || section.isEmpty()
				|| !section.hasAny(state -> selectedBlocks.contains(state.getBlock()))) {
			return;
		}

		ChunkPos chunkPos = chunk.getPos();
		int startX = chunkPos.getStartX();
		int startZ = chunkPos.getStartZ();
		int localMinX = Math.max(minX, startX) - startX;
		int localMaxX = Math.min(maxX, startX + 15) - startX;
		int localMinZ = Math.max(minZ, startZ) - startZ;
		int localMaxZ = Math.min(maxZ, startZ + 15) - startZ;

		for (int x = localMinX; x <= localMaxX; x++) {
			for (int y = 0; y < 16; y++) {
				for (int z = localMinZ; z <= localMaxZ; z++) {
					if (selectedBlocks.contains(section.getBlockState(x, y, z).getBlock())) {
						scanningBlocks.add(new BlockPos(startX + x, sectionY + y, startZ + z));
						if (scanningBlocks.size() >= MAXIMUM_BLOCKS) {
							return;
						}
					}
				}
			}
		}
	}

	private void finishScan() {
		scanning = false;
		visibleBlocks.clear();
		visibleBlocks.addAll(scanningBlocks);
		scanningBlocks.clear();
		ticksUntilScan = RESCAN_INTERVAL;
	}

	private void resetScan() {
		scanning = false;
		visibleBlocks.clear();
		scanningBlocks.clear();
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null || client.player == null || visibleBlocks.isEmpty()) {
			return;
		}

		Camera camera = client.gameRenderer.getCamera();
		Vec3d cameraPosition = camera.getCameraPos();
		int redChannel = clamp(red.value());
		int greenChannel = clamp(green.value());
		int blueChannel = clamp(blue.value());
		int alphaChannel = clamp(alpha.value());
		int fillArgb = (alphaChannel << 24) | (redChannel << 16)
				| (greenChannel << 8) | blueChannel;
		int edgeArgb = 0xFF000000 | fillArgb & 0x00FFFFFF;
		int tracerArgb = 0xFF000000 | fillArgb & 0x00FFFFFF;

		VertexConsumer fill = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());
		VertexConsumer lines = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		var matrices = context.matrices().peek();

		for (BlockPos pos : visibleBlocks) {
			double minX = pos.getX() - cameraPosition.x + 0.001D;
			double minY = pos.getY() - cameraPosition.y + 0.001D;
			double minZ = pos.getZ() - cameraPosition.z + 0.001D;
			double maxX = pos.getX() - cameraPosition.x + 0.999D;
			double maxY = pos.getY() - cameraPosition.y + 0.999D;
			double maxZ = pos.getZ() - cameraPosition.z + 0.999D;

			ShapeRenderer.drawBoxFill(fill, matrices, minX, minY, minZ,
					maxX, maxY, maxZ, fillArgb, fillArgb);
			ShapeRenderer.drawBoxEdges(lines, matrices, minX, minY, minZ,
					maxX, maxY, maxZ, edgeArgb, 1.0F);

			if (tracer.value()) {
				Vec3d target = Vec3d.ofCenter(pos);
				Vec3d start = CameraView.start(camera, target);
				if (start != null) {
					ShapeRenderer.drawSegment(lines, matrices,
							start.x - cameraPosition.x, start.y - cameraPosition.y,
							start.z - cameraPosition.z,
							target.x - cameraPosition.x, target.y - cameraPosition.y,
							target.z - cameraPosition.z, tracerArgb, 1.0F);
				}
			}
		}
	}

	private static int clamp(int value) {
		return Math.max(0, Math.min(255, value));
	}
}
