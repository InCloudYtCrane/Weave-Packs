package cn.ataraxia.weavepacks.core.profile;

public enum SourceType {

	FILE("file"),

	BUILTIN("builtin"),

	MOD_BUILTIN("mod_builtin");

	private final String id;

	SourceType(String id) {
		this.id = id;
	}

	public String id() {
		return id;
	}

	public static SourceType fromId(String id) {
		for (SourceType type : values()) {
			if (type.id.equals(id)) {
				return type;
			}
		}
		throw new IllegalArgumentException("unknown source_type: " + id);
	}
}
