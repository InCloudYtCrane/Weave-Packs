package cn.ataraxia.weavepacks.core.backup;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class PackArchive {

	private PackArchive() {
	}

	public static void writeZip(Path target, List<BackupFile> files) throws IOException {
		List<BackupFile> sorted = new ArrayList<>(files);
		sorted.sort(Comparator.comparing(BackupFile::relativePath));

		Path parent = target.toAbsolutePath().getParent();
		Files.createDirectories(parent);
		Path temp = Files.createTempFile(parent, target.getFileName().toString() + ".", ".part");
		try {
			try (OutputStream out = Files.newOutputStream(temp);
				 ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
				for (BackupFile file : sorted) {
					ZipEntry entry = new ZipEntry(file.relativePath());
					zip.putNextEntry(entry);
					zip.write(file.data());
					zip.closeEntry();
				}
			}
			try {
				Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}
}
