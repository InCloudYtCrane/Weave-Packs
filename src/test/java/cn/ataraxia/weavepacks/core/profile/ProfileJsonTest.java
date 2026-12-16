package cn.ataraxia.weavepacks.core.profile;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileJsonTest {

	private static final String HASH_A = "3f1c9a".repeat(10) + "abcd";
	private static final String HASH_B = "b7c2d4".repeat(10) + "1234";

	@Test
	void roundTripKeepsEverything() {
		Profile original = new Profile("视觉整合 A", Instant.parse("2026-12-09T12:00:00Z"),
				List.of(
						PackRef.file(HASH_A, "Faithful_32x.zip", "Faithful 32x"),
						PackRef.builtin("vanilla", "Default"),
						PackRef.modBuiltin("fabric/sodium", "Sodium")),
				List.of(PackRef.file(HASH_B, "SomePack.zip", "Some Pack")));

		Profile parsed = ProfileJson.read(ProfileJson.write(original));

		assertEquals(original, parsed);
	}

	@Test
	void structuralFingerprintRoundTripsAndIsOptional() {
		String shape = "a1b2c3d4".repeat(64);
		Profile withShape = new Profile("带指纹", Instant.parse("2026-12-09T12:00:00Z"),
				List.of(PackRef.file(HASH_A, shape, "Faithful_32x.zip", "Faithful 32x")),
				List.of());

		String json = ProfileJson.write(withShape);
		assertTrue(json.contains("pack_shape"));
		assertEquals(withShape, ProfileJson.read(json));

		String legacy = """
				{
				  "schema": 2,
				  "name": "老配置档",
				  "created_at": "2026-12-09T12:00:00Z",
				  "hash_algo": "sha256-content-v1",
				  "enabled": [
				    {"order_index": 0, "pack_key": "sha256:%s", "pack_hash": "%s",
				     "source_type": "file", "filename": "Faithful_32x.zip", "display_name": "Faithful 32x"}
				  ],
				  "disabled": []
				}
				""".formatted(HASH_A, HASH_A);
		Profile parsed = ProfileJson.read(legacy);
		assertEquals(null, parsed.enabled().get(0).packShape());
		assertEquals(HASH_A, parsed.enabled().get(0).packHash());
	}

	@Test
	void orderIndexDecidesOrderNotArrayOrder() {
		String json = """
				{
				  "schema": 2,
				  "name": "p",
				  "created_at": "2026-12-09T12:00:00Z",
				  "hash_algo": "sha256-content-v1",
				  "enabled": [
				    {"order_index": 1, "pack_key": "builtin:vanilla", "pack_hash": null,
				     "source_type": "builtin", "filename": null, "display_name": "Default"},
				    {"order_index": 0, "pack_key": "sha256:%s", "pack_hash": "%s",
				     "source_type": "file", "filename": "a.zip", "display_name": "A"}
				  ],
				  "disabled": []
				}
				""".formatted(HASH_A, HASH_A);

		Profile parsed = ProfileJson.read(json);

		assertEquals(PackRef.file(HASH_A, "a.zip", "A"), parsed.enabled().get(0));
		assertEquals(PackRef.builtin("vanilla", "Default"), parsed.enabled().get(1));
	}

	@Test
	void writeEmitsSequentialOrderIndexes() {
		Profile profile = Profile.create("p",
				List.of(PackRef.file(HASH_A, "a.zip", "A"), PackRef.builtin("vanilla", "Default")),
				List.of());

		String json = ProfileJson.write(profile);

		assertTrue(json.contains("\"order_index\": 0"), json);
		assertTrue(json.contains("\"order_index\": 1"), json);
	}

	@Test
	void rejectsWrongSchema() {
		String json = validJson().replace("\"schema\": 2", "\"schema\": 3");
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ProfileJson.read(json));
		assertTrue(e.getMessage().contains("schema"), e.getMessage());
	}

	@Test
	void rejectsUnknownHashAlgorithm() {
		String json = validJson().replace("sha256-content-v1", "md5-foo");
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ProfileJson.read(json));
		assertTrue(e.getMessage().contains("hash_algo"), e.getMessage());
	}

	@Test
	void rejectsFilePackWithoutHash() {
		String json = validJson().replace("\"pack_hash\": \"" + HASH_A + "\"", "\"pack_hash\": null");
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ProfileJson.read(json));
		assertTrue(e.getMessage().contains("sha256"), e.getMessage());
	}

	@Test
	void rejectsBuiltinPackCarryingHash() {
		String json = """
				{
				  "schema": 2, "name": "p", "created_at": "2026-12-09T12:00:00Z",
				  "hash_algo": "sha256-content-v1",
				  "enabled": [
				    {"order_index": 0, "pack_key": "builtin:vanilla", "pack_hash": "%s",
				     "source_type": "builtin", "filename": null, "display_name": "Default"}
				  ],
				  "disabled": []
				}
				""".formatted(HASH_A);
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ProfileJson.read(json));
		assertTrue(e.getMessage().contains("must not carry a pack_hash"), e.getMessage());
	}

	@Test
	void rejectsSamePackTwiceInOneList() {
		String json = """
				{
				  "schema": 2, "name": "p", "created_at": "2026-12-09T12:00:00Z",
				  "hash_algo": "sha256-content-v1",
				  "enabled": [
				    {"order_index": 0, "pack_key": "builtin:vanilla", "pack_hash": null,
				     "source_type": "builtin", "filename": null, "display_name": "Default"},
				    {"order_index": 1, "pack_key": "builtin:vanilla", "pack_hash": null,
				     "source_type": "builtin", "filename": null, "display_name": "Default"}
				  ],
				  "disabled": []
				}
				""";
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ProfileJson.read(json));
		assertTrue(e.getMessage().contains("twice"), e.getMessage());
	}

	@Test
	void rejectsUnknownSourceType() {
		String json = validJson().replace("\"source_type\": \"builtin\"", "\"source_type\": \"steam\"");
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ProfileJson.read(json));
		assertTrue(e.getMessage().contains("source_type"), e.getMessage());
	}

	@Test
	void rejectsMissingRequiredField() {
		String json = validJson().replace(", \"display_name\": \"Default\"", "");
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ProfileJson.read(json));
		assertTrue(e.getMessage().contains("display_name"), e.getMessage());
	}

	@Test
	void rejectsPackInBothColumns() {
		String json = """
				{
				  "schema": 2, "name": "p", "created_at": "2026-12-09T12:00:00Z",
				  "hash_algo": "sha256-content-v1",
				  "enabled": [
				    {"order_index": 0, "pack_key": "builtin:vanilla", "pack_hash": null,
				     "source_type": "builtin", "filename": null, "display_name": "Default"}
				  ],
				  "disabled": [
				    {"order_index": 0, "pack_key": "builtin:vanilla", "pack_hash": null,
				     "source_type": "builtin", "filename": null, "display_name": "Default"}
				  ]
				}
				""";
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ProfileJson.read(json));
		assertTrue(e.getMessage().contains("at once"), e.getMessage());
	}

	static String validJson() {
		return """
				{
				  "schema": 2,
				  "name": "p",
				  "created_at": "2026-12-09T12:00:00Z",
				  "hash_algo": "sha256-content-v1",
				  "enabled": [
				    {"order_index": 0, "pack_key": "sha256:%s", "pack_hash": "%s",
				     "source_type": "file", "filename": "a.zip", "display_name": "A"},
				    {"order_index": 1, "pack_key": "builtin:vanilla", "pack_hash": null,
				     "source_type": "builtin", "filename": null, "display_name": "Default"}
				  ],
				  "disabled": []
				}
				""".formatted(HASH_A, HASH_A);
	}
}
