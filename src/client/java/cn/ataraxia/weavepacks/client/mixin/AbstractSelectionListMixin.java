package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragState;
import cn.ataraxia.weavepacks.client.ui.PackRowGraphics;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSelectionList;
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
		AbstractSelectionListAccessor geometry = (AbstractSelectionListAccessor) this;

		int rowTop = geometry.weavepacks$rowTop(target);
		int rowHeight = geometry.weavepacks$itemHeight();

		if (rowTop < self.getY() || rowTop + rowHeight > self.getBottom()) {
			return;
		}

		PackRowGraphics.drawPlaceholder(graphics, self.getRowLeft(), rowTop, self.getRowWidth(), rowHeight);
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
