package cn.ataraxia.weavepacks.core.profile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileStoreTest {

	private static final String HASH_A = "3f1c9a".repeat(10) + "abcd";

	@TempDir
	Path root;

	private ProfileStore store() {
		return new ProfileStore(root.resolve("profiles"));
	}

	private static Profile sample(String name) {
		return new Profile(name, Instant.parse("2026-12-09T12:00:00Z"),
				List.of(PackRef.file(HASH_A, "a.zip", "A"),
						PackRef.builtin("vanilla", "Default")),
				List.of());
	}

	@Test
	void saveThenList() throws IOException {
		ProfileStore store = store();
		store.save(sample("默认"));

		List<Profile> profiles = store.list();

		assertEquals(1, profiles.size());
		assertEquals(sample("默认"), profiles.get(0));
		assertTrue(Files.isRegularFile(root.resolve("profiles").resolve("默认.json")));
	}

	@Test
	void saveReplacesExisting() throws IOException {
		ProfileStore store = store();
		store.save(sample("p"));
		store.save(new Profile("p", Instant.parse("2027-01-01T00:00:00Z"), List.of(), List.of(
				PackRef.builtin("vanilla", "Default"))));

		List<Profile> profiles = store.list();

		assertEquals(1, profiles.size());
		assertTrue(profiles.get(0).enabled().isEmpty());
		assertEquals(1, profiles.get(0).disabled().size());
	}

	@Test
	void renameMovesFile() throws IOException {
		ProfileStore store = store();
		store.save(sample("old"));

		store.rename("old", "new");

		assertTrue(store.find("new").isPresent());
		assertTrue(store.find("old").isEmpty());
		assertFalse(Files.exists(root.resolve("profiles").resolve("old.json")));
		assertEquals(Instant.parse("2026-12-09T12:00:00Z"), store.find("new").orElseThrow().createdAt());
	}

	@Test
	void duplicateKeepsContentButNewTimestamp() throws IOException {
		ProfileStore store = store();
		store.save(sample("src"));

		store.duplicate("src", "copy");

		Profile copy = store.find("copy").orElseThrow();
		assertEquals(sample("src").enabled(), copy.enabled());
		assertEquals(2, store.list().size());
	}

	@Test
	void deleteRemovesFile() throws IOException {
		ProfileStore store = store();
		store.save(sample("p"));

		store.delete("p");

		assertTrue(store.list().isEmpty());
		assertThrows(IOException.class, () -> store.delete("p"));
	}

	@Test
	void rejectsNameClashIgnoringCase() throws IOException {
		ProfileStore store = store();
		store.save(sample("Alpha"));

		assertThrows(IOException.class, () -> store.save(sample("alpha")));
	}

	@Test
	void rejectsInvalidName() {
		assertThrows(IllegalArgumentException.class, () -> sample("a/b"));
		assertThrows(IllegalArgumentException.class, () -> sample("a:b"));
		assertThrows(IllegalArgumentException.class, () -> sample("  "));
		assertThrows(IllegalArgumentException.class, () -> sample("x".repeat(Profile.MAX_NAME_LENGTH + 1)));
	}

	@Test
	void leavesNoTempFilesBehind() throws IOException {
		ProfileStore store = store();
		store.save(sample("a"));
		store.save(sample("b"));

		try (var stream = Files.list(root.resolve("profiles"))) {
			assertTrue(stream.noneMatch(path -> path.getFileName().toString().endsWith(".tmp")));
		}
	}

	@Test
	void surfacesUnreadableFileAsIoException() throws IOException {
		ProfileStore store = store();
		Path dir = root.resolve("profiles");
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("broken.json"), "{ not json", StandardCharsets.UTF_8);

		IOException e = assertThrows(IOException.class, store::list);
		assertTrue(e.getMessage().contains("broken.json"), e.getMessage());
	}

	@Test
	void emptyDirectoryIsNotAnError() throws IOException {
		assertTrue(store().list().isEmpty());
	}
}
