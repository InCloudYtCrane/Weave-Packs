package cn.ataraxia.weavepacks.client.mixin;

import net.minecraft.client.gui.components.Widget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(Screen.class)
public interface ScreenWidgetsAccessor {

	@Accessor("renderables")
	List<Widget> weavepacks$renderables();

	@Accessor("children")
	List<GuiEventListener> weavepacks$children();

	@Accessor("narratables")
	List<NarratableEntry> weavepacks$narratables();
}
