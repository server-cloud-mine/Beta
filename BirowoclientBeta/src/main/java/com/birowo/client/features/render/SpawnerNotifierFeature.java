package com.birowo.client.features.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.util.ScreenProjection;
import com.birowo.client.platform.render.CameraView;
import com.birowo.client.platform.render.HudRenderable;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.ViewProjection;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Marks mob spawners observed in chunks already loaded by the client.
 */
public final class SpawnerNotifierFeature extends Feature implements WorldRenderable, HudRenderable {
	private static final long SCAN_BUDGET_NANOS = 2_000_000L;
	private static final long REFRESH_INTERVAL_MS = 1_000L;
	private static final long ALERT_DURATION_MS = 3_000L;
	private static final int MAX_CHUNKS_PER_TICK = 8;
	private static final int MAX_MARKS = 32;
	private static final int RED = 0xFFFF3030;

	private final ConfigValue<Boolean> tracer = setting(ConfigValues.ofBoolean("tracer", false));
	private final ConfigValue<Boolean> notification = setting(ConfigValues.ofBoolean("notification", true));
	private final ConfigValue<Boolean> background = setting(ConfigValues.ofBoolean("background", true));

	private final Map<BlockPos, String> marks = new HashMap<>();
	private ClientWorld world;
	private List<ChunkPos> pending = List.of();
	private int scanIndex;
	private int ticks;
	private long lastScanAt;
	private String alert = "";
	private long alertUntil;

	public SpawnerNotifierFeature() {
		super("spawner-notifier", "SpawnerNotifier",
				"Shows underground mob spawners in loaded chunks with a red sky beam.",
				FeatureCategory.RENDER);
	}

	@Override
	protected void onEnable() {
		reset();
		world = null;
	}

	@Override
	protected void onDisable() {
		reset();
		world = null;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			reset();
			world = null;
			return;
		}

		if (client.world != world) {
			reset();
			world = client.world;
		}

		long now = System.currentTimeMillis();
		marks.entrySet().removeIf(entry -> {
			BlockPos pos = entry.getKey();
			return !client.world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4);
		});

		if (++ticks >= 20 && pending.isEmpty()) {
			ticks = 0;
			if (now - lastScanAt >= REFRESH_INTERVAL_MS) {
				pending = collectLoadedChunks(client);
				scanIndex = 0;
				lastScanAt = now;
			}
		}

		long deadline = System.nanoTime() + SCAN_BUDGET_NANOS;
		int processed = 0;
		while (scanIndex < pending.size() && processed < MAX_CHUNKS_PER_TICK
				&& System.nanoTime() < deadline) {
			ChunkPos chunkPos = pending.get(scanIndex++);
			processed++;
			WorldChunk chunk = client.world.getChunkManager()
					.getChunk(chunkPos.x, chunkPos.z, ChunkStatus.FULL, false)
					instanceof WorldChunk loaded ? loaded : null;
			if (chunk == null) {
				continue;
			}
			for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
				if (!(blockEntity instanceof MobSpawnerBlockEntity spawner)
						|| !isUnderground(client.world, spawner.getPos())) {
					continue;
				}

				BlockPos pos = spawner.getPos().toImmutable();
				String mobName = getMobName(spawner, client.world);
				String previous = marks.put(pos, mobName);
				if (previous == null && notification.value()) {
					alert = "Spawner detected: " + mobName + " at " + pos.getX() + ", "
							+ pos.getY() + ", " + pos.getZ();
					alertUntil = now + ALERT_DURATION_MS;
				}
			}
			trimMarks(client);
		}

		if (scanIndex >= pending.size()) {
			pending = List.of();
			scanIndex = 0;
		}
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || marks.isEmpty()) {
			return;
		}

		Camera camera = client.gameRenderer.getCamera();
		Vec3d eye = camera.getCameraPos();
		MatrixStack.Entry entry = context.matrices().peek();
		VertexConsumer lines = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		for (Map.Entry<BlockPos, String> mark : visibleMarks(client)) {
			BlockPos pos = mark.getKey();
			Vec3d target = Vec3d.ofCenter(pos);
			Vec3d sky = new Vec3d(target.x, client.world.getTopYInclusive() + 1.0D, target.z);
			ShapeRenderer.drawSegment(lines, entry,
					target.x - eye.x, target.y - eye.y, target.z - eye.z,
					sky.x - eye.x, sky.y - eye.y, sky.z - eye.z, RED, 2.5F);

			if (tracer.value()) {
				Vec3d start = CameraView.start(camera, target);
				if (start != null) {
					ShapeRenderer.drawSegment(lines, entry, start.x - eye.x, start.y - eye.y,
							start.z - eye.z, target.x - eye.x, target.y - eye.y,
							target.z - eye.z, RED, 1.5F);
				}
			}
		}
	}

	@Override
	public void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			return;
		}

		int width = context.getScaledWindowWidth();
		int height = context.getScaledWindowHeight();
		for (Map.Entry<BlockPos, String> mark : visibleMarks(client)) {
			BlockPos pos = mark.getKey();
			ScreenProjection.ScreenPoint projected = ViewProjection.project(
					client, Vec3d.ofCenter(pos), width, height);
			if (projected == null) {
				continue;
			}
			drawSpawnerTag(context, client, pos, mark.getValue(), projected.x(), projected.y(), background.value());
		}
		if (notification.value() && System.currentTimeMillis() <= alertUntil) {
			Text message = Text.literal(alert);
			int textWidth = client.textRenderer.getWidth(message);
			int x = (width - textWidth) / 2;
			context.fill(x - 8, 24, x + textWidth + 8, 44, 0xD0000000);
			context.drawText(client.textRenderer, message, x, 30, RED, true);
		}
	}

	private static void drawSpawnerTag(DrawContext context, MinecraftClient client, BlockPos pos,
			String mobName, double screenX, double screenY, boolean drawBackground) {
		String title = client.textRenderer.trimToWidth("Spawner: " + mobName, 112);
		String details = client.textRenderer.trimToWidth(
				pos.getX() + ", " + pos.getY() + ", " + pos.getZ(), 112);
		int width = Math.min(124, Math.max(client.textRenderer.getWidth(title),
				client.textRenderer.getWidth(details)) + 12);
		int height = 22;
		int left = Math.max(4, Math.min(context.getScaledWindowWidth() - width - 4,
				(int) Math.round(screenX) - width / 2));
		int top = (int) Math.round(screenY) - height / 2;
		top = Math.max(4, Math.min(context.getScaledWindowHeight() - height - 4, top));
		int right = left + width;
		int bottom = top + height;

		if (drawBackground) {
			context.fill(left, top, right, bottom, 0xD0000000);
			context.fill(left, top, right, top + 1, RED);
		}
		context.drawTextWithShadow(client.textRenderer, title, left + 6, top + 2, 0xFFF2F5F8);
		context.drawTextWithShadow(client.textRenderer, details, left + 6, top + 12, 0xFFB4BDC7);
	}

	private static List<ChunkPos> collectLoadedChunks(MinecraftClient client) {
		ChunkPos center = client.player.getChunkPos();
		int radius = Math.min(client.options.getViewDistance().getValue(), 32);
		List<ChunkPos> chunks = new ArrayList<>();
		for (int x = center.x - radius; x <= center.x + radius; x++) {
			for (int z = center.z - radius; z <= center.z + radius; z++) {
				if (client.world.isChunkLoaded(x, z)) {
					chunks.add(new ChunkPos(x, z));
				}
			}
		}
		chunks.sort(Comparator.comparingLong(pos -> {
			long dx = (long) pos.x - center.x;
			long dz = (long) pos.z - center.z;
			return dx * dx + dz * dz;
		}));
		return chunks;
	}

	private static boolean isUnderground(ClientWorld world, BlockPos pos) {
		return pos.getY() <= world.getTopY(Heightmap.Type.MOTION_BLOCKING,
				pos.getX(), pos.getZ()) - 5;
	}

	private static String getMobName(MobSpawnerBlockEntity spawner, ClientWorld world) {
		Entity entity = spawner.getLogic().getRenderedEntity(world, spawner.getPos());
		if (entity == null) {
			return "unknown";
		}
		String id = Registries.ENTITY_TYPE.getId(entity.getType()).getPath();
		return formatMobId(id);
	}

	static String formatMobId(String id) {
		String[] words = id.split("_");
		StringBuilder name = new StringBuilder();
		for (String word : words) {
			if (word.isEmpty()) {
				continue;
			}
			if (name.length() > 0) {
				name.append(' ');
			}
			name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return name.toString();
	}

	private List<Map.Entry<BlockPos, String>> visibleMarks(MinecraftClient client) {
		ChunkPos center = client.player.getChunkPos();
		List<Map.Entry<BlockPos, String>> visible = new ArrayList<>();
		for (Map.Entry<BlockPos, String> entry : marks.entrySet()) {
			BlockPos pos = entry.getKey();
			if (!client.world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
				continue;
			}
			visible.add(entry);
		}
		visible.sort(Comparator.comparingLong(entry -> {
			long dx = (long) (entry.getKey().getX() >> 4) - center.x;
			long dz = (long) (entry.getKey().getZ() >> 4) - center.z;
			return dx * dx + dz * dz;
		}));
		return visible.size() <= MAX_MARKS ? visible : visible.subList(0, MAX_MARKS);
	}

	private void trimMarks(MinecraftClient client) {
		List<Map.Entry<BlockPos, String>> visible = visibleMarks(client);
		if (visible.size() >= MAX_MARKS) {
			marks.keySet().retainAll(visible.stream().map(Map.Entry::getKey).toList());
		}
	}

	private void reset() {
		marks.clear();
		pending = List.of();
		scanIndex = 0;
		ticks = 0;
		lastScanAt = 0L;
		alert = "";
		alertUntil = 0L;
	}

}