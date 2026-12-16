package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.ui.PackDragState;
import cn.ataraxia.weavepacks.client.ui.PackSelectionState;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.stream.Stream;

/**
 * 26.2 给资源包 / 数据包页面加了搜索框：每敲一个字都会走
 * PackSelectionScreen#updateFilteredEntries → TransferableSelectionList#updateList，
 * 把行整批重建。重建后旧的拖拽落点索引全部失效，这里统一收尾，
 * 顺便让工具栏按「过滤后还看得见的那些包」刷新一次可用状态。
 */
@Mixin(TransferableSelectionList.class)
public abstract class TransferableSelectionListMixin {

	@Inject(method = "updateList", at = @At("TAIL"))
	private void weavepacks$onListRebuilt(Stream<PackSelectionModel.Entry> entries,
										  PackSelectionModel.EntryBase transferredEntry,
										  CallbackInfo ci) {
		PackDragState.get().reset();

		TransferableSelectionList self = (TransferableSelectionList) (Object) this;
		PackSelectionState state = PackSelectionState.get();
		if (state.focusedList() == self) {
			state.requestRefresh();
		}
	}
}
