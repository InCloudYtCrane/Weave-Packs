package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragState;
import cn.ataraxia.weavepacks.client.ui.PackRowGraphics;
import cn.ataraxia.weavepacks.client.ui.PackSelectionState;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(AbstractSelectionList.class)
public abstract class AbstractSelectionListMixin {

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

		int rowTop;
		int rowHeight;
		rowTop = self.getRowTop(target);
		rowHeight = Math.max(1, self.getRowBottom(target) - rowTop);

		if (rowTop < self.getY() || rowTop + rowHeight > self.getBottom()) {
			return;
		}

		PackRowGraphics.drawPlaceholder(graphics, self.getRowLeft(), rowTop, self.getRowWidth(), rowHeight);
	}

	/**
	 * 1.21.11：{@code AbstractSelectionList#renderSelection(GuiGraphics, Entry, int)} 只负责画选中底色，
	 * 由这里的注入整段取消，改由 {@code PackRowGraphics.drawSelection} 自己画。
	 */
	@Inject(method = "renderSelection", at = @At("HEAD"), cancellable = true)
	private void weavepacks$hideVanillaSelection(GuiGraphics graphics, AbstractSelectionList.Entry<?> entry, int color,
												 CallbackInfo ci) {
		ci.cancel();
	}

	/**
	 * 1.21.11 删掉了 {@code PackSelectionScreen#updateFocus}，键盘/鼠标切换焦点时改由列表自己的
	 * {@code setFocused(boolean)} 通知选择状态。
	 */
	@Inject(method = "setFocused(Z)V", at = @At("HEAD"))
	private void weavepacks$onListFocused(boolean focused, CallbackInfo ci) {
		if (focused && (Object) this instanceof TransferableSelectionList list) {
			PackSelectionState.get().focusOn(list);
		}
	}

	@Unique
	private int weavepacks$rowCount() {
		return ((AbstractSelectionList<?>) (Object) this).children().size();
	}
}
