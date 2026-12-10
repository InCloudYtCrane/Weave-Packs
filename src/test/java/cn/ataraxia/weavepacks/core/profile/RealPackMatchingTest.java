package cn.ataraxia.weavepacks.core.profile;

import cn.ataraxia.weavepacks.core.hash.PackShape;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealPackMatchingTest {

	private static String hash(char fill) {
		return String.valueOf(fill).repeat(64);
	}

	private static List<String> realisticPack() {
		List<String> paths = new ArrayList<>();
		paths.add("pack.mcmeta");
		paths.add("pack.png");
		for (int i = 0; i < 400; i++) {
			paths.add("assets/minecraft/textures/block/block_" + i + ".png");
		}
		for (int i = 0; i < 120; i++) {
			paths.add("assets/minecraft/textures/item/item_" + i + ".png");
		}
		for (int i = 0; i < 60; i++) {
			paths.add("assets/minecraft/models/block/block_" + i + ".json");
		}
		paths.add("assets/minecraft/lang/en_us.json");
		paths.add("assets/minecraft/lang/zh_cn.json");
		paths.add("assets/minecraft/sounds.json");
		return paths;
	}

	private static List<String> upgraded(List<String> base) {
		List<String> next = new ArrayList<>(base);

		for (int i = 0; i < 12; i++) {
			next.add("assets/minecraft/textures/block/copper_" + i + ".png");
		}
		for (int i = 0; i < 6; i++) {
			next.remove("assets/minecraft/textures/block/block_" + i + ".png");
		}
		return next;
	}

	@Test
	void aVersionBumpStaysWellAboveTheThreshold() {
		double score = PackShape.ofPaths(realisticPack()).similarity(PackShape.ofPaths(upgraded(realisticPack())));

		assertTrue(score >= 0.85, "版本升级后相似度掉到阈值以下了：" + score);
	}

	@Test
	void aDifferentPackStaysFarBelowTheThreshold() {
		List<String> other = new ArrayList<>();
		other.add("pack.mcmeta");
		for (int i = 0; i < 400; i++) {
			other.add("assets/sodium/textures/terrain_" + i + ".png");
		}
		for (int i = 0; i < 60; i++) {
			other.add("assets/sodium/lang/lang_" + i + ".json");
		}

		double score = PackShape.ofPaths(realisticPack()).similarity(PackShape.ofPaths(other));
		assertTrue(score < 0.5, "两个不同的包不该这么像：" + score);
	}

	@Test
	void twoPacksWithTheSameLayoutAreNotGuessedApart() {
		List<String> paths = realisticPack();
		assertEquals(1.0, PackShape.ofPaths(paths).similarity(PackShape.ofPaths(realisticPack())), 1e-9);

		String shape = PackShape.ofPaths(paths).hex();
		PackRef wanted = new PackRef(PackRef.packKeyFor(hash('a')), hash('a'), shape, SourceType.FILE,
				"old-name.zip", "Original Title");

		PackMatcher.Result result = PackMatcher.match(
				List.of(wanted),
				List.of(new PackMatcher.Candidate(PackRef.packKeyFor(hash('b')), "a.zip", "Pack A"),
						new PackMatcher.Candidate(PackRef.packKeyFor(hash('c')), "b.zip", "Pack B")),
				key -> shape);

		assertTrue(result.matches().isEmpty(), "布局一样的两套包，不该替用户选一个");
		assertEquals(1, result.ambiguities().size());
	}

	@Test
	void aClearNameBeatsAnIdenticalLayout() {
		String shape = PackShape.ofPaths(realisticPack()).hex();
		PackRef wanted = new PackRef(PackRef.packKeyFor(hash('a')), hash('a'), shape, SourceType.FILE,
				"Faithful_32x.zip", "Faithful 32x");

		PackMatcher.Result result = PackMatcher.match(
				List.of(wanted),
				List.of(new PackMatcher.Candidate(PackRef.packKeyFor(hash('b')), "Faithful_64x.zip", "Faithful 64x"),
						new PackMatcher.Candidate(PackRef.packKeyFor(hash('c')), "Faithful_32x_v2.zip", "Faithful 32x v2")),
				key -> shape);

		assertEquals(1, result.matches().size());
		assertEquals(PackMatcher.Tier.SAME_NAME, result.matches().get(0).tier());
		assertEquals("Faithful_32x_v2.zip", result.matches().get(0).candidate().filename());
	}

	@Test
	void aRenamedUpgradeIsFoundByStructureAlone() {
		String oldShape = PackShape.ofPaths(realisticPack()).hex();
		String newShape = PackShape.ofPaths(upgraded(realisticPack())).hex();

		PackRef wanted = new PackRef(PackRef.packKeyFor(hash('a')), hash('a'), oldShape, SourceType.FILE,
				"faithful-old.zip", "Faithful 32x");

		PackMatcher.Result result = PackMatcher.match(
				List.of(wanted),
				List.of(new PackMatcher.Candidate(PackRef.packKeyFor(hash('b')), "completely-renamed.zip",
						"Something Else Entirely")),
				key -> newShape);

		assertEquals(1, result.matches().size());
		assertEquals(PackMatcher.Tier.STRUCTURE, result.matches().get(0).tier());
		assertTrue(result.matches().get(0).score() >= 0.85, "结构分太低：" + result.matches().get(0).score());
	}
}
