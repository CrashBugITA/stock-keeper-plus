package io.github.crashbugita.stockkeeperplus.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import io.github.crashbugita.stockkeeperplus.StockKeeperPlus;

import net.neoforged.fml.loading.FMLPaths;

/**
 * Where the mod keeps what it remembers on this computer (favorites, saved orders and searches,
 * gauge and storage caches, storage groups): the stockkeeperplus/ folder of the game directory.
 * <p>
 * It is kept out of config/ on purpose: modpacks ship config/, and this is player data, not
 * settings. Versions up to 0.5.0 wrote it to config/stockkeeperplus/; {@link #migrate()} moves it
 * once. The settings stay in config/stockkeeperplus-client.toml.
 */
public final class DataDir {
	public static final Path ROOT = FMLPaths.GAMEDIR.get()
		.resolve(StockKeeperPlus.MOD_ID);

	private static final Path OLD_ROOT = FMLPaths.CONFIGDIR.get()
		.resolve(StockKeeperPlus.MOD_ID);

	private DataDir() {}

	public static Path resolve(String name) {
		return ROOT.resolve(name);
	}

	/**
	 * Moves config/stockkeeperplus/ to the new folder, if there is an old one. Files that already
	 * exist in the new folder win. Never fails the game: on an error the old files stay where they
	 * are and the mod starts with the new (possibly empty) folder.
	 */
	public static void migrate() {
		if (!Files.isDirectory(OLD_ROOT))
			return;
		try {
			if (!Files.exists(ROOT)) {
				try {
					Files.move(OLD_ROOT, ROOT);
					StockKeeperPlus.LOGGER.info("Moved saved data from {} to {}", OLD_ROOT, ROOT);
					return;
				} catch (IOException e) {
					// Different file systems or a locked folder: copy file by file below.
				}
			}
			List<Path> files;
			try (Stream<Path> walk = Files.walk(OLD_ROOT)) {
				files = walk.filter(Files::isRegularFile)
					.toList();
			}
			for (Path from : files) {
				Path to = ROOT.resolve(OLD_ROOT.relativize(from)
					.toString());
				if (Files.exists(to))
					continue;
				Files.createDirectories(to.getParent());
				Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
			}
			deleteTree(OLD_ROOT);
			StockKeeperPlus.LOGGER.info("Moved saved data from {} to {}", OLD_ROOT, ROOT);
		} catch (IOException e) {
			StockKeeperPlus.LOGGER.error("Could not move saved data from {} to {}", OLD_ROOT, ROOT, e);
		}
	}

	private static void deleteTree(Path dir) throws IOException {
		List<Path> paths;
		try (Stream<Path> walk = Files.walk(dir)) {
			paths = walk.sorted(Comparator.reverseOrder())
				.toList();
		}
		for (Path path : paths)
			Files.deleteIfExists(path);
	}
}
