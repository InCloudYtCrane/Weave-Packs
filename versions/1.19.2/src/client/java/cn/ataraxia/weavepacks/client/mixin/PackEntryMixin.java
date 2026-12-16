package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragState;
import cn.ataraxia.weavepacks.client.ui.PackIds;
import cn.ataraxia.weavepacks.client.ui.PackOrderActions;
import cn.ataraxia.weavepacks.client.ui.PackSelectionState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(TransferableSelectionList.PackEntry.class)
public abstract class PackEntryMixin {

	private static final int WEAVEPACKS_ICON_SIZE = 32;

	@Unique
	private int weavepacks$rowTop;

	@Unique
	private int weavepacks$rowLeft;

	@Unique
	private int weavepacks$rowWidth;

	@Unique
	private int weavepacks$rowHeight;

	@Unique
	private int weavepacks$rowIndex;

	@Unique
	private boolean weavepacks$poseShifted;

	@Accessor("parent")
	protected abstract TransferableSelectionList weavepacks$parent();

	@Accessor("pack")
	protected abstract PackSelectionModel.Entry weavepacks$entry();

	@Unique
	private String weavepacks$packId() {
		return PackIds.id(weavepacks$entry());
	}

	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void weavepacks$beforeRowRender(PoseStack graphics, int index, int top, int left, int width, int height,
											int mouseX, int mouseY, boolean hovered, float partialTick, CallbackInfo ci) {
		weavepacks$rowTop = top;
		weavepacks$rowLeft = left;
		weavepacks$rowWidth = width;
		weavepacks$rowHeight = height;
		weavepacks$rowIndex = index;

		PackDragState drag = PackDragState.get();
		if (!drag.isDraggingOn(weavepacks$parent())) {
			return;
		}

		int from = drag.fromIndex();
		int target = drag.targetIndex();

		if (index == from) {
			ci.cancel();
			return;
		}

		int shift = weavepacks$shiftFor(index, from, target, height);
		if (shift != 0) {
			graphics.pushPose();
			graphics.translate(0.0F, shift, 0.0F);
			weavepacks$poseShifted = true;
		}
	}

	@Unique
	private static int weavepacks$shiftFor(int index, int from, int target, int height) {
		if (from < target && index > from && index <= target) {
			return -height;
		}
		if (target < from && index >= target && index < from) {
			return height;
		}
		return 0;
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void weavepacks$afterRowRender(PoseStack graphics, int index, int top, int left, int width, int height,
										   int mouseX, int mouseY, boolean hovered, float partialTick, CallbackInfo ci) {
		if (weavepacks$poseShifted) {
			graphics.popPose();
			weavepacks$poseShifted = false;
		}
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void weavepacks$onMouseClicked(double mouseX, double mouseY, int button,
										   CallbackInfoReturnable<Boolean> cir) {
		if (button != 0) {
			return;
		}

		TransferableSelectionList list = weavepacks$parent();
		boolean overIcon = weavepacks$isOverIcon(mouseX, mouseY);
		boolean modified = Screen.hasShiftDown() || Screen.hasControlDown();

		if (weavepacks$isOverGrip(mouseX, mouseY)) {
			weavepacks$applySelection(list);

			PackDragState.get().begin(list, weavepacks$packId(), weavepacks$rowIndex,
					weavepacks$rowTop, weavepacks$rowHeight, mouseY);
			cir.setReturnValue(true);
			return;
		}

		if (modified) {
			weavepacks$applySelection(list);
			cir.setReturnValue(true);
			return;
		}

		if (overIcon) {
			PackSelectionModel.Entry entry = weavepacks$entry();
			weavepacks$applySelection(list);

			if (entry.canSelect()) {
				entry.select();
			} else if (entry.canUnselect()) {
				entry.unselect();
			}

			PackSelectionState.get().requestRefresh();
			cir.setReturnValue(true);
			return;
		}

		weavepacks$applySelection(list);
	}

	@Unique
	private void weavepacks$applySelection(TransferableSelectionList list) {
		PackSelectionState state = PackSelectionState.get();
		String id = weavepacks$packId();

		state.focusOn(list);

		if (Screen.hasShiftDown()) {
			state.selectRange(weavepacks$orderedIds(list), id);
		} else if (Screen.hasControlDown()) {
			state.toggle(id);
		} else {
			state.selectOnly(id);
		}
	}

	@Unique
	private static List<String> weavepacks$orderedIds(TransferableSelectionList list) {
		List<String> ids = new ArrayList<>();
		for (TransferableSelectionList.PackEntry entry : list.children()) {
			ids.add(PackIds.of(entry));
		}
		return ids;
	}

	@Unique
	private boolean weavepacks$canDragRow() {
		if (PackOrderActions.isPinned(weavepacks$entry())) {
			return false;
		}
		return weavepacks$entry().isSelected();
	}

	@Unique
	private boolean weavepacks$isOverGrip(double mouseX, double mouseY) {
		if (weavepacks$rowWidth <= 0 || !weavepacks$canDragRow()) {
			return false;
		}
		int gripEnd = weavepacks$rowLeft + weavepacks$rowWidth - cn.ataraxia.weavepacks.client.ui.PackRowGraphics.GRIP_INSET;
		int gripStart = gripEnd - cn.ataraxia.weavepacks.client.ui.PackRowGraphics.GRIP_WIDTH;
		return mouseX >= gripStart
				&& mouseX < gripEnd
				&& mouseY >= weavepacks$rowTop
				&& mouseY < weavepacks$rowTop + weavepacks$rowHeight;
	}

	@Unique
	private boolean weavepacks$isOverIcon(double mouseX, double mouseY) {
		if (weavepacks$rowWidth <= 0) {
			return false;
		}
		return mouseX >= weavepacks$rowLeft
				&& mouseX < weavepacks$rowLeft + WEAVEPACKS_ICON_SIZE
				&& mouseY >= weavepacks$rowTop
				&& mouseY < weavepacks$rowTop + weavepacks$rowHeight;
	}
}
