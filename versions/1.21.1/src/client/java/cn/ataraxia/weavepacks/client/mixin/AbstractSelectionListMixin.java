package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragState;
import cn.ataraxia.weavepacks.client.ui.PackOrderActions;
import cn.ataraxia.weavepacks.client.ui.PackRowGraphics;
import cn.ataraxia.weavepacks.client.ui.PackSelectionState;
import net.minecraft.client.gui.GuiGraphics;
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

	@Inject(method = "renderWidget", at = @At("TAIL"))
	private void weavepacks$drawDropSlot(GuiGraphics graphics, int mouseX, int mouseY, float partialTick,
										 CallbackInfo ci) {
		PackDragState drag = PackDragState.get();
		if (!drag.isDraggingOn(this)) {
			return;
		}

		int count = weavepacks$rowCount();
		if (count == 0) {
			return;
		}
		int target = Math.max(0, Math.min(count - 1, drag.targetIndex()));

		AbstractSelectionList<?> self = (AbstractSelectionList<?>) (Object) this;
		AbstractSelectionListAccessor geometry = (AbstractSelectionListAccessor) this;

		int rowTop = geometry.weavepacks$rowTop(target);
		int rowHeight = geometry.weavepacks$itemHeight();

		if (rowTop < self.getY() || rowTop + rowHeight > self.getBottom()) {
			return;
		}

		PackRowGraphics.drawPlaceholder(graphics, self.getRowLeft(), rowTop, self.getRowWidth(), rowHeight);
	}

	@Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
	private void weavepacks$onDrag(double mouseX, double mouseY, int button, double dragX, double dragY,
								   CallbackInfoReturnable<Boolean> cir) {
		PackDragState drag = PackDragState.get();
		if (!drag.isPendingOn(this)) {
			return;
		}
		if (drag.update(mouseY, weavepacks$rowCount(), weavepacks$top(), weavepacks$bottom())) {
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
			if (children.get(i) instanceof TransferableSelectionList.PackEntry entry && packId.equals(entry.getPackId())) {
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

	@Unique
	private int weavepacks$top() {
		return ((AbstractSelectionList<?>) (Object) this).getY();
	}

	@Unique
	private int weavepacks$bottom() {
		return ((AbstractSelectionList<?>) (Object) this).getBottom();
	}
}
