package cn.ataraxia.weavepacks.core.hash;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContentHashV1Test {

	@TempDir
	Path temp;

	@Test
	void vectorEmptyPack() throws IOException {
		assertEquals(
				"e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
				hashOfDir(Map.of()));
	}

	@Test
	void vectorSingleFile() throws IOException {
		assertEquals(
				"355df0ab0435a9ba5f4cc75ebfb5b5e4dd7f13fa711f137b17a5895501c65f35",
				hashOfDir(Map.of("pack.mcmeta", "abc")));
	}

	@Test
	void vectorNestedWithEmptyContent() throws IOException {
		Map<String, String> files = new LinkedHashMap<>();
		files.put("assets/x/y.txt", "");
		files.put("pack.mcmeta", "abc");
		assertEquals(
				"cb172a1e84ae2474eb6a4739e384b21da03ad5cf508a56f64eca0d02f2604e9e",
				hashOfDir(files));
	}

	@Test
	void metadataFilesAreExcluded() throws IOException {
		Map<String, String> dirty = new LinkedHashMap<>();
		dirty.put("pack.mcmeta", "abc");
		dirty.put(".DS_Store", "junk");
		dirty.put("__MACOSX/._x", "junk");
		dirty.put("assets/Thumbs.db", "junk");
		dirty.put("assets/desktop.ini", "junk");

		assertEquals(hashOfDir(Map.of("pack.mcmeta", "abc")), hashOfDir(dirty));
	}

	@Test
	void pathCaseIsSignificant() throws IOException {
		String upper = hashOfDir(Map.of("Assets/A.txt", "X"));
		String lower = hashOfDir(Map.of("assets/a.txt", "X"));

		assertEquals("52fb0f01fa274180fa1085cbd9f6700e7dc57d0ca9e7d9d80eee45bc07b16733", upper);
		assertEquals("f6c0a2920e462e8d73084a23ee713cf9d5b58b18bbcb1b0089476e11b39de546", lower);
		assertNotEquals(upper, lower, "path comparison must not fold case");
	}

	@Test
	void contentChangeChangesHash() throws IOException {
		assertNotEquals(
				hashOfDir(Map.of("pack.mcmeta", "abc")),
				hashOfDir(Map.of("pack.mcmeta", "abd")));
	}

	@Test
	void lengthPrefixPreventsBoundaryCollision() throws IOException {
		Map<String, String> left = new LinkedHashMap<>();
		left.put("ab", "c");
		Map<String, String> right = new LinkedHashMap<>();
		right.put("a", "bc");

		assertNotEquals(hashOfDir(left), hashOfDir(right));
	}

	@Test
	void zipMatchesDirectory() throws IOException {
		Map<String, String> files = new LinkedHashMap<>();
		files.put("pack.mcmeta", "{\"pack\":{\"pack_format\":15}}");
		files.put("assets/minecraft/textures/a.png", "not-really-a-png");
		files.put("assets/minecraft/textures/b.png", "");

		Path asDirectory = writeDirectory("as-dir", files);
		Path asZip = writeZip("as.zip", files, List.copyOf(files.keySet()), Deflater.DEFAULT_COMPRESSION);

		assertEquals(ContentHashV1.hashDirectory(asDirectory), ContentHashV1.hashZip(asZip));
	}

	@Test
	void entryOrderAndCompressionDoNotMatter() throws IOException {
		Map<String, String> files = new LinkedHashMap<>();
		files.put("pack.mcmeta", "abc");
		files.put("assets/a.txt", "aaa");
		files.put("assets/b.txt", "bbb");

		List<String> reversed = List.of("assets/b.txt", "assets/a.txt", "pack.mcmeta");

		Path stored = writeZip("stored.zip", files, List.copyOf(files.keySet()), Deflater.NO_COMPRESSION);
		Path deflated = writeZip("deflated.zip", files, reversed, Deflater.BEST_COMPRESSION);

		assertEquals(ContentHashV1.hashZip(stored), ContentHashV1.hashZip(deflated),
				"recompression or reordering must not change the content hash");
	}

	@Test
	void renamingTheContainerDoesNotMatter() throws IOException {
		Map<String, String> files = Map.of("pack.mcmeta", "abc");
		Path first = writeZip("Faithful_32x.zip", files, List.copyOf(files.keySet()), Deflater.DEFAULT_COMPRESSION);
		Path second = writeZip("MyFavouritePack.zip", files, List.copyOf(files.keySet()), Deflater.DEFAULT_COMPRESSION);

		assertEquals(ContentHashV1.hashZip(first), ContentHashV1.hashZip(second));
	}

	private String hashOfDir(Map<String, String> files) throws IOException {
		return ContentHashV1.hashDirectory(writeDirectory("pack-" + Integer.toHexString(files.hashCode()), files));
	}

	private Path writeDirectory(String name, Map<String, String> files) throws IOException {
		Path root = temp.resolve(name);
		Files.createDirectories(root);
		for (Map.Entry<String, String> file : files.entrySet()) {
			Path target = root.resolve(file.getKey());
			Files.createDirectories(target.getParent());
			Files.writeString(target, file.getValue(), StandardCharsets.UTF_8);
		}
		return root;
	}

	private Path writeZip(String name, Map<String, String> files, List<String> order, int level) throws IOException {
		Path zip = temp.resolve("zip-" + name);
		Files.createDirectories(zip.getParent());
		try (OutputStream out = Files.newOutputStream(zip);
			 ZipOutputStream zipOut = new ZipOutputStream(out)) {
			zipOut.setLevel(level);
			for (String path : order) {
				zipOut.putNextEntry(new ZipEntry(path));
				zipOut.write(files.get(path).getBytes(StandardCharsets.UTF_8));
				zipOut.closeEntry();
			}
		}
		assertTrue(Files.size(zip) > 0, "zip should not be empty");
		return zip;
	}
}
