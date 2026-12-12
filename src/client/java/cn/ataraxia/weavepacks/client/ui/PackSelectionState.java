package cn.ataraxia.weavepacks.client.ui;

import net.minecraft.client.gui.screens.packs.TransferableSelectionList;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class PackSelectionState {

	private static final PackSelectionState INSTANCE = new PackSelectionState();

	public static PackSelectionState get() {
		return INSTANCE;
	}

	private final Set<String> selectedIds = new LinkedHashSet<>();
	private TransferableSelectionList focusedList;

	private String anchorId;

	private Runnable onChange = () -> {
	};

	private Runnable refreshHook = () -> {
	};

	private PackSelectionState() {
	}

	public void setOnChange(Runnable onChange) {
		this.onChange = onChange == null ? () -> {
		} : onChange;
	}

	public void setRefreshHook(Runnable refreshHook) {
		this.refreshHook = refreshHook == null ? () -> {
		} : refreshHook;
	}

	public void requestRefresh() {
		refreshHook.run();
	}

	public void reset() {
		selectedIds.clear();
		anchorId = null;
		focusedList = null;
	}

	public TransferableSelectionList focusedList() {
		return focusedList;
	}

	public void focusOn(TransferableSelectionList list) {
		if (list != focusedList) {
			selectedIds.clear();
			anchorId = null;
		}
		focusedList = list;
		onChange.run();
	}

	public void setFocusedList(TransferableSelectionList list) {
		this.focusedList = list;
		onChange.run();
	}

	public Set<String> selectedIds() {
		return selectedIds;
	}

	public boolean isSelected(String packId) {
		return packId != null && selectedIds.contains(packId);
	}

	public void selectOnly(String packId) {
		if (packId == null) {
			return;
		}
		selectedIds.clear();
		selectedIds.add(packId);
		anchorId = packId;
		onChange.run();
	}

	public void toggle(String packId) {
		if (packId == null) {
			return;
		}
		if (!selectedIds.remove(packId)) {
			selectedIds.add(packId);
		}
		anchorId = packId;
		onChange.run();
	}

	public void selectRange(List<String> orderedIds, String packId) {
		if (packId == null || orderedIds.isEmpty()) {
			return;
		}
		int anchor = anchorId == null ? -1 : orderedIds.indexOf(anchorId);
		int target = orderedIds.indexOf(packId);

		if (anchor < 0 || target < 0) {
			selectOnly(packId);
			return;
		}

		int from = Math.min(anchor, target);
		int to = Math.max(anchor, target);

		selectedIds.clear();
		selectedIds.addAll(orderedIds.subList(from, to + 1));
		onChange.run();
	}

	public void clearSelection() {
		selectedIds.clear();
		anchorId = null;
		onChange.run();
	}
}
