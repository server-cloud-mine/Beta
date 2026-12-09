package com.birowo.client.platform.world;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.util.math.ChunkPos;

/**
 * Keeps track of chunks whose scan results may have become stale.
 */
public final class BlockScanChanges {
	private final Set<Long> chunks = ConcurrentHashMap.newKeySet();

	public void add(long chunk) {
		chunks.add(chunk);
	}

	public boolean remove(long chunk) {
		return chunks.remove(chunk);
	}

	public Set<Long> snapshot() {
		return Set.copyOf(chunks);
	}

	public void retainWithin(ChunkPos centre, int radius) {
		chunks.removeIf(key -> {
			ChunkPos position = new ChunkPos(key);
			return Math.abs((long) position.x - centre.x) > radius
					|| Math.abs((long) position.z - centre.z) > radius;
		});
	}

	public void clear() {
		chunks.clear();
	}
}
