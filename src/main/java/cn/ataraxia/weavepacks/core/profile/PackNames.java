package cn.ataraxia.weavepacks.core.profile;

import java.util.Locale;
import java.util.regex.Pattern;

public final class PackNames {

	private static final Pattern BRACKETED_VERSION =
			Pattern.compile("\\s*[\\(\\[\\{]\\s*v?\\d+(\\.\\d+)*[a-z]?\\s*[\\)\\]\\}]\\s*$");

	private static final Pattern DOTTED_VERSION =
			Pattern.compile("\\s+v?\\d+(\\.\\d+)+[a-z]?\\s*$");

	private static final Pattern SHORT_VERSION =
			Pattern.compile("\\s+v\\d+[a-z]?\\s*$");

	private static final Pattern SEPARATORS = Pattern.compile("[^a-z0-9.]+");

	private PackNames() {
	}

	public static String key(String displayName, String filename) {
		String base = filename == null || filename.isBlank() ? displayName : filename;
		if (base == null) {
			return "";
		}
		base = stripDirectory(base);
		base = stripArchiveExtension(base);
		return normalize(base);
	}

	public static String normalize(String raw) {
		String text = raw.toLowerCase(Locale.ROOT);

		text = SEPARATORS.matcher(text).replaceAll(" ").trim();

		for (int i = 0; i < 8; i++) {
			String trimmed = stripOneVersionSuffix(text);
			if (trimmed.equals(text)) {
				break;
			}
			text = trimmed;
		}

		text = text.replace('.', ' ').trim().replaceAll("\\s+", " ");
		return text;
	}

	private static String stripOneVersionSuffix(String text) {
		for (Pattern pattern : new Pattern[] {BRACKETED_VERSION, DOTTED_VERSION, SHORT_VERSION}) {
			String replaced = pattern.matcher(text).replaceAll("");
			if (!replaced.equals(text)) {
				return replaced.trim();
			}
		}
		return text;
	}

	private static String stripDirectory(String raw) {
		String text = raw.replace('\\', '/');
		int slash = text.lastIndexOf('/');
		return slash < 0 ? text : text.substring(slash + 1);
	}

	private static String stripArchiveExtension(String raw) {
		String lower = raw.toLowerCase(Locale.ROOT);
		for (String suffix : new String[] {".zip", ".jar"}) {
			if (lower.endsWith(suffix) && raw.length() > suffix.length()) {
				return raw.substring(0, raw.length() - suffix.length());
			}
		}
		return raw;
	}
}
