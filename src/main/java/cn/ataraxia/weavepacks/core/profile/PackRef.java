package cn.ataraxia.weavepacks.core.profile;

import cn.ataraxia.weavepacks.core.hash.PackShape;

import java.util.regex.Pattern;

public record PackRef(String packKey, String packHash, String packShape, SourceType sourceType, String filename,
		String displayName) {

	private static final Pattern HASH = Pattern.compile("^[0-9a-f]{64}$");

	public PackRef(String packKey, String packHash, SourceType sourceType, String filename, String displayName) {
		this(packKey, packHash, null, sourceType, filename, displayName);
	}

	public PackRef {
		if (packShape != null && !PackShape.isValidHex(packShape)) {
			throw new IllegalArgumentException("pack_shape must be " + PackShape.HEX_LENGTH + " lowercase hex chars");
		}
		if (sourceType == null) {
			throw new IllegalArgumentException("source_type is required");
		}
		if (displayName == null || displayName.isBlank()) {
			throw new IllegalArgumentException("display_name is required");
		}

		switch (sourceType) {
			case FILE -> {
				if (packHash == null || !HASH.matcher(packHash).matches()) {
					throw new IllegalArgumentException(
							"file pack needs a 64 char lowercase sha256 hash, got: " + packHash);
				}
				if (!packKeyFor(packHash).equals(packKey)) {
					throw new IllegalArgumentException(
							"pack_key must be 'sha256:<hash>' for file packs, got: " + packKey);
				}
				if (filename == null || filename.isBlank()) {
					throw new IllegalArgumentException("file pack needs a filename");
				}
			}
			case BUILTIN -> {
				requireNoHash(packHash, "builtin");
				requireNoShape(packShape, "builtin");
				requireNoFilename(filename, "builtin");
				if (packKey == null || !packKey.startsWith("builtin:") || packKey.length() <= "builtin:".length()) {
					throw new IllegalArgumentException("pack_key must be 'builtin:<id>' for builtin packs, got: " + packKey);
				}
			}
			case MOD_BUILTIN -> {
				requireNoHash(packHash, "mod_builtin");
				requireNoShape(packShape, "mod_builtin");
				requireNoFilename(filename, "mod_builtin");
				if (packKey == null || !packKey.startsWith("mod:") || packKey.length() <= "mod:".length()) {
					throw new IllegalArgumentException("pack_key must be 'mod:<modid>/<packdir>', got: " + packKey);
				}
			}
		}
	}

	public static String packKeyFor(String hash) {
		return "sha256:" + hash;
	}

	public static String builtinKeyFor(String id) {
		return "builtin:" + id;
	}

	public static String modKeyFor(String modIdAndPackDir) {
		return "mod:" + modIdAndPackDir;
	}

	public static PackRef file(String hash, String filename, String displayName) {
		return new PackRef(packKeyFor(hash), hash, null, SourceType.FILE, filename, displayName);
	}

	public static PackRef file(String hash, String shape, String filename, String displayName) {
		return new PackRef(packKeyFor(hash), hash, shape, SourceType.FILE, filename, displayName);
	}

	public static PackRef builtin(String id, String displayName) {
		return new PackRef(builtinKeyFor(id), null, SourceType.BUILTIN, null, displayName);
	}

	public static PackRef modBuiltin(String modIdAndPackDir, String displayName) {
		return new PackRef(modKeyFor(modIdAndPackDir), null, SourceType.MOD_BUILTIN, null, displayName);
	}

	public boolean exportable() {
		return sourceType == SourceType.FILE;
	}

	private static void requireNoHash(String hash, String what) {
		if (hash != null) {
			throw new IllegalArgumentException(what + " packs must not carry a pack_hash");
		}
	}

	private static void requireNoShape(String shape, String what) {
		if (shape != null) {
			throw new IllegalArgumentException(what + " packs must not carry a pack_shape");
		}
	}

	private static void requireNoFilename(String filename, String what) {
		if (filename != null) {
			throw new IllegalArgumentException(what + " packs must not carry a filename");
		}
	}
}
