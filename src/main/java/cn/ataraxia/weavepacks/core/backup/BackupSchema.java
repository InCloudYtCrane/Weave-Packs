package cn.ataraxia.weavepacks.core.backup;

public final class BackupSchema {

	public static final String TABLE_PROFILES = "profiles";
	public static final String TABLE_ITEMS = "profile_items";
	public static final String TABLE_FILES = "pack_files";

	public static final String CREATE_PROFILES =
			"CREATE TABLE profiles(id INTEGER, name TEXT, created_at TEXT, hash_algo TEXT)";

	public static final String CREATE_ITEMS = "CREATE TABLE profile_items("
			+ "profile_id INTEGER, order_index INTEGER, pack_key TEXT, pack_hash TEXT, pack_shape TEXT,"
			+ " source_type TEXT, filename TEXT, display_name TEXT, enabled INTEGER)";

	public static final String CREATE_FILES =
			"CREATE TABLE pack_files(pack_hash TEXT, relative_path TEXT, data BLOB, is_license INTEGER, is_readme INTEGER)";

	public static final String COL_ID = "id";
	public static final String COL_NAME = "name";
	public static final String COL_CREATED_AT = "created_at";
	public static final String COL_HASH_ALGO = "hash_algo";

	public static final String COL_PROFILE_ID = "profile_id";
	public static final String COL_ORDER_INDEX = "order_index";
	public static final String COL_PACK_KEY = "pack_key";
	public static final String COL_PACK_HASH = "pack_hash";

	public static final String COL_PACK_SHAPE = "pack_shape";
	public static final String COL_SOURCE_TYPE = "source_type";
	public static final String COL_FILENAME = "filename";
	public static final String COL_DISPLAY_NAME = "display_name";
	public static final String COL_ENABLED = "enabled";

	public static final String COL_RELATIVE_PATH = "relative_path";
	public static final String COL_DATA = "data";
	public static final String COL_IS_LICENSE = "is_license";
	public static final String COL_IS_README = "is_readme";

	private BackupSchema() {
	}
}
