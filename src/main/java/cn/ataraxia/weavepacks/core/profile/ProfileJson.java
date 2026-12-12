package cn.ataraxia.weavepacks.core.profile;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class ProfileJson {

	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();

	private ProfileJson() {
	}

	public static String write(Profile profile) {
		JsonObject root = new JsonObject();
		root.addProperty("schema", Profile.SCHEMA);
		root.addProperty("name", profile.name());
		root.addProperty("created_at", profile.createdAt().toString());
		root.addProperty("hash_algo", Profile.HASH_ALGO);
		root.add("enabled", writeEntries(profile.enabled()));
		root.add("disabled", writeEntries(profile.disabled()));
		return GSON.toJson(root) + "\n";
	}

	private static JsonArray writeEntries(List<PackRef> refs) {
		JsonArray array = new JsonArray();
		for (int i = 0; i < refs.size(); i++) {
			PackRef ref = refs.get(i);
			JsonObject entry = new JsonObject();
			entry.addProperty("order_index", i);
			entry.addProperty("pack_key", ref.packKey());
			entry.add("pack_hash", ref.packHash() == null ? JsonNull.INSTANCE : new JsonPrimitive(ref.packHash()));
			if (ref.packShape() != null) {
				entry.addProperty("pack_shape", ref.packShape());
			}
			entry.addProperty("source_type", ref.sourceType().id());
			entry.add("filename", ref.filename() == null ? JsonNull.INSTANCE : new JsonPrimitive(ref.filename()));
			entry.addProperty("display_name", ref.displayName());
			array.add(entry);
		}
		return array;
	}

	public static Profile read(String text) {
		JsonElement parsed = JsonParser.parseString(text);
		if (!parsed.isJsonObject()) {
			throw new IllegalArgumentException("profile root must be a JSON object");
		}
		JsonObject root = parsed.getAsJsonObject();

		int schema = requireInt(root, "schema");
		if (schema != Profile.SCHEMA) {
			throw new IllegalArgumentException("unsupported schema: " + schema + " (expected " + Profile.SCHEMA + ")");
		}

		String hashAlgo = requireString(root, "hash_algo");
		if (!Profile.HASH_ALGO.equals(hashAlgo)) {
			throw new IllegalArgumentException("unsupported hash_algo: " + hashAlgo);
		}

		String name = requireString(root, "name");
		Instant createdAt = parseInstant(requireString(root, "created_at"));

		List<PackRef> enabled = readEntries(root, "enabled");
		List<PackRef> disabled = readEntries(root, "disabled");
		return new Profile(name, createdAt, enabled, disabled);
	}

	private static List<PackRef> readEntries(JsonObject root, String field) {
		JsonElement element = root.get(field);
		if (element == null || !element.isJsonArray()) {
			throw new IllegalArgumentException("'" + field + "' must be an array");
		}

		List<Indexed> indexed = new ArrayList<>();
		JsonArray array = element.getAsJsonArray();
		for (int i = 0; i < array.size(); i++) {
			JsonElement item = array.get(i);
			if (!item.isJsonObject()) {
				throw new IllegalArgumentException(field + "[" + i + "] must be an object");
			}
			JsonObject entry = item.getAsJsonObject();
			String where = field + "[" + i + "]";

			int orderIndex = requireInt(entry, "order_index", where);
			indexed.add(new Indexed(orderIndex, readEntry(entry, where)));
		}

		indexed.sort(Comparator.comparingInt(Indexed::orderIndex));
		List<PackRef> refs = new ArrayList<>(indexed.size());
		for (Indexed value : indexed) {
			refs.add(value.ref());
		}
		return refs;
	}

	private static PackRef readEntry(JsonObject entry, String where) {
		String packKey = requireString(entry, "pack_key", where);
		String packHash = optionalString(entry, "pack_hash", where);
		String packShape = optionalString(entry, "pack_shape", where);
		String sourceTypeId = requireString(entry, "source_type", where);
		String filename = optionalString(entry, "filename", where);
		String displayName = requireString(entry, "display_name", where);

		SourceType sourceType;
		try {
			sourceType = SourceType.fromId(sourceTypeId);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException(where + ".source_type: " + e.getMessage());
		}

		try {
			return new PackRef(packKey, packHash, packShape, sourceType, filename, displayName);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException(where + ": " + e.getMessage());
		}
	}

	private static Instant parseInstant(String raw) {
		try {
			return Instant.parse(raw);
		} catch (DateTimeParseException e) {
			throw new IllegalArgumentException("created_at is not an ISO-8601 instant: " + raw);
		}
	}

	private static int requireInt(JsonObject object, String field) {
		return requireInt(object, field, null);
	}

	private static int requireInt(JsonObject object, String field, String where) {
		JsonElement element = object.get(field);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException(prefix(where) + "'" + field + "' must be a number");
		}
		try {
			return element.getAsInt();
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException(prefix(where) + "'" + field + "' must be an integer");
		}
	}

	private static String requireString(JsonObject object, String field) {
		return requireString(object, field, null);
	}

	private static String requireString(JsonObject object, String field, String where) {
		String value = optionalString(object, field, where);
		if (value == null) {
			throw new IllegalArgumentException(prefix(where) + "'" + field + "' is required");
		}
		return value;
	}

	private static String optionalString(JsonObject object, String field, String where) {
		JsonElement element = object.get(field);
		if (element == null || element.isJsonNull()) {
			return null;
		}
		if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException(prefix(where) + "'" + field + "' must be a string");
		}
		return element.getAsString();
	}

	private static String prefix(String where) {
		return where == null ? "" : where + ".";
	}

	private record Indexed(int orderIndex, PackRef ref) {
	}
}
