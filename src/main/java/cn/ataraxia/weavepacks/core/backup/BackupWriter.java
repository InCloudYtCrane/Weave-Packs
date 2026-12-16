package cn.ataraxia.weavepacks.core.backup;

import cn.ataraxia.weavepacks.core.profile.PackRef;
import cn.ataraxia.weavepacks.core.profile.Profile;
import cn.ataraxia.weavepacks.core.sqlite.SqliteFileWriter;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class BackupWriter implements Closeable {

	private final SqliteFileWriter sqlite;
	private final SqliteFileWriter.Table profilesTable;
	private final SqliteFileWriter.Table itemsTable;
	private final SqliteFileWriter.Table filesTable;
	private final Set<String> storedFiles = new HashSet<>();
	private long fileBytes;
	private final List<Long> profileIds = new ArrayList<>();
	private long nextProfileId = 1;
	private long nextOrderIndex;
	private boolean finished;

	public BackupWriter(Path target) throws IOException {
		this.sqlite = new SqliteFileWriter(target);
		this.profilesTable = sqlite.createTable(BackupSchema.TABLE_PROFILES, BackupSchema.CREATE_PROFILES,
				BackupSchema.COL_ID, BackupSchema.COL_NAME, BackupSchema.COL_CREATED_AT, BackupSchema.COL_HASH_ALGO);
		this.itemsTable = sqlite.createTable(BackupSchema.TABLE_ITEMS, BackupSchema.CREATE_ITEMS,
				BackupSchema.COL_PROFILE_ID, BackupSchema.COL_ORDER_INDEX, BackupSchema.COL_PACK_KEY,
				BackupSchema.COL_PACK_HASH, BackupSchema.COL_PACK_SHAPE, BackupSchema.COL_SOURCE_TYPE,
				BackupSchema.COL_FILENAME, BackupSchema.COL_DISPLAY_NAME, BackupSchema.COL_ENABLED);
		this.filesTable = sqlite.createTable(BackupSchema.TABLE_FILES, BackupSchema.CREATE_FILES,
				BackupSchema.COL_PACK_HASH, BackupSchema.COL_RELATIVE_PATH, BackupSchema.COL_DATA,
				BackupSchema.COL_IS_LICENSE, BackupSchema.COL_IS_README);
	}

	public long addProfile(Profile profile) throws IOException {
		if (finished) {
			throw new IllegalStateException("备份已经写完了");
		}
		long id = nextProfileId++;
		profilesTable.addRow(id, profile.name(),
				DateTimeFormatter.ISO_INSTANT.format(profile.createdAt()), Profile.HASH_ALGO);

		for (PackRef ref : profile.enabled()) {
			addItem(id, ref, true);
		}
		for (PackRef ref : profile.disabled()) {
			addItem(id, ref, false);
		}
		profileIds.add(id);
		return id;
	}

	private void addItem(long profileId, PackRef ref, boolean enabled) throws IOException {
		itemsTable.addRow(profileId, nextOrderIndex++, ref.packKey(), ref.packHash(), ref.packShape(),
				ref.sourceType().id(), ref.filename(), ref.displayName(), enabled ? 1L : 0L);
	}

	public boolean addFile(String packHash, BackupFile file) throws IOException {
		if (finished) {
			throw new IllegalStateException("备份已经写完了");
		}
		if (packHash == null) {
			throw new IllegalArgumentException("文件本体必须带 pack_hash");
		}
		BackupPaths.requireSafe(file.relativePath());
		String key = packHash + "/" + file.relativePath();
		if (!storedFiles.add(key)) {
			return false;
		}
		filesTable.addRow(packHash, file.relativePath(), file.data(),
				file.license() ? 1L : 0L, file.readme() ? 1L : 0L);
		fileBytes += file.data().length;
		return true;
	}

	public int fileCount() {
		return storedFiles.size();
	}

	public long bytesWritten() {
		return fileBytes;
	}

	public void finish() throws IOException {
		if (finished) {
			return;
		}
		finished = true;
		sqlite.finish();
	}

	@Override
	public void close() throws IOException {
		if (finished) {
			sqlite.close();
			return;
		}
		finished = true;
		sqlite.close();
	}
}
