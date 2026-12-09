package com.birowo.client.features.render;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.render.CameraView;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Finds ancient debris in the loaded chunks near the player.
 */
public final class NetheriteFinderFeature extends Feature implements WorldRenderable {
	private static final Logger LOGGER = LoggerFactory.getLogger("BirowoClient/NetheriteFinder");
	private static final int MAXIMUM_BLOCKS = 512;
	private static final int MAXIMUM_BOXES = 256;
	private static final int MAXIMUM_ANNOUNCED = 8192;

	private final MinecraftClient client = MinecraftClient.getInstance();
	private final ConfigValue<ViewMode> viewMode = setting(ConfigValues.ofEnum("view", ViewMode.BLOCK_AND_BOX));
	private final ConfigValue<Boolean> exposedOnly = setting(ConfigValues.ofBoolean("exposed_only", true));
	private final ConfigValue<Integer> sectionLimit = setting(ConfigValues.ofInt("section_limit", 8, 1, 64));
	private final ConfigValue<Boolean> tracers = setting(ConfigValues.ofBoolean("tracers", true));
	private final ConfigValue<Boolean> announceFinds = setting(ConfigValues.ofBoolean("announce_finds", true));

	private final AtomicBoolean scanRunning = new AtomicBoolean();
	private final Set<Long> announcedBlocks = new HashSet<>();

	private volatile List<DebrisBox> debrisBoxes = List.of();
	private volatile List<BlockPos> debrisBlocks = List.of();
	private volatile int worldIdentity;

	private ExecutorService worker;
	private int scanTicks;

	public NetheriteFinderFeature() {
		super("netheritefinder", "Netherite Finder",
				"Finds ancient debris in nearby loaded chunks.", FeatureCategory.RENDER);
		viewMode.format(ViewMode::displayName);
	}

	@Override
	protected void onEnable() {
		scanTicks = 0;
		worldIdentity = 0;
		debrisBoxes = List.of();
		debrisBlocks = List.of();
		announcedBlocks.clear();
		scanRunning.set(false);
		worker = Executors.newSingleThreadExecutor(task -> {
			Thread thread = new Thread(task, "BirowoClient/NetheriteFinder");
			thread.setDaemon(true);
			return thread;
		});
	}

	@Override
	protected void onDisable() {
		if (worker != null) {
			worker.shutdownNow();
			worker = null;
		}

		debrisBoxes = List.of();
		debrisBlocks = List.of();
		announcedBlocks.clear();
		scanRunning.set(false);
	}

	@Override
	public void onTick() {
		if (client.world == null || client.player == null) {
			return;
		}

		int currentWorld = System.identityHashCode(client.world);
		if (worldIdentity != currentWorld) {
			worldIdentity = currentWorld;
			debrisBoxes = List.of();
			debrisBlocks = List.of();
			announcedBlocks.clear();
		}

		if (announceFinds.value()) {
			announceNewFinds();
		} else {
			announcedBlocks.clear();
		}

		if (++scanTicks < 20) {
			return;
		}
		scanTicks = 0;

		ExecutorService executor = worker;
		if (executor == null || executor.isShutdown() || !scanRunning.compareAndSet(false, true)) {
			return;
		}

		double playerX = client.player.getX();
		double playerY = client.player.getY();
		double playerZ = client.player.getZ();
		int radius = client.options.getViewDistance().getValue();
		ChunkPos centre = client.player.getChunkPos();
		List<WorldChunk> chunks = new ArrayList<>();

		for (int x = centre.x - radius; x <= centre.x + radius; x++) {
			for (int z = centre.z - radius; z <= centre.z + radius; z++) {
				if (client.world.isChunkLoaded(x, z)) {
					chunks.add(client.world.getChunk(x, z));
				}
			}
		}

		int capturedWorld = currentWorld;
		boolean filterExposed = exposedOnly.value();
		int capturedSectionLimit = sectionLimit.value();

		try {
			executor.submit(() -> {
				try {
					ScanResult result = scan(chunks, filterExposed, capturedSectionLimit,
							playerX, playerY, playerZ);
					if (capturedWorld == worldIdentity) {
						debrisBoxes = result.boxes();
						debrisBlocks = result.blocks();
					}
				} catch (RuntimeException exception) {
					LOGGER.error("Could not scan for ancient debris", exception);
				} finally {
					scanRunning.set(false);
				}
			});
		} catch (RejectedExecutionException exception) {
			scanRunning.set(false);
			LOGGER.warn("Ancient debris scan was rejected because its worker is shutting down", exception);
		}
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		if (client.world == null || client.player == null || debrisBoxes.isEmpty()) {
			return;
		}

		Camera camera = client.gameRenderer.getCamera();
		Vec3d cameraPosition = camera.getCameraPos();
		var matrices = context.matrices().peek();
		ViewMode mode = viewMode.value();
		boolean drawBlocks = mode != ViewMode.BOX;
		boolean drawBoxes = mode != ViewMode.BLOCK;
		VertexConsumer fill = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());
		VertexConsumer lines = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		int blockFill = 0x8040FF70;
		int blockEdge = 0xFFFF5A31;
		int boxFill = 0x5040FF70;
		int boxEdge = 0xFF40FF70;

		if (drawBlocks) {
			for (BlockPos pos : debrisBlocks) {
				double minX = pos.getX() - cameraPosition.x;
				double minY = pos.getY() - cameraPosition.y;
				double minZ = pos.getZ() - cameraPosition.z;
				ShapeRenderer.drawBoxFill(fill, matrices, minX, minY, minZ,
						minX + 1.0D, minY + 1.0D, minZ + 1.0D, blockFill, blockFill);
				ShapeRenderer.drawBoxEdges(lines, matrices, minX, minY, minZ,
						minX + 1.0D, minY + 1.0D, minZ + 1.0D, blockEdge, 1.5F);
			}
		}

		for (DebrisBox box : debrisBoxes) {
			if (!drawBoxes && box.exact()) {
				continue;
			}

			double minX = box.minX() - cameraPosition.x;
			double minY = box.minY() - cameraPosition.y;
			double minZ = box.minZ() - cameraPosition.z;
			double maxX = box.maxX() - cameraPosition.x;
			double maxY = box.maxY() - cameraPosition.y;
			double maxZ = box.maxZ() - cameraPosition.z;
			int fillColour = box.exact() ? boxFill : 0x281EAAFF;
			int edgeColour = box.exact() ? boxEdge : 0xC81EAAFF;
			ShapeRenderer.drawBoxFill(fill, matrices, minX, minY, minZ, maxX, maxY, maxZ,
					fillColour, fillColour);
			ShapeRenderer.drawBoxEdges(lines, matrices, minX, minY, minZ, maxX, maxY, maxZ,
					edgeColour, box.exact() ? 2.0F : 1.0F);
		}

		if (tracers.value()) {
			for (DebrisBox box : debrisBoxes) {
				Vec3d target = new Vec3d((box.minX() + box.maxX()) * 0.5D,
						(box.minY() + box.maxY()) * 0.5D, (box.minZ() + box.maxZ()) * 0.5D);
				Vec3d start = CameraView.start(camera, target);
				if (start == null) {
					continue;
				}

				ShapeRenderer.drawSegment(lines, matrices,
						start.x - cameraPosition.x, start.y - cameraPosition.y, start.z - cameraPosition.z,
						target.x - cameraPosition.x, target.y - cameraPosition.y, target.z - cameraPosition.z,
						0xFFFF3CDC, 1.2F);
			}
		}

		for (var entity : client.world.getEntities()) {
			if (!(entity instanceof ItemEntity item) || !item.getStack().isOf(Items.ANCIENT_DEBRIS)) {
				continue;
			}

			Box box = item.getBoundingBox();
			ShapeRenderer.drawBoxEdges(lines, matrices,
					box.minX - cameraPosition.x, box.minY - cameraPosition.y, box.minZ - cameraPosition.z,
					box.maxX - cameraPosition.x, box.maxY - cameraPosition.y, box.maxZ - cameraPosition.z,
					blockEdge, 2.0F);
		}
	}

	private void announceNewFinds() {
		int announced = 0;
		for (BlockPos pos : debrisBlocks) {
			if (!announcedBlocks.add(pos.asLong())) {
				continue;
			}

			if (announced++ < 3) {
				client.player.sendMessage(net.minecraft.text.Text.literal(
						"§aAncient Debris found! §f" + pos.getX() + " " + pos.getY() + " " + pos.getZ()), false);
			}
		}

		if (announcedBlocks.size() > MAXIMUM_ANNOUNCED) {
			announcedBlocks.clear();
		}
	}

	private static ScanResult scan(List<WorldChunk> chunks, boolean onlyExposed, int ghostLimit,
			double playerX, double playerY, double playerZ) {
		Map<Long, WorldChunk> byPosition = new HashMap<>();
		for (WorldChunk chunk : chunks) {
			byPosition.put(chunk.getPos().toLong(), chunk);
		}

		List<DebrisBox> exactBoxes = new ArrayList<>();
		List<DebrisBox> emptySections = new ArrayList<>();
		List<BlockPos> blocks = new ArrayList<>();

		for (WorldChunk chunk : chunks) {
			ChunkSection[] sections = chunk.getSectionArray();
			int bottomSection = chunk.getBottomSectionCoord();
			ChunkPos chunkPos = chunk.getPos();

			for (int index = 0; index < sections.length; index++) {
				ChunkSection section = sections[index];
				if (section == null || section.isEmpty()
						|| !section.hasAny(state -> state.isOf(Blocks.ANCIENT_DEBRIS))) {
					continue;
				}

				int sectionY = (bottomSection + index) << 4;
				List<BlockPos> found = collect(section, chunkPos.getStartX(), sectionY, chunkPos.getStartZ());
				if (found.isEmpty()) {
					emptySections.add(new DebrisBox(chunkPos.getStartX(), sectionY, chunkPos.getStartZ(),
							chunkPos.getStartX() + 16.0D, sectionY + 16.0D, chunkPos.getStartZ() + 16.0D, false));
					continue;
				}

				if (onlyExposed) {
					found.removeIf(pos -> !exposed(byPosition, pos.getX(), pos.getY(), pos.getZ()));
				}

				if (found.isEmpty()) {
					continue;
				}

				blocks.addAll(found);
				exactBoxes.addAll(cluster(found));
			}
		}

		Comparator<DebrisBox> boxDistance = Comparator.comparingDouble(box ->
				distanceSquared((box.minX() + box.maxX()) * 0.5D, (box.minY() + box.maxY()) * 0.5D,
						(box.minZ() + box.maxZ()) * 0.5D, playerX, playerY, playerZ));
		exactBoxes.sort(boxDistance);
		emptySections.sort(boxDistance);
		blocks.sort(Comparator.comparingDouble(pos ->
				distanceSquared(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
						playerX, playerY, playerZ)));

		List<DebrisBox> boxes = new ArrayList<>(Math.min(MAXIMUM_BOXES, exactBoxes.size())
				+ Math.min(ghostLimit, emptySections.size()));
		boxes.addAll(exactBoxes.subList(0, Math.min(MAXIMUM_BOXES, exactBoxes.size())));
		boxes.addAll(emptySections.subList(0, Math.min(ghostLimit, emptySections.size())));
		return new ScanResult(List.copyOf(boxes),
				List.copyOf(blocks.subList(0, Math.min(MAXIMUM_BLOCKS, blocks.size()))));
	}

	private static List<BlockPos> collect(ChunkSection section, int startX, int startY, int startZ) {
		List<BlockPos> found = new ArrayList<>();
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				for (int z = 0; z < 16; z++) {
					if (section.getBlockState(x, y, z).isOf(Blocks.ANCIENT_DEBRIS)) {
						found.add(new BlockPos(startX + x, startY + y, startZ + z));
					}
				}
			}
		}
		return found;
	}

	private static List<DebrisBox> cluster(List<BlockPos> positions) {
		boolean[] visited = new boolean[positions.size()];
		List<DebrisBox> boxes = new ArrayList<>();

		for (int index = 0; index < positions.size(); index++) {
			if (visited[index]) {
				continue;
			}

			int minX = Integer.MAX_VALUE;
			int minY = Integer.MAX_VALUE;
			int minZ = Integer.MAX_VALUE;
			int maxX = Integer.MIN_VALUE;
			int maxY = Integer.MIN_VALUE;
			int maxZ = Integer.MIN_VALUE;
			ArrayDeque<Integer> queue = new ArrayDeque<>();
			queue.add(index);
			visited[index] = true;

			while (!queue.isEmpty()) {
				BlockPos current = positions.get(queue.removeFirst());
				minX = Math.min(minX, current.getX());
				minY = Math.min(minY, current.getY());
				minZ = Math.min(minZ, current.getZ());
				maxX = Math.max(maxX, current.getX() + 1);
				maxY = Math.max(maxY, current.getY() + 1);
				maxZ = Math.max(maxZ, current.getZ() + 1);

				for (int candidate = 0; candidate < positions.size(); candidate++) {
					if (visited[candidate]) {
						continue;
					}
					BlockPos other = positions.get(candidate);
					int gap = Math.max(Math.abs(current.getX() - other.getX()),
							Math.max(Math.abs(current.getY() - other.getY()),
									Math.abs(current.getZ() - other.getZ())));
					if (gap <= 2) {
						visited[candidate] = true;
						queue.addLast(candidate);
					}
				}
			}

			boxes.add(new DebrisBox(minX, minY, minZ, maxX, maxY, maxZ, true));
		}

		return boxes;
	}

	private static boolean exposed(Map<Long, WorldChunk> chunks, int x, int y, int z) {
		return airOrLava(chunks, x + 1, y, z) || airOrLava(chunks, x - 1, y, z)
				|| airOrLava(chunks, x, y + 1, z) || airOrLava(chunks, x, y - 1, z)
				|| airOrLava(chunks, x, y, z + 1) || airOrLava(chunks, x, y, z - 1);
	}

	private static boolean airOrLava(Map<Long, WorldChunk> chunks, int x, int y, int z) {
		WorldChunk chunk = chunks.get(ChunkPos.toLong(x >> 4, z >> 4));
		if (chunk == null) {
			return false;
		}

		BlockState state = chunk.getBlockState(new BlockPos(x, y, z));
		return state.isAir() || state.isOf(Blocks.LAVA);
	}

	private static double distanceSquared(double x, double y, double z, double originX, double originY,
			double originZ) {
		double dx = x - originX;
		double dy = y - originY;
		double dz = z - originZ;
		return dx * dx + dy * dy + dz * dz;
	}

	private enum ViewMode {
		BLOCK("Block"),
		BOX("Box"),
		BLOCK_AND_BOX("Block + Box");

		private final String displayName;

		ViewMode(String displayName) {
			this.displayName = displayName;
		}

		private String displayName() {
			return displayName;
		}
	}

	private record DebrisBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
			boolean exact) {
	}

	private record ScanResult(List<DebrisBox> boxes, List<BlockPos> blocks) {
	}
}
