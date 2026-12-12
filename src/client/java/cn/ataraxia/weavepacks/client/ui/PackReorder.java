package cn.ataraxia.weavepacks.client.ui;

import net.minecraft.server.packs.repository.Pack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PackReorder {

	private PackReorder() {
	}

	public static void apply(List<Pack> packs, List<String> order) {
		if (packs.size() < 2 || order.isEmpty()) {
			return;
		}

		Map<String, Integer> rank = new HashMap<>(order.size() * 2);
		for (int i = 0; i < order.size(); i++) {
			rank.put(order.get(i), i);
		}

		packs.sort(Comparator.comparingInt(pack -> {
			Integer index = rank.get(pack.getId());
			return index == null ? Integer.MAX_VALUE : index;
		}));
		pinToBottom(packs);
	}

	public static void pinToBottom(List<Pack> packs) {
		if (packs.size() < 2) {
			return;
		}
		List<Pack> pinned = new ArrayList<>();
		List<Pack> movable = new ArrayList<>(packs.size());
		for (Pack pack : packs) {
			if (isPinned(pack)) {
				pinned.add(pack);
			} else {
				movable.add(pack);
			}
		}
		if (pinned.isEmpty() || movable.isEmpty()) {
			return;
		}
		packs.clear();
		packs.addAll(movable);
		packs.addAll(pinned);
	}

	public static boolean isPinned(Pack pack) {
		return pack.isFixedPosition() || pack.isRequired();
	}
}
