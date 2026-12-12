package cn.ataraxia.weavepacks.client.backup;

import cn.ataraxia.weavepacks.core.backup.BackupContents;
import cn.ataraxia.weavepacks.core.backup.BackupFile;
import cn.ataraxia.weavepacks.core.backup.LoadedProfile;
import cn.ataraxia.weavepacks.core.backup.PackArchive;
import cn.ataraxia.weavepacks.core.hash.ContentHashV1;
import cn.ataraxia.weavepacks.core.profile.PackRef;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class RestoreService {

	private RestoreService() {
	}

	public static Path packDirectory() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("resourcepacks");
	}

	public static RestoreResult restore(BackupContents contents, List<LoadedProfile> chosen) throws IOException {

		Map<String, PackRef> needed = new LinkedHashMap<>();
		for (LoadedProfile loaded : chosen) {
			List<PackRef> all = new ArrayList<>(loaded.profile().enabled());
			all.addAll(loaded.profile().disabled());
			for (PackRef ref : all) {
				if (ref.exportable() && ref.packHash() != null) {
					needed.putIfAbsent(ref.packHash(), ref);
				}
			}
		}

		Path directory = packDirectory();
		Files.createDirectories(directory);

		int restored = 0;
		int already = 0;
		List<String> problems = new ArrayList<>();
		List<String> names = new ArrayList<>();

		for (Map.Entry<String, PackRef> entry : needed.entrySet()) {
			String hash = entry.getKey();
			PackRef ref = entry.getValue();
			List<BackupFile> files = contents.filesByHash().get(hash);
			if (files == null || files.isEmpty()) {
				problems.add("备份里没有「" + ref.displayName() + "」的文件本体，只导入了顺序");
				continue;
			}
			try {
				Path target = uniqueTarget(directory, ref);
				if (target == null) {
					already++;
					continue;
				}
				PackArchive.writeZip(target, files);
				String actual = ContentHashV1.hashZip(target);
				if (!actual.equals(hash)) {
					Files.deleteIfExists(target);
					problems.add("「" + ref.displayName() + "」还原后哈希对不上，已删除");
					continue;
				}
				restored++;
				names.add(target.getFileName().toString());
			} catch (IOException | RuntimeException e) {
				problems.add("「" + ref.displayName() + "」：" + e.getMessage());
			}
		}
		return new RestoreResult(restored, already, List.copyOf(names), List.copyOf(problems));
	}

	private static Path uniqueTarget(Path directory, PackRef ref) throws IOException {
		String base = sanitize(ref.filename());
		if (base.toLowerCase(Locale.ROOT).endsWith(".zip")) {
			base = base.substring(0, base.length() - 4);
		}
		Path candidate = directory.resolve(base + ".zip");
		for (int i = 2; Files.exists(candidate); i++) {

			if (contentMatches(candidate, ref.packHash())) {
				return null;
			}
			candidate = directory.resolve(base + " (" + i + ").zip");
			if (i > 999) {
				throw new IOException("同名文件太多，放弃了：" + base);
			}
		}
		return candidate;
	}

	private static boolean contentMatches(Path path, String hash) {
		if (!Files.isRegularFile(path)) {
			return false;
		}
		try {
			return ContentHashV1.hashZip(path).equals(hash);
		} catch (IOException e) {
			return false;
		}
	}

	private static String sanitize(String raw) {
		String name = raw == null || raw.isBlank() ? "restored" : raw;
		StringBuilder sb = new StringBuilder(name.length());
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			boolean bad = c < 0x20 || "\\/:*?\"<>|".indexOf(c) >= 0;
			sb.append(bad ? '_' : c);
		}
		String cleaned = sb.toString();
		return cleaned.isBlank() ? "restored" : cleaned;
	}

	public record RestoreResult(int restored, int already, List<String> names, List<String> problems) {
	}
}
