package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragState;
import cn.ataraxia.weavepacks.client.ui.PackOrderActions;
import cn.ataraxia.weavepacks.client.ui.PackRowGraphics;
import cn.ataraxia.weavepacks.client.ui.PackSelectionState;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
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

	@Shadow
	public abstract String getPackId();

	@Accessor("parent")
	protected abstract TransferableSelectionList weavepacks$parent();

	@Accessor("pack")
	protected abstract PackSelectionModel.Entry weavepacks$entry();

	/**
	 * 1.21.11 的 {@code Entry#renderContent(GuiGraphics, mouseX, mouseY, hovered, partialTick)} 不再把行几何
	 * 当参数传进来，改为从 {@code Entry} 自己的 {@code getX/getY/getWidth/getHeight} 读。
	 */
	@Inject(method = "renderContent", at = @At("HEAD"), cancellable = true)
	private void weavepacks$beforeRowRender(GuiGraphics graphics, int mouseX, int mouseY, boolean hovered,
											float partialTick, CallbackInfo ci) {
		weavepacks$readRow();

		PackDragState drag = PackDragState.get();
		if (!drag.isDraggingOn(weavepacks$parent())) {
			return;
		}

		int from = drag.fromIndex();
		int target = drag.targetIndex();

		if (weavepacks$rowIndex == from) {
			ci.cancel();
			return;
		}

		int shift = weavepacks$shiftFor(weavepacks$rowIndex, from, target, weavepacks$rowHeight);
		if (shift != 0) {
			graphics.pose().pushMatrix();
			graphics.pose().translate(0.0F, shift);
			weavepacks$poseShifted = true;
		}
	}

	@Unique
	private void weavepacks$readRow() {
		TransferableSelectionList.Entry self = (TransferableSelectionList.Entry) (Object) this;
		List<?> children = weavepacks$parent().children();
		weavepacks$rowIndex = children.indexOf(self);
		weavepacks$rowLeft = self.getX();
		weavepacks$rowTop = self.getY();
		weavepacks$rowWidth = self.getWidth();
		weavepacks$rowHeight = self.getHeight();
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

	@WrapOperation(
			method = "renderContent",
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/ResourceLocation;IIII)V"))
	private void weavepacks$hideMoveArrows(GuiGraphics graphics,
										   RenderPipeline pipeline,
										   ResourceLocation sprite,
										   int x, int y, int width, int height,
										   Operation<Void> original) {
		if (sprite == PackListSpritesAccessor.weavepacks$moveUp()
				|| sprite == PackListSpritesAccessor.weavepacks$moveUpHighlighted()
				|| sprite == PackListSpritesAccessor.weavepacks$moveDown()
				|| sprite == PackListSpritesAccessor.weavepacks$moveDownHighlighted()) {
			return;
		}
		original.call(graphics, pipeline, sprite, x, y, width, height);
	}

	@Inject(method = "renderContent", at = @At("TAIL"))
	private void weavepacks$drawHandle(GuiGraphics graphics, int mouseX, int mouseY, boolean hovered,
									   float partialTick, CallbackInfo ci) {
		PackSelectionState state = PackSelectionState.get();
		boolean selected = state.isSelected(this.getPackId());

		if (selected) {
			PackRowGraphics.drawSelection(graphics, weavepacks$rowLeft, weavepacks$rowTop,
					weavepacks$rowWidth, weavepacks$rowHeight);
		}

		if (weavepacks$canDragRow()) {
			PackRowGraphics.drawGrip(graphics, weavepacks$rowLeft + weavepacks$rowWidth, weavepacks$rowTop,
					weavepacks$rowHeight, hovered, selected);
		}

		if (weavepacks$poseShifted) {
			graphics.pose().popMatrix();
			weavepacks$poseShifted = false;
		}
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void weavepacks$onMouseClicked(MouseButtonEvent event, boolean doubled,
										   CallbackInfoReturnable<Boolean> cir) {
		if (event.button() != 0) {
			return;
		}

		double mouseX = event.x();
		double mouseY = event.y();

		TransferableSelectionList list = weavepacks$parent();
		boolean overIcon = weavepacks$isOverIcon(mouseX, mouseY);
		boolean modified = Minecraft.getInstance().hasShiftDown() || Minecraft.getInstance().hasControlDown();

		if (weavepacks$isOverGrip(mouseX, mouseY)) {
			weavepacks$applySelection(list);

			PackDragState.get().begin(list, this.getPackId(), weavepacks$rowIndex,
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
		String id = this.getPackId();

		state.focusOn(list);

		if (Minecraft.getInstance().hasShiftDown()) {
			state.selectRange(weavepacks$orderedIds(list), id);
		} else if (Minecraft.getInstance().hasControlDown()) {
			state.toggle(id);
		} else {
			state.selectOnly(id);
		}
	}

	@Unique
	private static List<String> weavepacks$orderedIds(TransferableSelectionList list) {
		List<String> ids = new ArrayList<>();
		for (TransferableSelectionList.Entry entry : list.children()) {
			if (entry instanceof TransferableSelectionList.PackEntry pack) {
				ids.add(pack.getPackId());
			}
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
		int gripEnd = weavepacks$rowLeft + weavepacks$rowWidth - PackRowGraphics.GRIP_INSET;
		int gripStart = gripEnd - PackRowGraphics.GRIP_WIDTH;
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
