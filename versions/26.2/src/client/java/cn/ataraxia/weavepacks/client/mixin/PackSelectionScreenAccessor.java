package cn.ataraxia.weavepacks.client.mixin;

import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PackSelectionScreen.class)
public interface PackSelectionScreenAccessor {

	@Accessor("model")
	PackSelectionModel weavepacks$screenModel();

	@Accessor("availablePackList")
	TransferableSelectionList weavepacks$screenAvailableList();

	@Accessor("selectedPackList")
	TransferableSelectionList weavepacks$screenSelectedList();

	@Accessor("layout")
	HeaderAndFooterLayout weavepacks$screenLayout();
}
