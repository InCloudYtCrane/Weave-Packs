package cn.ataraxia.weavepacks.core.backup;

public final class BackupPaths {

	private static final String ILLEGAL_CHARS = "<>:" + (char) 34 + "|";

	private static final char BACKSLASH = "\\".charAt(0);

	private static final int MAX_LENGTH = 512;

	private BackupPaths() {
	}

	public static String requireSafe(String path) {
		if (path == null || path.isBlank()) {
			throw new IllegalArgumentException("路径为空");
		}
		if (path.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("路径过长：" + path.length() + " 字符");
		}
		if (path.indexOf(BACKSLASH) >= 0) {
			throw new IllegalArgumentException("路径不能含反斜杠：" + path);
		}
		if (path.startsWith("/")) {
			throw new IllegalArgumentException("路径不能是绝对路径：" + path);
		}
		if (path.length() >= 2 && path.charAt(1) == ':') {
			throw new IllegalArgumentException("路径不能带盘符：" + path);
		}
		for (int i = 0; i < path.length(); i++) {
			char c = path.charAt(i);
			if (c < 0x20 || c == 0x7F) {
				throw new IllegalArgumentException("路径含控制字符：" + path);
			}
			if (ILLEGAL_CHARS.indexOf(c) >= 0) {
				throw new IllegalArgumentException("路径含非法字符 " + c + "：" + path);
			}
		}
		for (String segment : path.split("/", -1)) {
			if (segment.isEmpty()) {
				throw new IllegalArgumentException("路径含空段：" + path);
			}
			if (segment.equals(".") || segment.equals("..")) {
				throw new IllegalArgumentException("路径含相对段：" + path);
			}
			if (segment.length() > 255) {
				throw new IllegalArgumentException("路径分段过长：" + segment);
			}
		}
		return path;
	}

	public static boolean isSafe(String path) {
		try {
			requireSafe(path);
			return true;
		} catch (IllegalArgumentException e) {
			return false;
		}
	}
}
