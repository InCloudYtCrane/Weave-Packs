package cn.ataraxia.weavepacks.core.backup;

import java.util.List;
import java.util.Map;

public record BackupContents(List<LoadedProfile> profiles, Map<String, List<BackupFile>> filesByHash,
		List<String> problems) {

	public BackupContents {
		profiles = List.copyOf(profiles);
		filesByHash = Map.copyOf(filesByHash);
		problems = List.copyOf(problems);
	}

	public int fileCount() {
		return filesByHash.values().stream().mapToInt(List::size).sum();
	}

	public long totalFileBytes() {
		return filesByHash.values().stream()
				.flatMap(List::stream)
				.mapToLong(file -> file.data().length)
				.sum();
	}
}
