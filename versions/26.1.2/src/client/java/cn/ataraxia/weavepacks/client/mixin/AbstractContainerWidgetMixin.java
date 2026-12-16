package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragHandler;
import net.minecraft.client.gui.components.AbstractContainerWidget;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 26.2 把 mouseDragged / mouseReleased 收敛到了 AbstractContainerWidget，
 * AbstractSelectionList 自己不再声明这两个方法，注入点只能挂到父类上。
 */
@Mixin(AbstractContainerWidget.class)
public abstract class AbstractContainerWidgetMixin {

	@Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
	private void weavepacks$onDrag(MouseButtonEvent event, double dragX, double dragY,
								   CallbackInfoReturnable<Boolean> cir) {
		Object self = this;
		if (!(self instanceof AbstractSelectionList<?> list)) {
			return;
		}
		if (PackDragHandler.update(list, event.y())) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
	private void weavepacks$onRelease(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
		Object self = this;
		if (!(self instanceof AbstractSelectionList<?> list)) {
			return;
		}
		if (PackDragHandler.release(list)) {
			cir.setReturnValue(true);
		}
	}
}
