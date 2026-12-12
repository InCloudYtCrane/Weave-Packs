package cn.ataraxia.weavepacks.client.backup;

import cn.ataraxia.weavepacks.core.backup.BackupFile;
import cn.ataraxia.weavepacks.core.backup.BackupWriter;
import cn.ataraxia.weavepacks.core.profile.PackRef;
import cn.ataraxia.weavepacks.core.profile.Profile;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ExportService {

	private static final long MAX_ENTRY_BYTES = 256L << 20;

	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

	public static final int DISCLAIMER_VERSION = 1;

	private ExportService() {
	}

	public static Path exportDirectory() {
		return FabricLoader.getInstance().getConfigDir().resolve("weavepacks").resolve("exports");
	}

	private static Path disclaimerFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("weavepacks").resolve("disclaimer.txt");
	}

	public static boolean disclaimerAccepted() {
		Path file = disclaimerFile();
		if (!Files.isRegularFile(file)) {
			return false;
		}
		try {
			String text = Files.readString(file).trim();
			return text.startsWith(Integer.toString(DISCLAIMER_VERSION));
		} catch (IOException e) {
			return false;
		}
	}

	public static void acceptDisclaimer() throws IOException {
		Path file = disclaimerFile();
		Files.createDirectories(file.getParent());
		Files.writeString(file, DISCLAIMER_VERSION + "\n" + LocalDateTime.now() + "\n");
	}

	public static ExportResult export(Profile profile, boolean includeFiles, boolean includeBuiltin)
			throws IOException {
		Path dir = exportDirectory();
		Files.createDirectories(dir);
		Path target = dir.resolve("weavepacks-backup-" + LocalDateTime.now().format(STAMP) + ".db");

		List<String> problems = new ArrayList<>();
		int files = 0;
		long bytes = 0;
		Set<String> licensedPacks = new HashSet<>();
		Set<String> packedPacks = new HashSet<>();

		try (BackupWriter writer = new BackupWriter(target)) {

			Profile effective = includeBuiltin ? profile : new Profile(profile.name(), profile.createdAt(),
					profile.enabled().stream().filter(PackRef::exportable).toList(),
					profile.disabled().stream().filter(PackRef::exportable).toList());
			writer.addProfile(effective);
			if (includeFiles) {
				Path packRoot = Minecraft.getInstance().gameDirectory.toPath().resolve("resourcepacks");
				List<PackRef> all = new ArrayList<>(effective.enabled());
				all.addAll(effective.disabled());
				for (PackRef ref : all) {
					if (!ref.exportable() || ref.packHash() == null || ref.filename() == null) {
						continue;
					}
					try {
						long written = addPackFiles(writer, packRoot, ref, problems, licensedPacks);
						if (written < 0) {
							problems.add(tr("weavepacks.export.error.missing_pack", ref.displayName()));
						} else {
							packedPacks.add(ref.packHash());
						}
					} catch (IOException e) {
						problems.add(ref.displayName() + "：" + e.getMessage());
					}
				}
			}
			files = writer.fileCount();
			bytes = writer.bytesWritten();
		}
		long size = Files.size(target);
		return new ExportResult(target, files, bytes, size, List.copyOf(problems),
				licensedPacks.size(), packedPacks.size());
	}

	private static long addPackFiles(BackupWriter writer, Path packRoot, PackRef ref, List<String> problems,
			Set<String> licensedPacks) throws IOException {
		Path path = packRoot.resolve(ref.filename());
		if (!Files.exists(path)) {
			return -1;
		}
		long count = 0;
		if (Files.isDirectory(path)) {
			try (Stream<Path> stream = Files.walk(path)) {
				List<Path> files = stream.filter(Files::isRegularFile).sorted().toList();
				for (Path file : files) {
					String relative = path.relativize(file).toString().replace('\\', '/');
					if (skipEntry(relative)) {
						continue;
					}
					long size = Files.size(file);
					if (size > MAX_ENTRY_BYTES) {
						throw new IOException(tr("weavepacks.export.error.too_large", relative));
					}
					byte[] data = Files.readAllBytes(file);
					if (addOne(writer, ref, relative, data, problems)) {
						count++;
						if (BackupFile.of(relative, data).license()) {
							licensedPacks.add(ref.packHash());
						}
					}
				}
			}
			return count;
		}

		try (ZipFile zip = new ZipFile(path.toFile())) {
			Enumeration<? extends ZipEntry> entries = zip.entries();
			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				if (entry.isDirectory()) {
					continue;
				}
				String relative = entry.getName().replace('\\', '/');
				if (skipEntry(relative)) {
					continue;
				}
				if (entry.getSize() > MAX_ENTRY_BYTES) {
					throw new IOException(tr("weavepacks.export.error.too_large", relative));
				}
				byte[] data;
				try (InputStream in = zip.getInputStream(entry)) {
					data = readLimited(in, relative);
				}
				if (addOne(writer, ref, relative, data, problems)) {
					count++;
					if (BackupFile.of(relative, data).license()) {
						licensedPacks.add(ref.packHash());
					}
				}
			}
		}
		return count;
	}

	private static boolean addOne(BackupWriter writer, PackRef ref, String relative, byte[] data,
			List<String> problems) throws IOException {
		try {
			return writer.addFile(ref.packHash(), BackupFile.of(relative, data));
		} catch (IllegalArgumentException e) {
			problems.add(ref.displayName() + "：" + e.getMessage());
			return false;
		}
	}

	private static String tr(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static boolean skipEntry(String relative) {
		return relative.startsWith("__MACOSX/") || relative.endsWith(".DS_Store")
				|| relative.endsWith("Thumbs.db") || relative.endsWith("desktop.ini");
	}

	private static byte[] readLimited(InputStream in, String name) throws IOException {
		byte[] data = in.readNBytes((int) Math.min(MAX_ENTRY_BYTES + 1, Integer.MAX_VALUE));
		if (data.length > MAX_ENTRY_BYTES) {
			throw new IOException(tr("weavepacks.export.error.too_large", name));
		}
		return data;
	}

	public record ExportResult(Path file, int files, long payload, long size, List<String> problems,
			int licensedPacks, int packedPacks) {
	}
}
