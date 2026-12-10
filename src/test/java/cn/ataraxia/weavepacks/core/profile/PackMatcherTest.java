package cn.ataraxia.weavepacks.core.profile;

import cn.ataraxia.weavepacks.core.hash.PackShape;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackMatcherTest {

	private static String hexOf(String prefix, int count) {
		List<String> paths = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			paths.add(prefix + "/file_" + i + ".png");
		}
		return PackShape.ofPaths(paths).hex();
	}

	private static String fakeHash(char fill) {
		return String.valueOf(fill).repeat(64);
	}

	private static PackMatcher.Candidate candidate(String hash, String filename, String displayName) {
		return new PackMatcher.Candidate(PackRef.packKeyFor(hash), filename, displayName);
	}

	@Test
	void exactHashWinsAndIsSilent() {
		PackRef wanted = PackRef.file(fakeHash('a'), "Faithful_32x.zip", "Faithful 32x");
		PackMatcher.Result result = PackMatcher.match(
				List.of(wanted),
				List.of(candidate(fakeHash('a'), "renamed.zip", "Whatever")),
				key -> null);

		assertEquals(1, result.matches().size());
		assertEquals(PackMatcher.Tier.EXACT, result.matches().get(0).tier());
		assertTrue(result.isClean());
	}

	@Test
	void sameFilenameCatchesAnUpgradedPack() {
		PackRef wanted = PackRef.file(fakeHash('a'), "Faithful_32x.zip", "Faithful 32x");
		PackMatcher.Result result = PackMatcher.match(
				List.of(wanted),
				List.of(candidate(fakeHash('b'), "Faithful_32x.zip", "Faithful 32x v2")),
				key -> null);

		assertEquals(PackMatcher.Tier.SAME_FILENAME, result.matches().get(0).tier());
		assertTrue(result.missing().isEmpty());
	}

	@Test
	void sameNameCatchesARenamedVersion() {
		PackRef wanted = PackRef.file(fakeHash('a'), "Faithful_32x_1.21.1.zip", "Faithful 32x");
		PackMatcher.Result result = PackMatcher.match(
				List.of(wanted),
				List.of(candidate(fakeHash('b'), "Faithful_32x_1.21.4.zip", "Faithful 32x v1.3")),
				key -> null);

		assertEquals(PackMatcher.Tier.SAME_NAME, result.matches().get(0).tier());
	}

	@Test
	void differentResolutionIsNotMerged() {

		assertFalse(PackNames.key("Faithful 32x", null).equals(PackNames.key("Faithful 64x", null)));
	}

	@Test
	void trailingVersionIsStripped() {
		assertEquals("faithful 32x", PackNames.key("Faithful 32x", null));
		assertEquals("faithful 32x", PackNames.key("Faithful 32x v1.2", null));
		assertEquals("faithful 32x", PackNames.key("Faithful_32x_1.21.1.zip", null));
		assertEquals("faithful 32x", PackNames.key(null, "Faithful 32x (v2.0).zip"));

		assertEquals("pack 2", PackNames.key("Pack 2", null));
	}

	@Test
	void structureTierFindsARenamedAndUpgradedPack() {
		String oldShape = hexOf("assets/block", 300);
		PackRef wanted = PackRef.file(fakeHash('a'), "old_name.zip", "Some Old Name");
		wanted = new PackRef(wanted.packKey(), wanted.packHash(), oldShape, SourceType.FILE,
				wanted.filename(), wanted.displayName());

		String newShape = hexOf("assets/block", 300);
		PackMatcher.Result result = PackMatcher.match(
				List.of(wanted),
				List.of(candidate(fakeHash('b'), "totally_different.zip", "Brand New Title")),
				key -> newShape);

		assertEquals(PackMatcher.Tier.STRUCTURE, result.matches().get(0).tier());
	}

	@Test
	void structurallySimilarButIndistinguishableIsReportedAsAmbiguity() {
		String oldShape = hexOf("assets/block", 300);
		PackRef wanted = new PackRef(PackRef.packKeyFor(fakeHash('a')), fakeHash('a'), oldShape,
				SourceType.FILE, "old_name.zip", "Some Old Name");

		PackMatcher.Result result = PackMatcher.match(
				List.of(wanted),
				List.of(candidate(fakeHash('b'), "a.zip", "Title A"),
						candidate(fakeHash('c'), "b.zip", "Title B")),
				key -> oldShape);

		assertTrue(result.matches().isEmpty());
		assertEquals(1, result.ambiguities().size());
		assertEquals(PackMatcher.Tier.STRUCTURE, result.ambiguities().get(0).tier());
		assertFalse(result.isClean());
	}

	@Test
	void twoLocalPacksWithTheSameFilenameAreNotGuessed() {
		PackRef wanted = PackRef.file(fakeHash('a'), "pack.zip", "Pack");
		PackMatcher.Result result = PackMatcher.match(
				List.of(wanted),
				List.of(candidate(fakeHash('b'), "sub1/pack.zip", "Pack"),
						candidate(fakeHash('c'), "sub2/pack.zip", "Pack")),
				key -> null);

		assertTrue(result.matches().isEmpty());
		assertEquals(1, result.ambiguities().size());
	}

	@Test
	void unmatchedEntriesLandInMissing() {
		PackRef wanted = PackRef.file(fakeHash('a'), "gone.zip", "Gone Pack");
		PackMatcher.Result result = PackMatcher.match(List.of(wanted), List.of(), key -> null);

		assertEquals(1, result.missing().size());
		assertEquals(wanted, result.missing().get(0));
	}

	@Test
	void builtinPacksAreOnlyMatchedByKey() {
		PackRef vanilla = PackRef.builtin("vanilla", "Default");
		PackMatcher.Result result = PackMatcher.match(
				List.of(vanilla),
				List.of(candidate(fakeHash('b'), null, "Default")),
				key -> null);

		assertTrue(result.matches().isEmpty());
		assertEquals(1, result.missing().size());
	}

	@Test
	void aCandidateIsNeverHandedToTwoEntries() {
		PackRef first = PackRef.file(fakeHash('a'), "same.zip", "Same");
		PackRef second = PackRef.file(fakeHash('b'), "same.zip", "Same");

		PackMatcher.Result result = PackMatcher.match(
				List.of(first, second),
				List.of(candidate(fakeHash('c'), "same.zip", "Same")),
				key -> null);

		assertEquals(1, result.matches().size());
		assertEquals(1, result.missing().size());
	}
}
