package cn.ataraxia.weavepacks.client.mixin;

import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractSelectionList.class)
public interface AbstractSelectionListAccessor {

	@Invoker("getRowTop")
	int weavepacks$rowTop(int index);

	@Accessor("itemHeight")
	int weavepacks$itemHeight();

	@Accessor("x0")
	int weavepacks$left();

	@Accessor("x1")
	int weavepacks$right();

	@Accessor("width")
	int weavepacks$listWidth();

	@Accessor("y0")
	int weavepacks$listTop();

	@Accessor("y1")
	int weavepacks$listBottom();
}