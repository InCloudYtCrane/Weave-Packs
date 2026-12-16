package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragState;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.21.4：{@code mouseDragged} 由 {@code AbstractScrollArea} 提供（列表本身不再声明）。
 */
@Mixin(AbstractScrollArea.class)
public abstract class AbstractScrollAreaMixin {

	@Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
	private void weavepacks$onDrag(double mouseX, double mouseY, int button, double dragX, double dragY,
								   CallbackInfoReturnable<Boolean> cir) {
		PackDragState drag = PackDragState.get();
		if (!drag.isPendingOn(this)) {
			return;
		}
		ContainerEventHandler container = (ContainerEventHandler) (Object) this;
		AbstractScrollArea self = (AbstractScrollArea) (Object) this;
		if (drag.update(mouseY, container.children().size(), self.getY(), self.getBottom())) {
			cir.setReturnValue(true);
		}
	}
}
