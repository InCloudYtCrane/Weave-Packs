package cn.ataraxia.weavepacks.core.profile;

import cn.ataraxia.weavepacks.core.hash.PackShape;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class PackMatcher {

	public static final double DEFAULT_STRUCTURE_THRESHOLD = 0.85;

	public static final double AMBIGUITY_GAP = 0.15;

	public enum Tier {
		EXACT,
		SAME_FILENAME,
		SAME_NAME,
		STRUCTURE
	}

	public record Candidate(String packKey, String filename, String displayName) {
	}

	public record Match(PackRef wanted, Candidate candidate, Tier tier, double score) {
	}

	public record Ambiguity(PackRef wanted, Tier tier, List<Candidate> options) {
	}

	public record Result(List<Match> matches, List<PackRef> missing, List<Ambiguity> ambiguities) {

		public Optional<Match> matchFor(String wantedPackKey) {
			return matches.stream().filter(m -> m.wanted().packKey().equals(wantedPackKey)).findFirst();
		}

		public boolean isClean() {
			return missing.isEmpty() && ambiguities.isEmpty();
		}
	}

	@FunctionalInterface
	public interface ShapeLookup {

		String shapeHexOf(String packKey);
	}

	private PackMatcher() {
	}

	public static Result match(List<PackRef> wanted, List<Candidate> candidates, ShapeLookup shapes) {
		return match(wanted, candidates, shapes, DEFAULT_STRUCTURE_THRESHOLD);
	}

	public static Result match(List<PackRef> wanted, List<Candidate> candidates, ShapeLookup shapes,
			double structureThreshold) {
		List<Match> matches = new ArrayList<>();
		List<Ambiguity> ambiguities = new ArrayList<>();
		Set<String> usedCandidates = new HashSet<>();
		Set<String> settled = new HashSet<>();

		for (PackRef ref : wanted) {
			for (Candidate candidate : candidates) {
				if (!usedCandidates.contains(candidate.packKey()) && candidate.packKey().equals(ref.packKey())) {
					matches.add(new Match(ref, candidate, Tier.EXACT, 1.0));
					usedCandidates.add(candidate.packKey());
					settled.add(ref.packKey());
					break;
				}
			}
		}

		for (PackRef ref : wanted) {
			if (settled.contains(ref.packKey()) || ref.sourceType() != SourceType.FILE) {
				continue;
			}
			String wantedName = baseName(ref.filename());
			if (wantedName == null) {
				continue;
			}
			List<Candidate> options = new ArrayList<>();
			for (Candidate candidate : candidates) {
				if (usedCandidates.contains(candidate.packKey())) {
					continue;
				}
				String name = baseName(candidate.filename());
				if (name != null && name.equalsIgnoreCase(wantedName)) {
					options.add(candidate);
				}
			}
			settle(ref, options, Tier.SAME_FILENAME, matches, ambiguities, usedCandidates, settled);
		}

		for (PackRef ref : wanted) {
			if (settled.contains(ref.packKey()) || ref.sourceType() != SourceType.FILE) {
				continue;
			}
			String wantedKey = PackNames.key(ref.displayName(), ref.filename());
			if (wantedKey.isEmpty()) {
				continue;
			}
			List<Candidate> options = new ArrayList<>();
			for (Candidate candidate : candidates) {
				if (usedCandidates.contains(candidate.packKey())) {
					continue;
				}
				if (wantedKey.equals(PackNames.key(candidate.displayName(), candidate.filename()))) {
					options.add(candidate);
				}
			}
			settle(ref, options, Tier.SAME_NAME, matches, ambiguities, usedCandidates, settled);
		}

		for (PackRef ref : wanted) {
			if (settled.contains(ref.packKey()) || ref.sourceType() != SourceType.FILE || shapes == null) {
				continue;
			}
			PackShape wantedShape = PackShape.parse(ref.packShape());
			if (wantedShape == null || wantedShape.isEmpty()) {
				continue;
			}

			List<Scored> scored = new ArrayList<>();
			for (Candidate candidate : candidates) {
				if (usedCandidates.contains(candidate.packKey()) || candidate.filename() == null) {
					continue;
				}
				PackShape localShape = PackShape.parse(shapes.shapeHexOf(candidate.packKey()));
				if (localShape == null || localShape.isEmpty()) {
					continue;
				}
				double score = wantedShape.similarity(localShape);
				if (score >= structureThreshold) {
					scored.add(new Scored(candidate, score));
				}
			}
			scored.sort((a, b) -> Double.compare(b.score, a.score));
			if (scored.isEmpty()) {
				continue;
			}

			Scored best = scored.get(0);
			boolean clearWinner = scored.size() == 1
					|| scored.get(1).score < best.score - AMBIGUITY_GAP;
			if (!clearWinner) {

				List<Candidate> options = new ArrayList<>();
				for (Scored value : scored) {
					options.add(value.candidate);
				}
				ambiguities.add(new Ambiguity(ref, Tier.STRUCTURE, List.copyOf(options)));
				settled.add(ref.packKey());
				continue;
			}
			matches.add(new Match(ref, best.candidate, Tier.STRUCTURE, best.score));
			usedCandidates.add(best.candidate.packKey());
			settled.add(ref.packKey());
		}

		List<PackRef> missing = new ArrayList<>();
		for (PackRef ref : wanted) {
			if (!settled.contains(ref.packKey())) {
				missing.add(ref);
			}
		}

		return new Result(List.copyOf(matches), List.copyOf(missing), List.copyOf(ambiguities));
	}

	private static void settle(PackRef ref, List<Candidate> options, Tier tier, List<Match> matches,
			List<Ambiguity> ambiguities, Set<String> usedCandidates, Set<String> settled) {
		if (options.isEmpty()) {
			return;
		}
		if (options.size() > 1) {
			ambiguities.add(new Ambiguity(ref, tier, List.copyOf(options)));
			settled.add(ref.packKey());
			return;
		}
		Candidate only = options.get(0);
		matches.add(new Match(ref, only, tier, tier == Tier.SAME_NAME ? 0.8 : 0.95));
		usedCandidates.add(only.packKey());
		settled.add(ref.packKey());
	}

	private static String baseName(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String text = raw.replace('\\', '/');
		int slash = text.lastIndexOf('/');
		return slash < 0 ? text : text.substring(slash + 1);
	}

	private record Scored(Candidate candidate, double score) {
	}
}
