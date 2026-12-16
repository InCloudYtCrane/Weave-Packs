package cn.ataraxia.weavepacks.client.ui;

import cn.ataraxia.weavepacks.client.mixin.PackEntryAccessor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;

import java.util.List;

/**
 * 拖拽落点 -> 实际换位的执行逻辑。
 * <p>
 * 1.21.4 里 {@code AbstractSelectionList} 不再自己声明 {@code mouseDragged / mouseReleased}，
 * 对应的钩子搬到了 {@code AbstractScrollArea} 与 {@code AbstractContainerWidget}，
 * 所以这段逻辑从列表的 mixin 里抽出来，供两个新的 mixin 共用。
 */
public final class PackRowDrag {

	private static final int WEAVEPACKS_MAX_STEPS = 4096;

	private PackRowDrag() {
	}

	public static boolean moveTo(AbstractSelectionList<?> list, String packId, int slot) {
		List<?> children = list.children();
		int from = -1;
		for (int i = 0; i < children.size(); i++) {
			if (children.get(i) instanceof TransferableSelectionList.PackEntry entry && packId.equals(entry.getPackId())) {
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
		int steps = Math.min(Math.abs(target - from), WEAVEPACKS_MAX_STEPS);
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
			return PackOrderActions.isPinned(((PackEntryAccessor) (Object) entry).weavepacks$entry());
		}
		return false;
	}
}
