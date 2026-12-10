package cn.ataraxia.weavepacks.core.hash;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ContentHashV1 {

	public static final String ALGORITHM = "sha256-content-v1";

	private static final Set<String> EXCLUDED_NAMES = Set.of(".DS_Store", "Thumbs.db", "desktop.ini");
	private static final String EXCLUDED_PREFIX = "__MACOSX/";
	private static final int BUFFER_SIZE = 8192;

	private ContentHashV1() {
	}

	public static String hashDirectory(Path root) throws IOException {
		if (!Files.isDirectory(root)) {
			throw new IOException("not a directory: " + root);
		}

		List<Entry> entries = new ArrayList<>();
		Files.walkFileTree(root, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {

				if (!attrs.isRegularFile()) {
					return FileVisitResult.CONTINUE;
				}
				String relative = normalizePath(root.relativize(file).toString());
				if (isExcluded(relative)) {
					return FileVisitResult.CONTINUE;
				}
				entries.add(new Entry(relative, attrs.size(), () -> Files.newInputStream(file)));
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFileFailed(Path file, IOException exc) throws IOException {
				throw exc;
			}
		});

		return digest(entries);
	}

	public static String hashZip(Path zip) throws IOException {
		try (ZipFile zipFile = new ZipFile(zip.toFile())) {
			List<Entry> entries = new ArrayList<>();
			Enumeration<? extends ZipEntry> it = zipFile.entries();

			while (it.hasMoreElements()) {
				ZipEntry entry = it.nextElement();
				if (entry.isDirectory()) {
					continue;
				}
				String relative = normalizePath(entry.getName());
				if (isExcluded(relative)) {
					continue;
				}
				long size = entry.getSize();
				if (size < 0) {
					throw new IOException("zip entry has unknown size: " + entry.getName());
				}
				entries.add(new Entry(relative, size, () -> zipFile.getInputStream(entry)));
			}

			return digest(entries);
		}
	}

	private static String digest(List<Entry> entries) throws IOException {
		entries.sort(Entry.PATH_BYTE_ORDER);

		MessageDigest sha = newSha256();
		byte[] buffer = new byte[BUFFER_SIZE];
		byte[] header = new byte[12];

		for (Entry entry : entries) {
			byte[] pathBytes = entry.path().getBytes(StandardCharsets.UTF_8);
			writeIntBigEndian(header, 0, pathBytes.length);
			writeLongBigEndian(header, 4, entry.size());

			sha.update(header, 0, 4);
			sha.update(pathBytes);
			sha.update(header, 4, 8);

			try (InputStream in = entry.source().open()) {
				long remaining = entry.size();
				while (remaining > 0) {
					int want = (int) Math.min(buffer.length, remaining);
					int read = in.read(buffer, 0, want);
					if (read < 0) {
						throw new IOException("entry shorter than declared: " + entry.path());
					}
					sha.update(buffer, 0, read);
					remaining -= read;
				}
				if (in.read() >= 0) {
					throw new IOException("entry longer than declared: " + entry.path());
				}
			}
		}

		return toHex(sha.digest());
	}

	static String normalizePath(String raw) {
		String path = raw.replace('\\', '/');
		while (path.startsWith("./")) {
			path = path.substring(2);
		}
		while (path.startsWith("/")) {
			path = path.substring(1);
		}
		return path;
	}

	static boolean isExcluded(String path) {
		if (path.startsWith(EXCLUDED_PREFIX)) {
			return true;
		}
		int from = 0;
		while (true) {
			int slash = path.indexOf('/', from);
			String segment = slash < 0 ? path.substring(from) : path.substring(from, slash);
			if (EXCLUDED_NAMES.contains(segment)) {
				return true;
			}
			if (slash < 0) {
				return false;
			}
			from = slash + 1;
		}
	}

	private static MessageDigest newSha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}

	private static void writeIntBigEndian(byte[] target, int offset, int value) {
		target[offset] = (byte) (value >>> 24);
		target[offset + 1] = (byte) (value >>> 16);
		target[offset + 2] = (byte) (value >>> 8);
		target[offset + 3] = (byte) value;
	}

	private static void writeLongBigEndian(byte[] target, int offset, long value) {
		for (int i = 0; i < 8; i++) {
			target[offset + i] = (byte) (value >>> (56 - 8 * i));
		}
	}

	private static String toHex(byte[] bytes) {
		char[] out = new char[bytes.length * 2];
		final char[] digits = "0123456789abcdef".toCharArray();
		for (int i = 0; i < bytes.length; i++) {
			int b = bytes[i] & 0xFF;
			out[i * 2] = digits[b >>> 4];
			out[i * 2 + 1] = digits[b & 0x0F];
		}
		return new String(out);
	}

	@FunctionalInterface
	private interface StreamSource {
		InputStream open() throws IOException;
	}

	private record Entry(String path, long size, StreamSource source) {

		static final Comparator<Entry> PATH_BYTE_ORDER = (a, b) -> compareUtf8(a.path(), b.path());

		private static int compareUtf8(String left, String right) {
			byte[] l = left.getBytes(StandardCharsets.UTF_8);
			byte[] r = right.getBytes(StandardCharsets.UTF_8);
			int limit = Math.min(l.length, r.length);
			for (int i = 0; i < limit; i++) {
				int cmp = Integer.compare(l[i] & 0xFF, r[i] & 0xFF);
				if (cmp != 0) {
					return cmp;
				}
			}
			return Integer.compare(l.length, r.length);
		}
	}
}
