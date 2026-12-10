package cn.ataraxia.weavepacks.client.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TransferableSelectionList.class)
public abstract class TransferableSelectionListMixin {

	@Inject(method = "renderSelection", at = @At("HEAD"), cancellable = true)
	private void weavepacks$hideVanillaSelection(GuiGraphics graphics, int rowLeft, int rowTop,
												 int rowWidth, int rowHeight, int mouseX, CallbackInfo ci) {
		ci.cancel();
	}
}
