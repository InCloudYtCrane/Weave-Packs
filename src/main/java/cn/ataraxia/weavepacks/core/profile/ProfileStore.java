package cn.ataraxia.weavepacks.core.profile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public final class ProfileStore {

	private static final String SUFFIX = ".json";
	private static final String TEMP_PREFIX = ".weavepacks-";
	private static final String TEMP_SUFFIX = ".tmp";

	private final Path directory;

	public ProfileStore(Path directory) {
		this.directory = directory.toAbsolutePath();
	}

	public Path directory() {
		return directory;
	}

	public Path pathFor(String name) {
		return directory.resolve(name + SUFFIX);
	}

	public List<Profile> list() throws IOException {
		List<Profile> profiles = new ArrayList<>();
		for (Path file : jsonFiles()) {
			profiles.add(readFile(file));
		}
		profiles.sort(Comparator.comparing(Profile::name, String.CASE_INSENSITIVE_ORDER));

		for (int i = 1; i < profiles.size(); i++) {
			if (profiles.get(i - 1).name().equalsIgnoreCase(profiles.get(i).name())) {
				throw new IOException("duplicate profile name in " + directory + ": " + profiles.get(i).name());
			}
		}
		return profiles;
	}

	public Optional<Profile> find(String name) throws IOException {
		return list().stream()
				.filter(profile -> profile.name().equalsIgnoreCase(name))
				.findFirst();
	}

	public boolean exists(String name) throws IOException {
		return find(name).isPresent();
	}

	public void save(Profile profile) throws IOException {
		Path target = pathFor(profile.name());
		String targetName = target.getFileName().toString();
		for (Path file : jsonFiles()) {
			String existingName = file.getFileName().toString();
			if (existingName.equals(targetName)) {

				continue;
			}
			if (existingName.equalsIgnoreCase(targetName)) {

				throw new IOException("a profile named '" + profile.name() + "' already exists (" + file + ")");
			}
		}
		writeAtomically(target, ProfileJson.write(profile));
	}

	public void delete(String name) throws IOException {
		Path target = pathFor(name);
		if (!Files.deleteIfExists(target)) {
			throw new IOException("no such profile: " + name);
		}
	}

	public void rename(String oldName, String newName) throws IOException {
		Profile existing = find(oldName)
				.orElseThrow(() -> new IOException("no such profile: " + oldName));
		if (existing.name().equals(newName)) {
			return;
		}

		Profile renamed = existing.renamed(newName);
		save(renamed);
		if (!pathFor(oldName).equals(pathFor(newName))) {
			Files.deleteIfExists(pathFor(oldName));
		}
	}

	public void duplicate(String sourceName, String newName) throws IOException {
		Profile existing = find(sourceName)
				.orElseThrow(() -> new IOException("no such profile: " + sourceName));
		save(existing.copied(newName));
	}

	private Profile readFile(Path file) throws IOException {
		String text = Files.readString(file, StandardCharsets.UTF_8);
		try {
			return ProfileJson.read(text);
		} catch (RuntimeException e) {
			throw new IOException("cannot read profile " + file + ": " + e.getMessage(), e);
		}
	}

	private List<Path> jsonFiles() throws IOException {
		if (!Files.isDirectory(directory)) {
			return List.of();
		}
		try (Stream<Path> stream = Files.list(directory)) {
			return stream
					.filter(Files::isRegularFile)
					.filter(path -> path.getFileName().toString().endsWith(SUFFIX))
					.sorted()
					.toList();
		}
	}

	private void writeAtomically(Path target, String content) throws IOException {
		Files.createDirectories(directory);
		Path temp = Files.createTempFile(directory, TEMP_PREFIX, TEMP_SUFFIX);
		try {
			Files.writeString(temp, content, StandardCharsets.UTF_8);
			try {
				Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {

				Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}
}
