package cn.ataraxia.weavepacks.core.backup;

import java.util.Locale;

public record BackupFile(String relativePath, byte[] data, boolean license, boolean readme) {

	public static BackupFile of(String relativePath, byte[] data) {
		String name = relativePath;
		int slash = name.lastIndexOf('/');
		if (slash >= 0) {
			name = name.substring(slash + 1);
		}
		String upper = name.toUpperCase(Locale.ROOT);
		boolean license = upper.startsWith("LICENSE") || upper.startsWith("LICENCE")
				|| upper.startsWith("COPYING") || upper.equals("UNLICENSE");
		boolean readme = upper.startsWith("README");
		return new BackupFile(relativePath, data, license, readme);
	}
}
