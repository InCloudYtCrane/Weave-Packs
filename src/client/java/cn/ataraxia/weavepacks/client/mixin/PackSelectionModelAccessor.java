package cn.ataraxia.weavepacks.client.mixin;

import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(PackSelectionModel.class)
public interface PackSelectionModelAccessor {

	@Accessor("selected")
	List<Pack> weavepacks$selected();

	@Accessor("unselected")
	List<Pack> weavepacks$unselected();

	@Invoker("updateRepoSelectedList")
	void weavepacks$updateRepoSelectedList();

	@Accessor("repository")
	PackRepository weavepacks$repository();
}
