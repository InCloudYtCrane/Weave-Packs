package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragState;
import cn.ataraxia.weavepacks.client.ui.PackRowDrag;
import net.minecraft.client.gui.components.AbstractContainerWidget;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.21.11：{@code mouseReleased} 由 {@code AbstractContainerWidget} 提供，参数是 {@code MouseButtonEvent}。
 */
@Mixin(AbstractContainerWidget.class)
public abstract class AbstractContainerWidgetMixin {

	@Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
	private void weavepacks$onRelease(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
		PackDragState drag = PackDragState.get();
		if (!drag.isPendingOn(this)) {
			return;
		}
		String packId = drag.packId();
		int slot = drag.finish();
		if (slot < 0) {
			return;
		}
		if (PackRowDrag.moveTo((AbstractSelectionList<?>) (Object) this, packId, slot)) {
			cir.setReturnValue(true);
		}
	}
}
