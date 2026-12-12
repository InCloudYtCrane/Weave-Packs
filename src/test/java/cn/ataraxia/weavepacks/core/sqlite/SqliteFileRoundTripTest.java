package cn.ataraxia.weavepacks.core.sqlite;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteFileRoundTripTest {

	@TempDir
	Path temp;

	@Test
	void roundTripsMixedTypes() throws IOException {
		Path file = temp.resolve("mixed.db");
		try (SqliteFileWriter writer = new SqliteFileWriter(file)) {
			SqliteFileWriter.Table t = writer.createTable("t",
					"CREATE TABLE t(a, b, c, d, e)", "a", "b", "c", "d", "e");
			t.addRow(1L, "文本", null, 3.5, new byte[] { 1, 2, 3 });
			t.addRow(-9000000000L, "", 0L, -0.25, new byte[0]);
			t.addRow(null, "带\u0000空字节", 1L, 0.0, new byte[] { (byte) 0xFF });
		}

		try (SqliteFileReader reader = SqliteFileReader.open(file)) {
			List<SqliteTable> tables = reader.tables();
			assertEquals(1, tables.size());
			SqliteTable t = tables.get(0);
			assertEquals("t", t.name());
			assertEquals(List.of("a", "b", "c", "d", "e"), t.columns());
			assertEquals(3, t.rowCount());

			Object[] first = t.rows().get(0);
			assertEquals(1L, first[0]);
			assertEquals("文本", first[1]);
			assertNull(first[2]);
			assertEquals(3.5, first[3]);
			assertArrayEquals(new byte[] { 1, 2, 3 }, (byte[]) first[4]);

			Object[] second = t.rows().get(1);
			assertEquals(-9000000000L, second[0]);
			assertEquals("", second[1]);
			assertEquals(0L, second[2]);
			assertEquals(-0.25, second[3]);
			assertArrayEquals(new byte[0], (byte[]) second[4]);

			assertNull(t.rows().get(2)[0]);
			assertEquals(1L, t.rows().get(2)[2]);
		}
	}

	@Test
	void roundTripsLargeBlobThroughOverflowPages() throws IOException {
		byte[] blob = new byte[300_000];
		new Random(42).nextBytes(blob);

		Path file = temp.resolve("big.db");
		try (SqliteFileWriter writer = new SqliteFileWriter(file)) {
			SqliteFileWriter.Table t = writer.createTable("files", "CREATE TABLE files(p, data)", "p", "data");
			t.addRow("small", new byte[] { 7 });
			t.addRow("big", blob);
		}

		try (SqliteFileReader reader = SqliteFileReader.open(file)) {
			SqliteTable t = reader.table("files");
			assertEquals(2, t.rowCount());
			assertArrayEquals(blob, (byte[]) t.rows().get(1)[1]);
		}
	}

	@Test
	void roundTripsManyRowsThroughInteriorPages() throws IOException {
		Path file = temp.resolve("many.db");
		int count = 5000;
		try (SqliteFileWriter writer = new SqliteFileWriter(file)) {
			SqliteFileWriter.Table t = writer.createTable("items",
					"CREATE TABLE items(id, name)", "id", "name");
			for (int i = 1; i <= count; i++) {
				t.addRow((long) i, "包 " + i);
			}
		}

		try (SqliteFileReader reader = SqliteFileReader.open(file)) {
			SqliteTable t = reader.table("items");
			assertEquals(count, t.rowCount());
			assertEquals(1L, t.rows().get(0)[0]);
			assertEquals((long) count, t.rows().get(count - 1)[0]);
			assertEquals("包 " + count, t.rows().get(count - 1)[1]);

			assertTrue(Files.size(file) > 4096 * 2);
		}
	}

	@Test
	void emptyTableStillReadable() throws IOException {
		Path file = temp.resolve("empty.db");
		try (SqliteFileWriter writer = new SqliteFileWriter(file)) {
			writer.createTable("nothing", "CREATE TABLE nothing(a)", "a");
		}
		try (SqliteFileReader reader = SqliteFileReader.open(file)) {
			assertEquals(0, reader.table("nothing").rowCount());
		}
	}

	@Test
	void rejectsNonSqliteFile() throws IOException {
		Path file = temp.resolve("not.db");
		Files.write(file, "这不是数据库，只是一段文本而已，长度要够 100 字节。".repeat(8).getBytes(StandardCharsets.UTF_8));
		assertThrows(SqliteFormatException.class, () -> SqliteFileReader.open(file));
	}

	@Test
	void rejectsTruncatedFile() throws IOException {
		Path file = temp.resolve("cut.db");
		try (SqliteFileWriter writer = new SqliteFileWriter(file)) {
			SqliteFileWriter.Table t = writer.createTable("t", "CREATE TABLE t(a)", "a");
			t.addRow("x".repeat(5000));
		}
		byte[] whole = Files.readAllBytes(file);
		Path half = temp.resolve("half.db");
		Files.write(half, java.util.Arrays.copyOf(whole, whole.length - 4096));

		assertThrows(SqliteFormatException.class, () -> {
			try (SqliteFileReader reader = SqliteFileReader.open(half)) {
				reader.tables();
			}
		});
	}

	@Test
	void writesSampleForCrossImplementationCheck() throws IOException {
		Path dir = Path.of("build", "sqlite-sample");
		Files.createDirectories(dir);
		Path file = dir.resolve("sample.db");
		byte[] blob = new byte[70_000];
		new Random(7).nextBytes(blob);

		try (SqliteFileWriter writer = new SqliteFileWriter(file)) {
			SqliteFileWriter.Table profiles = writer.createTable("profiles",
					"CREATE TABLE profiles(id INTEGER, name TEXT, created_at TEXT, hash_algo TEXT)",
					"id", "name", "created_at", "hash_algo");
			profiles.addRow(1L, "生存整合包", "2025-01-02T03:04:05Z", "sha256-content-v1");
			profiles.addRow(2L, "原版", "2025-01-03T00:00:00Z", "sha256-content-v1");

			SqliteFileWriter.Table files = writer.createTable("pack_files",
					"CREATE TABLE pack_files(pack_hash TEXT, relative_path TEXT, data BLOB)",
					"pack_hash", "relative_path", "data");
			List<String> hashes = new ArrayList<>();
			for (int i = 0; i < 40; i++) {
				hashes.add(String.format("%064x", i));
			}
			for (String hash : hashes) {
				files.addRow(hash, "pack.mcmeta", "{}".getBytes(StandardCharsets.UTF_8));
			}
			files.addRow(hashes.get(0), "assets/big.bin", blob);
		}

		try (SqliteFileReader reader = SqliteFileReader.open(file)) {
			assertEquals(2, reader.table("profiles").rowCount());
			assertEquals(41, reader.table("pack_files").rowCount());
			assertArrayEquals(blob, (byte[]) reader.table("pack_files").rows().get(40)[2]);
		}
	}
}
