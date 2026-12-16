package cn.ataraxia.weavepacks.client.ui;

import cn.ataraxia.weavepacks.client.mixin.PackEntryAccessor;
import cn.ataraxia.weavepacks.client.mixin.PackEntryBaseAccessor;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;

/** 1.19.2 has no id on PackSelectionModel.Entry; read it from the wrapped Pack. */
public final class PackIds {

	private PackIds() {
	}

	public static String id(PackSelectionModel.Entry entry) {
		return ((PackEntryBaseAccessor) (Object) entry).weavepacks$pack().getId();
	}

	public static String of(TransferableSelectionList.PackEntry entry) {
		return id(((PackEntryAccessor) (Object) entry).weavepacks$entry());
	}
}
