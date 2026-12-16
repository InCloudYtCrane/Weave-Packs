package cn.ataraxia.weavepacks.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreIsolationTest {

	private static final Path CORE_SOURCES = findCoreSources();

	/**
	 * Resolves the core source root for both layouts: the classic single-version
	 * project (working directory is the repo root) and the multi-version workspace
	 * (working directory is versions/&lt;mc&gt;). Walks up from the working directory.
	 */
	private static Path findCoreSources() {
		Path relative = Path.of("src", "main", "java", "cn", "ataraxia", "weavepacks", "core");
		for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
			Path candidate = dir.resolve(relative);
			if (Files.isDirectory(candidate)) {
				return candidate;
			}
		}
		return relative;
	}

	private static final List<String> FORBIDDEN = List.of(
			"net.minecraft",
			"net.fabricmc",
			"com.mojang.blaze3d",
			"org.spongepowered");

	@Test
	void coreHasNoMinecraftOrFabricDependencies() throws IOException {
		assertTrue(Files.isDirectory(CORE_SOURCES), "core source root must exist: " + CORE_SOURCES.toAbsolutePath());

		List<Path> sources = new ArrayList<>();
		try (Stream<Path> walk = Files.walk(CORE_SOURCES)) {
			walk.filter(path -> path.toString().endsWith(".java")).forEach(sources::add);
		}
		assertFalse(sources.isEmpty(), "core must contain at least one source file");

		List<String> violations = new ArrayList<>();
		for (Path source : sources) {
			List<String> lines = Files.readAllLines(source);
			for (int i = 0; i < lines.size(); i++) {
				String line = lines.get(i);
				for (String forbidden : FORBIDDEN) {
					if (line.contains(forbidden)) {
						violations.add(source + ":" + (i + 1) + " references " + forbidden);
					}
				}
			}
		}

		assertTrue(violations.isEmpty(), "core must not depend on Minecraft/Fabric: " + violations);
	}
}
