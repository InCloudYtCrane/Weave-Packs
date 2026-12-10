package cn.ataraxia.weavepacks.core.profile;

import cn.ataraxia.weavepacks.core.hash.ContentHashV1;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public record Profile(String name, Instant createdAt, List<PackRef> enabled, List<PackRef> disabled) {

	public static final int SCHEMA = 2;

	public static final String HASH_ALGO = ContentHashV1.ALGORITHM;

	public static final int MAX_NAME_LENGTH = 64;

	private static final String ILLEGAL_NAME_CHARS = "/\\:*?\"<>|";

	public Profile {
		requireValidName(name);
		if (createdAt == null) {
			throw new IllegalArgumentException("created_at is required");
		}
		enabled = List.copyOf(enabled);
		disabled = List.copyOf(disabled);
		requireUniqueKeys(enabled, "enabled");
		requireUniqueKeys(disabled, "disabled");
		requireDisjoint(enabled, disabled);
	}

	public static Profile create(String name, List<PackRef> enabled, List<PackRef> disabled) {
		return new Profile(name, Instant.now(), enabled, disabled);
	}

	public Profile renamed(String newName) {
		return new Profile(newName, createdAt, enabled, disabled);
	}

	public Profile copied(String newName) {
		return new Profile(newName, Instant.now(), enabled, disabled);
	}

	public boolean isEnabled(String packKey) {
		return enabled.stream().anyMatch(ref -> ref.packKey().equals(packKey));
	}

	public static void requireValidName(String name) {
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("profile name must not be blank");
		}
		if (name.length() > MAX_NAME_LENGTH) {
			throw new IllegalArgumentException("profile name is longer than " + MAX_NAME_LENGTH + " chars");
		}
		if (name.startsWith(".") || name.startsWith(" ") || name.endsWith(" ") || name.endsWith(".")) {
			throw new IllegalArgumentException("profile name must not start with '.' or space, or end with space or '.'");
		}
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if (c < 0x20 || c == 0x7F) {
				throw new IllegalArgumentException("profile name must not contain control characters");
			}
			if (ILLEGAL_NAME_CHARS.indexOf(c) >= 0) {
				throw new IllegalArgumentException("profile name must not contain any of: " + ILLEGAL_NAME_CHARS);
			}
		}
	}

	private static void requireUniqueKeys(List<PackRef> refs, String listName) {
		Set<String> seen = new HashSet<>();
		for (PackRef ref : refs) {
			if (!seen.add(ref.packKey())) {
				throw new IllegalArgumentException(
						listName + " contains the same pack twice: " + ref.packKey());
			}
		}
	}

	private static void requireDisjoint(List<PackRef> enabled, List<PackRef> disabled) {
		Set<String> keys = new HashSet<>();
		for (PackRef ref : enabled) {
			keys.add(ref.packKey());
		}
		List<String> both = new ArrayList<>();
		for (PackRef ref : disabled) {
			if (keys.contains(ref.packKey())) {
				both.add(ref.packKey());
			}
		}
		if (!both.isEmpty()) {
			throw new IllegalArgumentException("packs cannot be enabled and disabled at once: " + both);
		}
	}
}
