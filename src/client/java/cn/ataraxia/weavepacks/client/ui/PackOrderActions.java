package cn.ataraxia.weavepacks.client.ui;

import net.minecraft.client.gui.screens.packs.PackSelectionModel;

import java.util.ArrayList;
import java.util.List;

public final class PackOrderActions {

	private static final int MAX_STEPS = 4096;

	private PackOrderActions() {
	}

	public static boolean isPinned(PackSelectionModel.Entry entry) {
		return entry.isFixedPosition() || entry.isRequired();
	}

	public static List<PackSelectionModel.Entry> movableOnly(List<PackSelectionModel.Entry> targets) {
		List<PackSelectionModel.Entry> movable = new ArrayList<>(targets.size());
		for (PackSelectionModel.Entry entry : targets) {
			if (!isPinned(entry)) {
				movable.add(entry);
			}
		}
		return movable;
	}

	public static void moveToTop(PackSelectionModel.Entry entry) {
		if (isPinned(entry)) {
			return;
		}
		for (int i = 0; i < MAX_STEPS && entry.canMoveUp(); i++) {
			entry.moveUp();
		}
	}

	public static void moveToBottom(PackSelectionModel.Entry entry) {
		if (isPinned(entry)) {
			return;
		}
		for (int i = 0; i < MAX_STEPS && entry.canMoveDown(); i++) {
			entry.moveDown();
		}
	}

	public static void moveToTop(List<PackSelectionModel.Entry> targets) {
		for (PackSelectionModel.Entry entry : movableOnly(targets)) {
			moveToTop(entry);
		}
	}

	public static void moveToBottom(List<PackSelectionModel.Entry> targets) {
		List<PackSelectionModel.Entry> movable = movableOnly(targets);
		for (int i = movable.size() - 1; i >= 0; i--) {
			moveToBottom(movable.get(i));
		}
	}
}
