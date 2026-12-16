package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragState;
import cn.ataraxia.weavepacks.client.ui.PackIds;
import cn.ataraxia.weavepacks.client.ui.PackOrderActions;
import cn.ataraxia.weavepacks.client.ui.PackRowGraphics;
import cn.ataraxia.weavepacks.client.ui.PackSelectionState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(AbstractSelectionList.class)
public abstract class AbstractSelectionListMixin {

	@Unique
	private static final int WEAVEPACKS_MAX_STEPS = 4096;

	@Inject(method = "render", at = @At("TAIL"))
	private void weavepacks$drawOverlay(PoseStack graphics, int mouseX, int mouseY, float partialTick,
										CallbackInfo ci) {
		if (!(((Object) this) instanceof TransferableSelectionList list)) {
			return;
		}

		AbstractSelectionList<?> self = (AbstractSelectionList<?>) (Object) this;
		AbstractSelectionListAccessor geometry = (AbstractSelectionListAccessor) this;

		List<?> children = self.children();
		int rowLeft = self.getRowLeft();
		int rowWidth = self.getRowWidth();
		int rowHeight = geometry.weavepacks$itemHeight() - 4;
		int top = geometry.weavepacks$listTop();
		int bottom = geometry.weavepacks$listBottom();

		PackSelectionState state = PackSelectionState.get();
		for (int i = 0; i < children.size(); i++) {
			int rowTop = geometry.weavepacks$rowTop(i);
			if (rowTop + rowHeight < top || rowTop > bottom) {
				continue;
			}
			Object row = children.get(i);
			if (!(row instanceof TransferableSelectionList.PackEntry entry)) {
				continue;
			}
			String packId = PackIds.of(entry);
			if (!state.isSelected(packId)) {
				continue;
			}

			PackRowGraphics.drawSelection(graphics, rowLeft, rowTop, rowWidth, rowHeight);

			boolean movable = !PackOrderActions.isPinned(
					((PackEntryAccessor) (Object) entry).weavepacks$entry());
			if (!movable) {
				continue;
			}
			int gripEnd = rowLeft + rowWidth - PackRowGraphics.GRIP_INSET;
			int gripStart = gripEnd - PackRowGraphics.GRIP_WIDTH;
			boolean hovered = mouseX >= gripStart && mouseX < gripEnd
					&& mouseY >= rowTop && mouseY < rowTop + rowHeight;
			PackRowGraphics.drawGrip(graphics, rowLeft + rowWidth, rowTop, rowHeight, hovered, true);
		}

		weavepacks$drawDropSlot(graphics, list);
	}

	@Unique
	private void weavepacks$drawDropSlot(PoseStack graphics, TransferableSelectionList list) {
		PackDragState drag = PackDragState.get();
		if (!drag.isDraggingOn(list)) {
			return;
		}

		int count = list.children().size();
		if (count == 0) {
			return;
		}
		int target = Math.max(0, Math.min(count - 1, drag.targetIndex()));

		AbstractSelectionListAccessor geometry = (AbstractSelectionListAccessor) (Object) this;

		int rowTop = geometry.weavepacks$rowTop(target);
		int rowHeight = geometry.weavepacks$itemHeight();

		if (rowTop < geometry.weavepacks$listTop() || rowTop + rowHeight > geometry.weavepacks$listBottom()) {
			return;
		}

		PackRowGraphics.drawPlaceholder(graphics, list.getRowLeft(), rowTop, list.getRowWidth(), rowHeight);
	}

	@Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
	private void weavepacks$onDrag(double mouseX, double mouseY, int button, double dragX, double dragY,
								   CallbackInfoReturnable<Boolean> cir) {
		PackDragState drag = PackDragState.get();
		if (!drag.isPendingOn(this)) {
			return;
		}
		if (drag.update(mouseY, weavepacks$rowCount(),
				((AbstractSelectionListAccessor) this).weavepacks$listTop(),
				((AbstractSelectionListAccessor) this).weavepacks$listBottom())) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
	private void weavepacks$onRelease(double mouseX, double mouseY, int button,
									  CallbackInfoReturnable<Boolean> cir) {
		PackDragState drag = PackDragState.get();
		if (!drag.isPendingOn(this)) {
			return;
		}
		String packId = drag.packId();
		int slot = drag.finish();
		if (slot < 0) {

			return;
		}
		if (weavepacks$moveTo(packId, slot)) {
			cir.setReturnValue(true);
		}
	}

	@Unique
	private boolean weavepacks$moveTo(String packId, int slot) {
		List<?> children = weavepacks$children();
		int from = -1;
		for (int i = 0; i < children.size(); i++) {
			if (children.get(i) instanceof TransferableSelectionList.PackEntry entry && packId.equals(PackIds.of(entry))) {
				from = i;
				break;
			}
		}
		if (from < 0) {
			return false;
		}

		int target = slot > from ? slot - 1 : slot;
		target = weavepacks$clampTarget(children, from, target);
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

	@Unique
	private int weavepacks$clampTarget(List<?> children, int from, int target) {
		if (target > from) {
			for (int i = from + 1; i <= target && i < children.size(); i++) {
				if (weavepacks$isPinnedRow(children.get(i))) {
					return i - 1;
				}
			}
		} else if (target < from) {
			for (int i = from - 1; i >= target && i >= 0; i--) {
				if (weavepacks$isPinnedRow(children.get(i))) {
					return i + 1;
				}
			}
		}
		return target;
	}

	@Unique
	private static boolean weavepacks$isPinnedRow(Object row) {
		if (row instanceof TransferableSelectionList.PackEntry entry) {
			return PackOrderActions.isPinned(((PackEntryAccessor) (Object) entry).weavepacks$entry());
		}
		return false;
	}

	@Unique
	private List<?> weavepacks$children() {
		return ((AbstractSelectionList<?>) (Object) this).children();
	}

	@Unique
	private int weavepacks$rowCount() {
		return weavepacks$children().size();
	}

}