package io.github.crashbugita.stockkeeperplus.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.simibubi.create.content.logistics.packagePort.PackagePortBlockEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Destinations offered in the address box menu: the most used ones first, then the addresses of the
 * Frogports and Postboxes the client has loaded.
 */
public final class Destinations {
	/** How many of the most used addresses go to the top of the menu. */
	public static final int TOP = 3;

	private Destinations() {}

	/** The most used addresses, most used first (ties: alphabetical). */
	public static List<String> mostUsed(Map<String, Integer> uses) {
		return byUse(uses).stream()
			.limit(TOP)
			.toList();
	}

	/** Every address used, most used first (ties: alphabetical). */
	public static List<String> byUse(Map<String, Integer> uses) {
		return uses.entrySet()
			.stream()
			.filter(e -> e.getValue() > 0 && !e.getKey()
				.isBlank())
			.sorted(Map.Entry.<String, Integer> comparingByValue()
				.reversed()
				.thenComparing(Map.Entry.comparingByKey()))
			.map(Map.Entry::getKey)
			.toList();
	}

	/** Addresses of the package ports (Frogports, Postboxes) in loaded chunks, alphabetical. */
	public static List<String> loadedPorts() {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || mc.player == null)
			return List.of();
		Set<String> found = new LinkedHashSet<>();
		ChunkPos center = mc.player.chunkPosition();
		int radius = mc.options.getEffectiveRenderDistance() + 1;
		for (int cx = center.x - radius; cx <= center.x + radius; cx++) {
			for (int cz = center.z - radius; cz <= center.z + radius; cz++) {
				LevelChunk chunk = level.getChunkSource()
					.getChunk(cx, cz, ChunkStatus.FULL, false);
				if (chunk == null)
					continue;
				for (BlockEntity blockEntity : chunk.getBlockEntities()
					.values()) {
					if (!(blockEntity instanceof PackagePortBlockEntity port) || port.addressFilter == null)
						continue;
					String address = port.addressFilter.trim();
					// A pattern (Ritiro*) accepts many addresses but is not one to send to.
					if (!address.isEmpty() && address.indexOf('*') < 0)
						found.add(address);
				}
			}
		}
		List<String> sorted = new ArrayList<>(found);
		sorted.sort(Comparator.comparing(String::toLowerCase));
		return sorted;
	}
}
