package cn.ataraxia.weavepacks.core.backup;

import cn.ataraxia.weavepacks.core.profile.PackRef;
import cn.ataraxia.weavepacks.core.profile.Profile;
import cn.ataraxia.weavepacks.core.profile.SourceType;
import cn.ataraxia.weavepacks.core.sqlite.SqliteFileReader;
import cn.ataraxia.weavepacks.core.sqlite.SqliteLimits;
import cn.ataraxia.weavepacks.core.sqlite.SqliteTable;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class BackupReader {

	private static final Set<String> KNOWN_TABLES = Set.of(
			BackupSchema.TABLE_PROFILES, BackupSchema.TABLE_ITEMS, BackupSchema.TABLE_FILES);

	private BackupReader() {
	}

	public static BackupContents read(Path file) throws IOException {
		return read(file, false, SqliteLimits.defaults());
	}

	public static BackupContents read(Path file, boolean withFiles) throws IOException {
		return read(file, withFiles, SqliteLimits.defaults());
	}

	public static BackupContents read(Path file, boolean withFiles, SqliteLimits limits) throws IOException {
		List<String> problems = new ArrayList<>();
		try (SqliteFileReader reader = SqliteFileReader.open(file, limits)) {

			Set<String> wanted = withFiles
					? KNOWN_TABLES
					: Set.of(BackupSchema.TABLE_PROFILES, BackupSchema.TABLE_ITEMS);
			List<SqliteTable> tables = reader.tables(wanted);
			for (SqliteTable table : tables) {
				if (!KNOWN_TABLES.contains(table.name())) {
					problems.add("忽略了未知表：" + table.name());
				}
			}
			SqliteTable profiles = require(tables, BackupSchema.TABLE_PROFILES);
			SqliteTable items = require(tables, BackupSchema.TABLE_ITEMS);

			List<LoadedProfile> loaded = readProfiles(profiles, items, problems);

			SqliteTable fileTable = withFiles ? find(tables, BackupSchema.TABLE_FILES) : null;
			Map<String, List<BackupFile>> files = fileTable == null ? Map.of() : readFiles(fileTable, problems);
			return new BackupContents(loaded, files, problems);
		}
	}

	private static SqliteTable find(List<SqliteTable> tables, String name) {
		for (SqliteTable table : tables) {
			if (table.name().equalsIgnoreCase(name)) {
				return table;
			}
		}
		return null;
	}

	private static SqliteTable require(List<SqliteTable> tables, String name) throws IOException {
		for (SqliteTable table : tables) {
			if (table.name().equalsIgnoreCase(name)) {
				return table;
			}
		}
		throw new cn.ataraxia.weavepacks.core.sqlite.SqliteFormatException("备份里缺少表：" + name);
	}

	private static List<LoadedProfile> readProfiles(SqliteTable profiles, SqliteTable items, List<String> problems) {
		Map<String, Integer> itemCols = items.columnIndexes();
		int colProfileId = indexOf(itemCols, BackupSchema.COL_PROFILE_ID);
		int colOrder = indexOf(itemCols, BackupSchema.COL_ORDER_INDEX);
		int colKey = indexOf(itemCols, BackupSchema.COL_PACK_KEY);
		int colHash = indexOf(itemCols, BackupSchema.COL_PACK_HASH);

		int colShape = optionalIndexOf(itemCols, BackupSchema.COL_PACK_SHAPE);
		int colSource = indexOf(itemCols, BackupSchema.COL_SOURCE_TYPE);
		int colFilename = indexOf(itemCols, BackupSchema.COL_FILENAME);
		int colDisplay = indexOf(itemCols, BackupSchema.COL_DISPLAY_NAME);
		int colEnabled = indexOf(itemCols, BackupSchema.COL_ENABLED);

		Map<Long, List<Row>> byProfile = new LinkedHashMap<>();
		for (Object[] row : items.rows()) {
			long profileId = asLong(row[colProfileId]);
			Row entry = new Row(asLong(row[colOrder]), asString(row[colKey]), asString(row[colHash]),
					colShape < 0 ? null : asString(row[colShape]),
					asString(row[colSource]), asString(row[colFilename]), asString(row[colDisplay]),
					asLong(row[colEnabled]) != 0);
			byProfile.computeIfAbsent(profileId, key -> new ArrayList<>()).add(entry);
		}

		Map<String, Integer> profileCols = profiles.columnIndexes();
		int colId = indexOf(profileCols, BackupSchema.COL_ID);
		int colName = indexOf(profileCols, BackupSchema.COL_NAME);
		int colCreated = indexOf(profileCols, BackupSchema.COL_CREATED_AT);
		int colAlgo = indexOf(profileCols, BackupSchema.COL_HASH_ALGO);

		List<LoadedProfile> result = new ArrayList<>();
		Set<String> names = new HashSet<>();
		for (Object[] row : profiles.rows()) {
			long id = asLong(row[colId]);
			String name = asString(row[colName]);
			String algorithm = asString(row[colAlgo]);
			Instant createdAt = parseInstant(asString(row[colCreated]));
			if (name == null || name.isBlank()) {
				problems.add("配置档 id=" + id + " 没有名字，已跳过");
				continue;
			}
			if (!Profile.HASH_ALGO.equals(algorithm)) {
				problems.add("配置档「" + name + "」用的是 " + algorithm + "，本版本只认 " + Profile.HASH_ALGO + "，可能匹配不上");
			}
			String unique = uniqueName(name, names);
			if (!unique.equals(name)) {
				problems.add("配置档重名，已改名为「" + unique + "」");
			}

			List<Row> entries = byProfile.getOrDefault(id, List.of());
			entries = new ArrayList<>(entries);
			entries.sort(Comparator.comparingLong(Row::order));

			List<PackRef> enabled = new ArrayList<>();
			List<PackRef> disabled = new ArrayList<>();
			Set<String> seen = new HashSet<>();
			for (Row entry : entries) {
				PackRef ref = toRef(entry, problems, name);
				if (ref == null) {
					continue;
				}
				if (!seen.add(ref.packKey())) {
					continue;
				}
				(entry.enabled() ? enabled : disabled).add(ref);
			}
			try {
				result.add(new LoadedProfile(id, new Profile(unique, createdAt, enabled, disabled)));
			} catch (RuntimeException e) {
				problems.add("配置档「" + name + "」数据不完整，已跳过：" + e.getMessage());
			}
		}
		return result;
	}

	private static PackRef toRef(Row row, List<String> problems, String profileName) {
		try {
			SourceType type = SourceType.fromId(row.source());
			String display = row.display() == null || row.display().isBlank() ? row.key() : row.display();
			return switch (type) {
				case FILE -> PackRef.file(row.hash(), row.shape(), row.filename(), display);
				case BUILTIN -> PackRef.builtin(stripPrefix(row.key(), "builtin:"), display);
				case MOD_BUILTIN -> PackRef.modBuiltin(stripPrefix(row.key(), "mod:"), display);
			};
		} catch (RuntimeException e) {
			problems.add("配置档「" + profileName + "」里有无法识别的条目 " + row.key() + "：" + e.getMessage());
			return null;
		}
	}

	private static String stripPrefix(String key, String prefix) {
		if (key == null || !key.startsWith(prefix) || key.length() <= prefix.length()) {
			throw new IllegalArgumentException("pack_key 形态不对：" + key);
		}
		return key.substring(prefix.length());
	}

	private static Map<String, List<BackupFile>> readFiles(SqliteTable files, List<String> problems) {
		Map<String, Integer> cols = files.columnIndexes();
		int colHash = indexOf(cols, BackupSchema.COL_PACK_HASH);
		int colPath = indexOf(cols, BackupSchema.COL_RELATIVE_PATH);
		int colData = indexOf(cols, BackupSchema.COL_DATA);

		Map<String, List<BackupFile>> byHash = new HashMap<>();
		Set<String> seen = new HashSet<>();
		for (Object[] row : files.rows()) {
			String hash = asString(row[colHash]);
			String path = asString(row[colPath]);
			Object data = row[colData];
			if (hash == null || path == null || !(data instanceof byte[] bytes)) {
				problems.add("文件条目数据不全，已跳过：" + path);
				continue;
			}
			try {
				BackupPaths.requireSafe(path);
			} catch (IllegalArgumentException e) {
				problems.add("文件路径不安全，已跳过：" + e.getMessage());
				continue;
			}
			if (!seen.add(hash + "/" + path)) {
				continue;
			}
			byHash.computeIfAbsent(hash, key -> new ArrayList<>()).add(BackupFile.of(path, bytes));
		}
		return byHash;
	}

	private static int optionalIndexOf(Map<String, Integer> columns, String name) {
		Integer index = columns.get(name.toLowerCase(java.util.Locale.ROOT));
		return index == null ? -1 : index;
	}

	private static int indexOf(Map<String, Integer> columns, String name) {
		Integer index = columns.get(name.toLowerCase(java.util.Locale.ROOT));
		if (index == null) {
			throw new IllegalArgumentException("备份缺少列：" + name);
		}
		return index;
	}

	private static String uniqueName(String name, Set<String> used) {
		if (used.add(name)) {
			return name;
		}
		for (int i = 2; ; i++) {
			String candidate = name + " (" + i + ")";
			if (used.add(candidate)) {
				return candidate;
			}
		}
	}

	private static Instant parseInstant(String text) {
		if (text == null || text.isBlank()) {
			return Instant.EPOCH;
		}
		try {
			return Instant.parse(text);
		} catch (DateTimeParseException e) {
			return Instant.EPOCH;
		}
	}

	private static String asString(Object value) {
		return value instanceof String s ? s : null;
	}

	private static long asLong(Object value) {
		return value instanceof Number n ? n.longValue() : 0L;
	}

	private record Row(long order, String key, String hash, String shape, String source, String filename,
			String display, boolean enabled) {
	}
}
