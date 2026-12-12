package cn.ataraxia.weavepacks.client.profile;

import cn.ataraxia.weavepacks.core.hash.ContentHashV1;
import cn.ataraxia.weavepacks.core.hash.PackShape;
import cn.ataraxia.weavepacks.core.profile.PackRef;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class PackKeys {

	private static final String FILE_PREFIX = "file/";
	private static final Set<String> BUILTIN_IDS = Set.of("vanilla", "programmer_art", "high_contrast");

	private final Path packDirectory;
	private final Map<String, Cached> cache = new HashMap<>();
	private final Map<String, CachedShape> shapeCache = new HashMap<>();

	public PackKeys(Path packDirectory) {
		this.packDirectory = packDirectory;
	}

	public PackRef refFor(String id, String displayName) throws IOException {
		if (id.startsWith(FILE_PREFIX)) {
			String filename = id.substring(FILE_PREFIX.length());
			return PackRef.file(hashOf(filename), shapeFor(id), filename, displayName);
		}
		if (BUILTIN_IDS.contains(id)) {
			return PackRef.builtin(id, displayName);
		}
		return PackRef.modBuiltin(id, displayName);
	}

	public String keyFor(String id) throws IOException {
		if (id.startsWith(FILE_PREFIX)) {
			return PackRef.packKeyFor(hashOf(id.substring(FILE_PREFIX.length())));
		}
		return refFor(id, id).packKey();
	}

	private String hashOf(String filename) throws IOException {
		Path file = packDirectory.resolve(filename);
		if (!Files.exists(file)) {
			throw new IOException("资源包文件不存在：" + file);
		}

		long size = Files.size(file);
		long modified = Files.getLastModifiedTime(file).toMillis();

		Cached cached = cache.get(filename);
		if (cached != null && cached.size == size && cached.modified == modified) {
			return cached.hash;
		}

		String hash = Files.isDirectory(file)
				? ContentHashV1.hashDirectory(file)
				: ContentHashV1.hashZip(file);
		cache.put(filename, new Cached(size, modified, hash));
		return hash;
	}

	public String shapeFor(String id) {
		if (!id.startsWith(FILE_PREFIX)) {
			return null;
		}
		String filename = id.substring(FILE_PREFIX.length());
		Path file = packDirectory.resolve(filename);
		try {
			if (!Files.exists(file)) {
				return null;
			}
			long size = Files.size(file);
			long modified = Files.getLastModifiedTime(file).toMillis();

			CachedShape cached = shapeCache.get(filename);
			if (cached != null && cached.size == size && cached.modified == modified) {
				return cached.hex;
			}

			String hex = Files.isDirectory(file)
					? PackShape.ofDirectory(file).hex()
					: PackShape.ofZip(file).hex();
			shapeCache.put(filename, new CachedShape(size, modified, hex));
			return hex;
		} catch (IOException e) {
			return null;
		}
	}

	private record Cached(long size, long modified, String hash) {
	}

	private record CachedShape(long size, long modified, String hex) {
	}
}
