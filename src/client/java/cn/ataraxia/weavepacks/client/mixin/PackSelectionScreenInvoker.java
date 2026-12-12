package cn.ataraxia.weavepacks.client.mixin;

import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PackSelectionScreen.class)
public interface PackSelectionScreenInvoker {

	@Invoker("populateLists")
	void weavepacks$populateLists();

	@Invoker("repositionElements")
	void weavepacks$repositionElements();
}
