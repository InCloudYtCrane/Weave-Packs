package cn.ataraxia.weavepacks.client.backup;

import cn.ataraxia.weavepacks.client.profile.ProfileService;
import cn.ataraxia.weavepacks.core.backup.BackupContents;
import cn.ataraxia.weavepacks.core.backup.BackupReader;
import cn.ataraxia.weavepacks.core.backup.LoadedProfile;
import cn.ataraxia.weavepacks.core.profile.Profile;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class ImportService {

	private static final String DB = ".db";

	private ImportService() {
	}

	public static Path importDirectory() {
		return FabricLoader.getInstance().getConfigDir().resolve("weavepacks").resolve("imports");
	}

	public static List<Path> candidates() throws IOException {
		List<Path> result = new ArrayList<>();
		collect(importDirectory(), result);
		collect(ExportService.exportDirectory(), result);
		result.sort(Comparator.comparingLong(ImportService::modified).reversed()
				.thenComparing(path -> path.getFileName().toString()));
		return result;
	}

	private static void collect(Path directory, List<Path> into) throws IOException {
		Files.createDirectories(directory);
		try (Stream<Path> stream = Files.list(directory)) {
			for (Path path : stream.filter(Files::isRegularFile).toList()) {
				if (path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(DB)) {
					into.add(path);
				}
			}
		}
	}

	private static long modified(Path path) {
		try {
			return Files.getLastModifiedTime(path).toMillis();
		} catch (IOException e) {
			return 0L;
		}
	}

	public static List<LoadedProfile> readBackup(Path file) throws IOException {
		BackupContents contents = BackupReader.read(file, false);
		return contents.profiles();
	}

	public static Profile saveAsNew(Profile profile) throws IOException {
		List<Profile> existing = ProfileService.get().store().list();
		String name = uniqueName(profile.name(), existing);
		Profile saved = new Profile(name, Instant.now(), profile.enabled(), profile.disabled());
		ProfileService.get().store().save(saved);
		return saved;
	}

	private static String uniqueName(String wanted, List<Profile> existing) {
		if (existing.stream().noneMatch(profile -> profile.name().equalsIgnoreCase(wanted))) {
			return wanted;
		}
		for (int i = 2; ; i++) {
			String candidate = wanted + " (" + i + ")";
			if (existing.stream().noneMatch(profile -> profile.name().equalsIgnoreCase(candidate))) {
				return candidate;
			}
		}
	}
}
