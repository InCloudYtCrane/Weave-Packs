package cn.ataraxia.weavepacks.core.hash;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackShapeTest {

	private static List<String> paths(int count, String prefix) {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			out.add(prefix + "/asset_" + i + ".png");
		}
		return out;
	}

	@Test
	void orderOfPathsDoesNotMatter() {
		List<String> forward = paths(50, "assets");
		List<String> backward = new ArrayList<>(forward);
		Collections.reverse(backward);

		assertEquals(PackShape.ofPaths(forward).hex(), PackShape.ofPaths(backward).hex());
	}

	@Test
	void identicalPathSetsHaveFullSimilarity() {
		PackShape a = PackShape.ofPaths(paths(200, "assets"));
		PackShape b = PackShape.ofPaths(paths(200, "assets"));

		assertEquals(1.0, a.similarity(b), 1e-9);
	}

	@Test
	void unrelatedPathSetsAreNearlyDisjoint() {
		PackShape a = PackShape.ofPaths(paths(300, "assets/alpha"));
		PackShape b = PackShape.ofPaths(paths(300, "assets/beta"));

		assertTrue(a.similarity(b) < 0.2, "two unrelated packs must not look alike");
	}

	@Test
	void aVersionBumpKeepsMostOfTheSimilarity() {
		List<String> old = paths(400, "assets/block");
		List<String> upgraded = new ArrayList<>(old);

		for (int i = 0; i < 20; i++) {
			upgraded.add("assets/block/added_" + i + ".png");
		}
		for (int i = 0; i < 10; i++) {
			upgraded.remove("assets/block/asset_" + i + ".png");
		}

		double score = PackShape.ofPaths(old).similarity(PackShape.ofPaths(upgraded));
		assertTrue(score > 0.75, "expected a high score for a version bump, got " + score);
	}

	@Test
	void directoryAndZipProduceTheSameFingerprint(@TempDir Path dir) throws Exception {
		Path packDir = dir.resolve("pack");
		Files.createDirectories(packDir.resolve("assets/demo"));
		Files.writeString(packDir.resolve("pack.mcmeta"), "{\"pack\":{\"pack_format\":34}}");
		Files.writeString(packDir.resolve("assets/demo/icon.png"), "not really a png");

		Path zip = dir.resolve("pack.zip");
		try (OutputStream out = Files.newOutputStream(zip); ZipOutputStream zos = new ZipOutputStream(out)) {
			zos.putNextEntry(new ZipEntry("pack.mcmeta"));
			zos.write("{\"pack\":{\"pack_format\":34}}".getBytes(StandardCharsets.UTF_8));
			zos.closeEntry();
			zos.putNextEntry(new ZipEntry("assets/demo/icon.png"));
			zos.write("not really a png".getBytes(StandardCharsets.UTF_8));
			zos.closeEntry();
		}

		assertEquals(PackShape.ofDirectory(packDir).hex(), PackShape.ofZip(zip).hex());
	}

	@Test
	void excludedFilesDoNotCount(@TempDir Path dir) throws Exception {
		Path packDir = dir.resolve("pack");
		Files.createDirectories(packDir);
		Files.writeString(packDir.resolve("pack.mcmeta"), "{}");

		PackShape clean = PackShape.ofDirectory(packDir);

		Files.writeString(packDir.resolve(".DS_Store"), "junk");
		assertEquals(clean.hex(), PackShape.ofDirectory(packDir).hex());
	}

	@Test
	void hexRoundTrip() {
		PackShape shape = PackShape.ofPaths(paths(10, "x"));
		String hex = shape.hex();

		assertEquals(PackShape.HEX_LENGTH, hex.length());
		assertTrue(PackShape.isValidHex(hex));

		PackShape parsed = PackShape.parse(hex);
		assertNotNull(parsed);
		assertEquals(1.0, parsed.similarity(shape), 1e-9);
	}

	@Test
	void malformedHexIsRejected() {
		assertFalse(PackShape.isValidHex(null));
		assertFalse(PackShape.isValidHex("abc"));
		assertFalse(PackShape.isValidHex("z".repeat(PackShape.HEX_LENGTH)));
		assertNull(PackShape.parse("abc"));
	}

	@Test
	void emptyPackIsEmpty(@TempDir Path dir) throws Exception {
		Path packDir = dir.resolve("empty");
		Files.createDirectories(packDir);

		PackShape shape = PackShape.ofDirectory(packDir);
		assertTrue(shape.isEmpty());
		assertEquals(0, shape.pathCount());
		assertEquals(1.0, shape.similarity(PackShape.ofPaths(List.of())), 1e-9);
		assertEquals(0.0, shape.similarity(PackShape.ofPaths(paths(5, "y"))), 1e-9);
	}
}
