package cn.ataraxia.weavepacks.client.ui;

import cn.ataraxia.weavepacks.client.mixin.PackEntryAccessor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;

import java.util.List;

/**
 * 拖拽落点 → 真正的移动动作。从 mixin 里拆出来，mixin 只留一个转发。
 */
public final class PackDragHandler {

	private static final int MAX_STEPS = 4096;

	private PackDragHandler() {
	}

	/**
	 * 落点指示线画在哪一行。26.2 的列表首行是标题行，拖到最上面时要跳过它，
	 * 否则指示线会压在最上面那一行的「可用 / 已选择」标题上。
	 */
	public static int displayRow(AbstractSelectionList<?> list, int slot) {
		List<?> children = list.children();
		if (children.isEmpty()) {
			return -1;
		}

		int target = Math.max(0, Math.min(children.size() - 1, slot));
		while (target < children.size() - 1 && !isPackRow(children.get(target))) {
			target++;
		}
		while (target > 0 && !isPackRow(children.get(target))) {
			target--;
		}
		return isPackRow(children.get(target)) ? target : -1;
	}

	private static boolean isPackRow(Object row) {
		return row instanceof TransferableSelectionList.PackEntry;
	}

	public static boolean update(AbstractSelectionList<?> list, double mouseY) {
		PackDragState drag = PackDragState.get();
		if (!drag.isPendingOn(list)) {
			return false;
		}
		return drag.update(mouseY, list.children().size(), list.getY(), list.getBottom());
	}

	public static boolean release(AbstractSelectionList<?> list) {
		PackDragState drag = PackDragState.get();
		if (!drag.isPendingOn(list)) {
			return false;
		}

		String packId = drag.packId();
		int slot = drag.finish();
		if (slot < 0) {
			return false;
		}
		return moveTo(list, packId, slot);
	}

	private static boolean moveTo(AbstractSelectionList<?> list, String packId, int slot) {
		List<?> children = list.children();
		int from = -1;
		for (int i = 0; i < children.size(); i++) {
			if (children.get(i) instanceof TransferableSelectionList.PackEntry entry
					&& packId.equals(entry.getPackId())) {
				from = i;
				break;
			}
		}
		if (from < 0) {
			return false;
		}

		int target = slot > from ? slot - 1 : slot;
		target = clampTarget(children, from, target);
		if (target == from) {
			return false;
		}

		Object row = children.get(from);
		PackSelectionModel.Entry source = ((PackEntryAccessor) row).weavepacks$entry();
		int steps = Math.min(Math.abs(target - from), MAX_STEPS);
		boolean down = target > from;

		for (int i = 0; i < steps; i++) {
			if (down) {
				if (!source.canMoveDown()) {
					break;
				}
				source.moveDown();
			} else {
				if (!source.canMoveUp()) {
					break;
				}
				source.moveUp();
			}
		}

		PackSelectionState.get().requestRefresh();
		return true;
	}

	private static int clampTarget(List<?> children, int from, int target) {
		if (target > from) {
			for (int i = from + 1; i <= target && i < children.size(); i++) {
				if (isPinnedRow(children.get(i))) {
					return i - 1;
				}
			}
		} else if (target < from) {
			for (int i = from - 1; i >= target && i >= 0; i--) {
				if (isPinnedRow(children.get(i))) {
					return i + 1;
				}
			}
		}
		return target;
	}

	private static boolean isPinnedRow(Object row) {
		if (row instanceof TransferableSelectionList.PackEntry entry) {
			return PackOrderActions.isPinned(((PackEntryAccessor) entry).weavepacks$entry());
		}
		return false;
	}
}
