package cn.ataraxia.weavepacks.core.sqlite;

public record SqliteLimits(long maxFileBytes, long maxPayloadBytes, long maxTotalPayloadBytes,
		int maxPages, int maxOverflowPages) {

	public static SqliteLimits defaults() {
		return new SqliteLimits(2L << 30, 256L << 20, 4L << 30, 1_000_000, 65_536);
	}

	public static SqliteLimits small() {
		return new SqliteLimits(64L << 20, 8L << 20, 64L << 20, 100_000, 4_096);
	}
}
