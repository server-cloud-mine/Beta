package com.birowo.client.features.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.packet.s2c.play.LightData;
import net.minecraft.util.math.BlockPos;

/**
 * Keeps block-light values from light packets already delivered to the client.
 */
public final class ServerLightCache {
	private static final int MIN_Y = -12;
	private static final int MAX_Y = 80;
	private static final int NIBBLE_ARRAY_LENGTH = 2048;
	private static final ServerLightCache INSTANCE = new ServerLightCache();

	private final Map<SectionKey, short[]> lightFiveCells = new ConcurrentHashMap<>();
	private ClientWorld world;

	private ServerLightCache() {
	}

	public static ServerLightCache get() {
		return INSTANCE;
	}

	public synchronized void ingest(int chunkX, int chunkZ, LightData data, ClientWorld currentWorld) {
		if (currentWorld == null || data == null) {
			return;
		}
		if (world != currentWorld) {
			clear();
			world = currentWorld;
		}

		int firstSectionY = (currentWorld.getBottomY() >> 4) - 1;
		BitSet initialized = data.getInitedBlock();
		BitSet empty = data.getUninitedBlock();
		List<byte[]> updates = data.getBlockNibbles();
		int updateIndex = 0;
		for (int bit = initialized.nextSetBit(0); bit >= 0; bit = initialized.nextSetBit(bit + 1)) {
			byte[] light = updateIndex < updates.size() ? updates.get(updateIndex) : null;
			updateIndex++;
			int sectionY = firstSectionY + bit;
			if (light == null || light.length != NIBBLE_ARRAY_LENGTH || !isTrackedSection(sectionY)) {
				continue;
			}
			SectionKey key = new SectionKey(chunkX, sectionY, chunkZ);
			cacheLightFive(key, light);
		}

		for (int bit = empty.nextSetBit(0); bit >= 0; bit = empty.nextSetBit(bit + 1)) {
			int sectionY = firstSectionY + bit;
			if (!isTrackedSection(sectionY)) {
				continue;
			}
			SectionKey key = new SectionKey(chunkX, sectionY, chunkZ);
			lightFiveCells.remove(key);
		}
	}

	synchronized void clear() {
		lightFiveCells.clear();
		world = null;
	}

	public void removeChunk(int chunkX, int chunkZ) {
		lightFiveCells.keySet().removeIf(key -> key.chunkX == chunkX && key.chunkZ == chunkZ);
	}

	public List<BlockPos> lightFivePositions(int chunkX, int chunkZ) {
		List<BlockPos> positions = new ArrayList<>();
		int baseX = chunkX << 4;
		int baseZ = chunkZ << 4;
		int minSection = Math.floorDiv(MIN_Y, 16);
		int maxSection = Math.floorDiv(MAX_Y, 16);
		for (int sectionY = minSection; sectionY <= maxSection; sectionY++) {
			short[] cells = lightFiveCells.get(new SectionKey(chunkX, sectionY, chunkZ));
			if (cells == null) {
				continue;
			}
			int baseY = sectionY << 4;
			for (short packed : cells) {
				int index = packed & 0xFFFF;
				int y = baseY + (index >>> 8);
				if (y >= MIN_Y && y <= MAX_Y) {
					positions.add(new BlockPos(baseX + (index & 15), y, baseZ + (index >>> 4 & 15)));
				}
			}
		}
		return positions;
	}

	private static boolean isTrackedSection(int sectionY) {
		int minSection = Math.floorDiv(MIN_Y, 16);
		int maxSection = Math.floorDiv(MAX_Y, 16);
		return sectionY >= minSection && sectionY <= maxSection;
	}

	private void cacheLightFive(SectionKey key, byte[] nibbles) {
		short[] found = new short[16];
		int count = 0;
		for (int index = 0; index < 4096; index++) {
			int packedByte = nibbles[index >> 1] & 0xFF;
			int light = (index & 1) == 0 ? packedByte & 0xF : packedByte >>> 4 & 0xF;
			if (light != 5) {
				continue;
			}
			if (count == found.length) {
				found = Arrays.copyOf(found, found.length * 2);
			}
			found[count++] = (short) index;
		}
		if (count == 0) {
			lightFiveCells.remove(key);
		} else {
			lightFiveCells.put(key, Arrays.copyOf(found, count));
		}
	}

	private record SectionKey(int chunkX, int sectionY, int chunkZ) {
	}
}
