package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragHandler;
import cn.ataraxia.weavepacks.client.ui.PackDragState;
import cn.ataraxia.weavepacks.client.ui.PackRowGraphics;
import cn.ataraxia.weavepacks.client.ui.PackSelectionState;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.2 的列表改成「先收集渲染状态、再统一提交」，行不再一帧画两遍，
 * 所以选中底色 / 拖拽手柄画在行尾是安全的。
 */
@Mixin(AbstractSelectionList.class)
public abstract class AbstractSelectionListMixin {

	@Inject(method = "extractWidgetRenderState", at = @At("TAIL"))
	private void weavepacks$drawDropSlot(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a,
										 CallbackInfo ci) {
		PackDragState drag = PackDragState.get();
		if (!drag.isDraggingOn(this)) {
			return;
		}

		AbstractSelectionList<?> self = (AbstractSelectionList<?>) (Object) this;
		// 26.2 的列表首行是标题行（PackSelectionScreen 把「可用 / 已选择」做成了真正的条目），
		// 落点要落在包行上，别压到标题行。
		int target = PackDragHandler.displayRow(self, drag.targetIndex());
		if (target < 0) {
			return;
		}

		int rowTop = self.getRowTop(target);
		int rowHeight = ((AbstractSelectionListAccessor) this).weavepacks$entryHeight();

		if (rowTop < self.getY() || rowTop + rowHeight > self.getBottom()) {
			return;
		}

		PackRowGraphics.drawPlaceholder(graphics, self.getRowLeft(), rowTop, self.getRowWidth(), rowHeight);
	}

	/**
	 * 原版单选高亮在 extractSelection 里用两次 fill 画出来；包列表整片压掉，改由行尾自绘多选底色。
	 * （extractSelection 的参数类型 Entry 是 protected，这里从 fill 调用点下手。）
	 */
	@WrapOperation(method = "extractSelection", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"))
	private void weavepacks$skipVanillaSelectionFill(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1,
													 int color, Operation<Void> original) {
		if ((Object) this instanceof TransferableSelectionList) {
			return;
		}
		original.call(graphics, x0, y0, x1, y1, color);
	}

	/** 26.2 删掉了 PackSelectionScreen#updateFocus，列表焦点改在这里跟踪。 */
	@Inject(method = "setFocused", at = @At("TAIL"))
	private void weavepacks$trackListFocus(GuiEventListener focused, CallbackInfo ci) {
		if ((Object) this instanceof TransferableSelectionList list) {
			PackSelectionState.get().focusOn(list);
		}
	}
}
