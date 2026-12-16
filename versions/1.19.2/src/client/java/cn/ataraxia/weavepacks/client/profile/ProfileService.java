package cn.ataraxia.weavepacks.client.profile;

import cn.ataraxia.weavepacks.client.mixin.PackSelectionModelAccessor;
import cn.ataraxia.weavepacks.client.ui.PackIds;
import cn.ataraxia.weavepacks.client.ui.PackReorder;
import cn.ataraxia.weavepacks.core.profile.PackMatcher;
import cn.ataraxia.weavepacks.core.profile.PackRef;
import cn.ataraxia.weavepacks.core.profile.Profile;
import cn.ataraxia.weavepacks.core.profile.ProfileStore;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.server.packs.repository.Pack;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ProfileService {

	private static ProfileService instance;

	private final ProfileStore store;
	private final PackKeys keys;

	public static ProfileService get() {
		if (instance == null) {
			instance = new ProfileService();
		}
		return instance;
	}

	private ProfileService() {
		Path profiles = FabricLoader.getInstance().getConfigDir().resolve("weavepacks").resolve("profiles");
		Path packs = Minecraft.getInstance().gameDirectory.toPath().resolve("resourcepacks");
		this.store = new ProfileStore(profiles);
		this.keys = new PackKeys(packs);
	}

	public ProfileStore store() {
		return store;
	}

	public CaptureResult capture(String name, PackSelectionModel model) {
		List<String> problems = new ArrayList<>();
		List<PackRef> enabled = new ArrayList<>();
		List<PackRef> disabled = new ArrayList<>();

		collect(model.getSelected().toList(), enabled, problems);
		collect(model.getUnselected().toList(), disabled, problems);

		return new CaptureResult(Profile.create(name, enabled, disabled), List.copyOf(problems));
	}

	private void collect(List<PackSelectionModel.Entry> entries, List<PackRef> into, List<String> problems) {
		Set<String> seen = new HashSet<>();
		for (PackSelectionModel.Entry entry : entries) {
			String displayName = entry.getTitle().getString();
			try {
				PackRef ref = keys.refFor(PackIds.id(entry), displayName);
				if (!seen.add(ref.packKey())) {

					problems.add(displayName + "：与另一个资源包内容完全相同，只记录一次");
					continue;
				}
				into.add(ref);
			} catch (IOException e) {
				problems.add(displayName + "：" + e.getMessage());
			}
		}
	}

	public ApplyResult apply(PackSelectionModel model, Profile profile) {
		Resolution resolution = resolve(model, profile);
		Map<String, PackSelectionModel.Entry> byKey = resolution.byKey();
		Map<String, String> localKeyByWanted = resolution.localKeyByWanted();

		for (PackRef ref : profile.enabled()) {
			PackSelectionModel.Entry entry = byKey.get(local(ref, localKeyByWanted));
			if (entry != null && entry.canSelect()) {
				entry.select();
			}
		}
		for (PackRef ref : profile.disabled()) {
			PackSelectionModel.Entry entry = byKey.get(local(ref, localKeyByWanted));
			if (entry != null && entry.canUnselect()) {
				entry.unselect();
			}
		}

		PackSelectionModelAccessor accessor = (PackSelectionModelAccessor) (Object) model;
		reorder(accessor.weavepacks$selected(), profile.enabled(), localKeyByWanted);
		reorder(accessor.weavepacks$unselected(), profile.disabled(), localKeyByWanted);
		accessor.weavepacks$updateRepoSelectedList();

		return new ApplyResult(resolution.result().matches().size(), resolution.fuzzy(),
				resolution.result().missing(), resolution.result().ambiguities());
	}

	public ApplyResult preview(PackSelectionModel model, Profile profile) {
		Resolution resolution = resolve(model, profile);
		return new ApplyResult(resolution.result().matches().size(), resolution.fuzzy(),
				resolution.result().missing(), resolution.result().ambiguities());
	}

	private Resolution resolve(PackSelectionModel model, Profile profile) {
		Map<String, PackSelectionModel.Entry> byKey = new HashMap<>();
		List<PackMatcher.Candidate> candidates = new ArrayList<>();

		collect(model.getSelected().toList(), byKey, candidates);
		collect(model.getUnselected().toList(), byKey, candidates);

		List<PackRef> wanted = new ArrayList<>(profile.enabled());
		wanted.addAll(profile.disabled());

		PackMatcher.Result matched = PackMatcher.match(wanted, candidates, keys::shapeFor);

		Map<String, String> localKeyByWanted = new HashMap<>();
		List<PackMatcher.Match> fuzzy = new ArrayList<>();
		for (PackMatcher.Match match : matched.matches()) {
			localKeyByWanted.put(match.wanted().packKey(), match.candidate().packKey());
			if (match.tier() != PackMatcher.Tier.EXACT) {
				fuzzy.add(match);
			}
		}
		return new Resolution(matched, byKey, localKeyByWanted, List.copyOf(fuzzy));
	}

	private record Resolution(PackMatcher.Result result, Map<String, PackSelectionModel.Entry> byKey,
			Map<String, String> localKeyByWanted, List<PackMatcher.Match> fuzzy) {
	}

	private void collect(List<PackSelectionModel.Entry> entries, Map<String, PackSelectionModel.Entry> byKey,
			List<PackMatcher.Candidate> candidates) {
		for (PackSelectionModel.Entry entry : entries) {
			String key = keyOf(PackIds.id(entry));
			if (key.isEmpty() || byKey.containsKey(key)) {
				continue;
			}
			byKey.put(key, entry);
			String id = PackIds.id(entry);
			String filename = id.startsWith("file/") ? id.substring("file/".length()) : null;
			candidates.add(new PackMatcher.Candidate(key, filename, entry.getTitle().getString()));
		}
	}

	private static String local(PackRef ref, Map<String, String> localKeyByWanted) {
		return localKeyByWanted.getOrDefault(ref.packKey(), ref.packKey());
	}

	private void reorder(List<Pack> packs, List<PackRef> target, Map<String, String> localKeyByWanted) {
		Map<String, Integer> order = new HashMap<>();
		for (int i = 0; i < target.size(); i++) {
			order.put(local(target.get(i), localKeyByWanted), i);
		}

		List<Pack> sorted = new ArrayList<>(packs);

		sorted.sort(Comparator.comparingInt(pack -> order.getOrDefault(keyOf(pack.getId()), Integer.MAX_VALUE)));

		PackReorder.pinToBottom(sorted);

		packs.clear();
		packs.addAll(sorted);
	}

	public record ApplyResult(int matched, List<PackMatcher.Match> fuzzy, List<PackRef> missing,
			List<PackMatcher.Ambiguity> ambiguities) {

		public boolean isClean() {
			return missing.isEmpty() && ambiguities.isEmpty();
		}
	}

	private String keyOf(String packId) {
		try {
			return keys.keyFor(packId);
		} catch (IOException e) {
			return "";
		}
	}

	public record CaptureResult(Profile profile, List<String> problems) {
	}

	public String shapeOf(String id) {
		return keys.shapeFor(id);
	}
}
