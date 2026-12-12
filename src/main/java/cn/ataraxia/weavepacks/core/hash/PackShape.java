package cn.ataraxia.weavepacks.core.hash;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class PackShape {

	public static final String ALGORITHM = "paths-minhash-v1";

	public static final int PERMUTATIONS = 32;

	public static final int HEX_LENGTH = PERMUTATIONS * 16;

	private static final long[] MULTIPLIERS = new long[PERMUTATIONS];
	private static final long[] INCREMENTS = new long[PERMUTATIONS];

	static {

		for (int k = 0; k < PERMUTATIONS; k++) {
			long seed = splitmix64(0x5DEECE66DL + k);
			MULTIPLIERS[k] = splitmix64(seed) | 1L;
			INCREMENTS[k] = splitmix64(seed ^ 0xD1B54A32D192ED03L);
		}
	}

	private final long[] minima;
	private final int pathCount;
	private final boolean empty;

	private PackShape(long[] minima, int pathCount, boolean empty) {
		this.minima = minima;
		this.pathCount = pathCount;
		this.empty = empty;
	}

	public int pathCount() {
		return pathCount;
	}

	public boolean isEmpty() {
		return empty;
	}

	public double similarity(PackShape other) {
		if (empty || other.empty) {
			return empty && other.empty ? 1.0 : 0.0;
		}
		int same = 0;
		for (int k = 0; k < PERMUTATIONS; k++) {
			if (minima[k] == other.minima[k]) {
				same++;
			}
		}
		return (double) same / PERMUTATIONS;
	}

	public byte[] toBytes() {
		byte[] out = new byte[PERMUTATIONS * 8];
		for (int k = 0; k < PERMUTATIONS; k++) {
			for (int i = 0; i < 8; i++) {
				out[k * 8 + i] = (byte) (minima[k] >>> (56 - 8 * i));
			}
		}
		return out;
	}

	public String hex() {
		return toHex(toBytes());
	}

	public static boolean isValidHex(String raw) {
		if (raw == null || raw.length() != HEX_LENGTH) {
			return false;
		}
		for (int i = 0; i < raw.length(); i++) {
			char c = raw.charAt(i);
			boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
			if (!ok) {
				return false;
			}
		}
		return true;
	}

	public static PackShape parse(String raw) {
		if (!isValidHex(raw)) {
			return null;
		}
		long[] values = new long[PERMUTATIONS];
		for (int k = 0; k < PERMUTATIONS; k++) {
			long value = 0;
			for (int i = 0; i < 16; i++) {
				value = (value << 4) | Character.digit(raw.charAt(k * 16 + i), 16);
			}
			values[k] = value;
		}

		boolean empty = true;
		for (long v : values) {
			if (v != -1L) {
				empty = false;
				break;
			}
		}
		return new PackShape(values, -1, empty);
	}

	public static PackShape ofDirectory(Path root) throws IOException {
		if (!Files.isDirectory(root)) {
			throw new IOException("not a directory: " + root);
		}

		List<String> paths = new ArrayList<>();
		Files.walkFileTree(root, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {

				if (!attrs.isRegularFile()) {
					return FileVisitResult.CONTINUE;
				}
				String relative = ContentHashV1.normalizePath(root.relativize(file).toString());
				if (!ContentHashV1.isExcluded(relative)) {
					paths.add(relative);
				}
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFileFailed(Path file, IOException exc) throws IOException {
				throw exc;
			}
		});
		return ofPaths(paths);
	}

	public static PackShape ofZip(Path zip) throws IOException {
		try (ZipFile zipFile = new ZipFile(zip.toFile())) {
			List<String> paths = new ArrayList<>();
			Enumeration<? extends ZipEntry> it = zipFile.entries();
			while (it.hasMoreElements()) {
				ZipEntry entry = it.nextElement();
				if (entry.isDirectory()) {
					continue;
				}
				String relative = ContentHashV1.normalizePath(entry.getName());
				if (!ContentHashV1.isExcluded(relative)) {
					paths.add(relative);
				}
			}
			return ofPaths(paths);
		}
	}

	public static PackShape ofPaths(List<String> paths) {
		long[] minima = new long[PERMUTATIONS];
		java.util.Arrays.fill(minima, -1L);

		MessageDigest sha = newSha256();
		for (String path : paths) {
			long h = firstLong(sha.digest(path.getBytes(StandardCharsets.UTF_8)));
			for (int k = 0; k < PERMUTATIONS; k++) {
				long value = h * MULTIPLIERS[k] + INCREMENTS[k];
				if (Long.compareUnsigned(value, minima[k]) < 0) {
					minima[k] = value;
				}
			}
		}
		return new PackShape(minima, paths.size(), paths.isEmpty());
	}

	private static long firstLong(byte[] digest) {
		long value = 0;
		for (int i = 0; i < 8; i++) {
			value = (value << 8) | (digest[i] & 0xFFL);
		}
		return value;
	}

	private static long splitmix64(long x) {
		long z = x + 0x9E3779B97F4A7C15L;
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	private static MessageDigest newSha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 unavailable", e);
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

}
