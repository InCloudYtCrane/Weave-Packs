package cn.ataraxia.weavepacks.core.backup;

import cn.ataraxia.weavepacks.core.profile.PackRef;
import cn.ataraxia.weavepacks.core.profile.Profile;
import cn.ataraxia.weavepacks.core.hash.ContentHashV1;
import cn.ataraxia.weavepacks.core.sqlite.SqliteFileWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackupRoundTripTest {

	@TempDir
	Path temp;

	private static final String HASH_A = "0123456789abcdef".repeat(4);
	private static final String HASH_B = "fedcba9876543210".repeat(4);

	@Test
	void roundTripsProfilesWithAllSourceTypes() throws IOException {
		Profile profile = new Profile("整合包", Instant.parse("2025-01-02T03:04:05Z"),
				List.of(PackRef.file(HASH_A, "A.zip", "A 资源包"), PackRef.builtin("vanilla", "默认")),
				List.of(PackRef.modBuiltin("fabric/other", "别的模组包"),
						PackRef.file(HASH_B, "B.zip", "B 资源包")));

		Path file = temp.resolve("one.db");
		try (BackupWriter writer = new BackupWriter(file)) {
			writer.addProfile(profile);
		}

		BackupContents contents = BackupReader.read(file);
		assertEquals(1, contents.profiles().size());
		Profile read = contents.profiles().get(0).profile();
		assertEquals(profile.name(), read.name());
		assertEquals(profile.createdAt(), read.createdAt());
		assertEquals(profile.enabled(), read.enabled());
		assertEquals(profile.disabled(), read.disabled());
		assertTrue(contents.problems().isEmpty(), contents.problems().toString());
	}

	@Test
	void keepsMultipleProfilesIndependent() throws IOException {
		Profile a = Profile.create("A", List.of(PackRef.builtin("vanilla", "默认")), List.of());
		Profile b = Profile.create("B", List.of(), List.of(PackRef.builtin("high_contrast", "高对比度")));

		Path file = temp.resolve("two.db");
		try (BackupWriter writer = new BackupWriter(file)) {
			writer.addProfile(a);
			writer.addProfile(b);
		}

		BackupContents contents = BackupReader.read(file);
		assertEquals(2, contents.profiles().size());
		assertEquals("A", contents.profiles().get(0).profile().name());
		assertEquals("B", contents.profiles().get(1).profile().name());
		assertTrue(contents.profiles().get(1).profile().enabled().isEmpty());
	}

	@Test
	void storesFilesOncePerHashAndReadsThemBack() throws IOException {
		Profile profile = Profile.create("带文件", List.of(PackRef.file(HASH_A, "A.zip", "A")), List.of());
		byte[] big = new byte[200_000];
		java.util.Arrays.fill(big, (byte) 7);

		Path file = temp.resolve("files.db");
		try (BackupWriter writer = new BackupWriter(file)) {
			writer.addProfile(profile);
			assertTrue(writer.addFile(HASH_A, BackupFile.of("pack.mcmeta", "{}".getBytes(StandardCharsets.UTF_8))));
			assertTrue(writer.addFile(HASH_A, BackupFile.of("assets/big.bin", big)));

			writer.addProfile(Profile.create("第二个", List.of(PackRef.file(HASH_A, "A.zip", "A")), List.of()));
			assertTrue(!writer.addFile(HASH_A, BackupFile.of("pack.mcmeta", "{}".getBytes(StandardCharsets.UTF_8))));
		}

		BackupContents contents = BackupReader.read(file, true);
		assertEquals(2, contents.profiles().size());
		assertEquals(1, contents.profiles().get(1).profile().enabled().size());
		assertEquals(2, contents.filesByHash().get(HASH_A).size());
		assertArrayEquals(big, contents.filesByHash().get(HASH_A).get(1).data());
		assertTrue(contents.filesByHash().get(HASH_A).stream().anyMatch(BackupFile::license) == false);
	}

	@Test
	void repackedZipKeepsContentHash() throws IOException {
		Path original = temp.resolve("pack");
		java.nio.file.Files.createDirectories(original.resolve("assets/demo"));
		java.nio.file.Files.writeString(original.resolve("pack.mcmeta"), "{\"pack\":{\"pack_format\":34}}");
		java.nio.file.Files.write(original.resolve("assets/demo/a.bin"), new byte[] { 0, 1, 2, (byte) 0xFF });
		java.nio.file.Files.writeString(original.resolve("assets/demo/b.txt"), "中文内容也在哈希里");

		String expected = ContentHashV1.hashDirectory(original);

		List<BackupFile> files = new java.util.ArrayList<>();
		try (var walk = java.nio.file.Files.walk(original)) {
			for (Path file : walk.filter(java.nio.file.Files::isRegularFile).toList()) {
				String relative = original.relativize(file).toString().replace('\\', '/');
				files.add(BackupFile.of(relative, java.nio.file.Files.readAllBytes(file)));
			}
		}

		Path zip = temp.resolve("restored.zip");
		PackArchive.writeZip(zip, files);
		assertEquals(expected, ContentHashV1.hashZip(zip));
	}

	@Test
	void skipsPackFilesWhenNotRequested() throws IOException {
		Path file = temp.resolve("files-only.db");
		try (BackupWriter writer = new BackupWriter(file)) {
			writer.addProfile(Profile.create("只读配置档", List.of(PackRef.file(HASH_A, "A.zip", "A")), List.of()));
			writer.addFile(HASH_A, BackupFile.of("pack.mcmeta", new byte[100_000]));
		}
		BackupContents contents = BackupReader.read(file, false);
		assertEquals(1, contents.profiles().size());
		assertTrue(contents.filesByHash().isEmpty());
		assertTrue(contents.problems().isEmpty(), contents.problems().toString());
	}

	@Test
	void rejectsTraversalPaths() throws IOException {
		Path file = temp.resolve("evil.db");
		try (BackupWriter writer = new BackupWriter(file)) {
			assertThrows(IllegalArgumentException.class,
					() -> writer.addFile(HASH_A, BackupFile.of("../../escape.txt", new byte[] { 1 })));
			assertThrows(IllegalArgumentException.class,
					() -> writer.addFile(HASH_A, BackupFile.of("/abs.txt", new byte[] { 1 })));
			assertThrows(IllegalArgumentException.class,
					() -> writer.addFile(HASH_A, BackupFile.of("C:/x.txt", new byte[] { 1 })));
		}
	}

	@Test
	void dropsUnsafePathsFromForeignBackup() throws IOException {
		Path file = temp.resolve("foreign.db");
		try (SqliteFileWriter sqlite = new SqliteFileWriter(file)) {
			SqliteFileWriter.Table profiles = sqlite.createTable(BackupSchema.TABLE_PROFILES,
					BackupSchema.CREATE_PROFILES, BackupSchema.COL_ID, BackupSchema.COL_NAME,
					BackupSchema.COL_CREATED_AT, BackupSchema.COL_HASH_ALGO);
			profiles.addRow(1L, "外来", "2025-01-01T00:00:00Z", Profile.HASH_ALGO);
			SqliteFileWriter.Table items = sqlite.createTable(BackupSchema.TABLE_ITEMS,
					BackupSchema.CREATE_ITEMS, BackupSchema.COL_PROFILE_ID, BackupSchema.COL_ORDER_INDEX,
					BackupSchema.COL_PACK_KEY, BackupSchema.COL_PACK_HASH, BackupSchema.COL_PACK_SHAPE,
					BackupSchema.COL_SOURCE_TYPE, BackupSchema.COL_FILENAME, BackupSchema.COL_DISPLAY_NAME,
					BackupSchema.COL_ENABLED);
			items.addRow(1L, 0L, PackRef.packKeyFor(HASH_A), HASH_A, null, "file", "A.zip", "A", 1L);
			SqliteFileWriter.Table files = sqlite.createTable(BackupSchema.TABLE_FILES,
					BackupSchema.CREATE_FILES, BackupSchema.COL_PACK_HASH, BackupSchema.COL_RELATIVE_PATH,
					BackupSchema.COL_DATA, BackupSchema.COL_IS_LICENSE, BackupSchema.COL_IS_README);
			files.addRow(HASH_A, "../../.minecraft/mods/evil.jar", new byte[] { 1 }, 0L, 0L);
			files.addRow(HASH_A, "pack.mcmeta", new byte[] { 2 }, 0L, 0L);
		}

		BackupContents contents = BackupReader.read(file, true);
		assertEquals(1, contents.profiles().size());
		assertEquals(1, contents.filesByHash().get(HASH_A).size());
		assertEquals("pack.mcmeta", contents.filesByHash().get(HASH_A).get(0).relativePath());
		assertTrue(contents.problems().stream().anyMatch(p -> p.contains("不安全")));
	}

	@Test
	void readsBackupWrittenBeforeShapeColumnExisted() throws IOException {
		Path file = temp.resolve("legacy.db");
		try (SqliteFileWriter sqlite = new SqliteFileWriter(file)) {
			SqliteFileWriter.Table profiles = sqlite.createTable(BackupSchema.TABLE_PROFILES,
					BackupSchema.CREATE_PROFILES, BackupSchema.COL_ID, BackupSchema.COL_NAME,
					BackupSchema.COL_CREATED_AT, BackupSchema.COL_HASH_ALGO);
			profiles.addRow(1L, "旧备份", "2025-01-01T00:00:00Z", Profile.HASH_ALGO);
			SqliteFileWriter.Table items = sqlite.createTable(BackupSchema.TABLE_ITEMS,
					"CREATE TABLE profile_items(profile_id INTEGER, order_index INTEGER, pack_key TEXT,"
							+ " pack_hash TEXT, source_type TEXT, filename TEXT, display_name TEXT,"
							+ " enabled INTEGER)",
					BackupSchema.COL_PROFILE_ID, BackupSchema.COL_ORDER_INDEX, BackupSchema.COL_PACK_KEY,
					BackupSchema.COL_PACK_HASH, BackupSchema.COL_SOURCE_TYPE, BackupSchema.COL_FILENAME,
					BackupSchema.COL_DISPLAY_NAME, BackupSchema.COL_ENABLED);
			items.addRow(1L, 0L, PackRef.packKeyFor(HASH_A), HASH_A, "file", "A.zip", "A", 1L);
		}

		BackupContents contents = BackupReader.read(file);
		assertEquals(1, contents.profiles().size());
		assertTrue(contents.problems().isEmpty(), contents.problems().toString());
		PackRef ref = contents.profiles().get(0).profile().enabled().get(0);
		assertEquals(HASH_A, ref.packHash());
		assertEquals(null, ref.packShape());
	}

	@Test
	void structuralFingerprintSurvivesTheRoundTrip() throws IOException {
		String shape = "0123456789abcdef".repeat(32);
		Path file = temp.resolve("shape.db");
		try (BackupWriter writer = new BackupWriter(file)) {
			writer.addProfile(Profile.create("带指纹",
					List.of(PackRef.file(HASH_A, shape, "A.zip", "A")), List.of()));
		}

		PackRef ref = BackupReader.read(file).profiles().get(0).profile().enabled().get(0);
		assertEquals(shape, ref.packShape());
		assertEquals(HASH_A, ref.packHash());
	}

	@Test
	void builtinPacksCarryNoHash() throws IOException {
		Profile profile = Profile.create("内置", List.of(PackRef.builtin("programmer_art", "程序员艺术")), List.of());
		Path file = temp.resolve("builtin.db");
		try (BackupWriter writer = new BackupWriter(file)) {
			writer.addProfile(profile);
		}
		BackupContents contents = BackupReader.read(file);
		PackRef ref = contents.profiles().get(0).profile().enabled().get(0);
		assertEquals(null, ref.packHash());
		assertEquals("builtin:programmer_art", ref.packKey());
	}

	@Test
	void sampleBackupIsWrittenForExternalCheck() throws IOException {
		Path dir = Path.of("build", "sqlite-sample");
		java.nio.file.Files.createDirectories(dir);
		Path file = dir.resolve("backup.db");
		Profile profile = new Profile("示例整合包", Instant.parse("2025-02-03T04:05:06Z"),
				List.of(PackRef.file(HASH_A, "Docs.zip", "文档包")),
				List.of(PackRef.builtin("vanilla", "默认")));
		try (BackupWriter writer = new BackupWriter(file)) {
			writer.addProfile(profile);
			writer.addFile(HASH_A,
					BackupFile.of("pack.mcmeta", "{\"pack\":{}}".getBytes(StandardCharsets.UTF_8)));
		}
		assertTrue(BackupReader.read(file, true).profiles().size() == 1);
	}
}
