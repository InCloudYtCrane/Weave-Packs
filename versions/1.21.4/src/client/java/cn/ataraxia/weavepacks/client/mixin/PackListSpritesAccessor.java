package cn.ataraxia.weavepacks.client.mixin;

import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TransferableSelectionList.class)
public interface PackListSpritesAccessor {

	@Accessor("MOVE_UP_SPRITE")
	static ResourceLocation weavepacks$moveUp() {
		throw new AssertionError("mixin");
	}

	@Accessor("MOVE_UP_HIGHLIGHTED_SPRITE")
	static ResourceLocation weavepacks$moveUpHighlighted() {
		throw new AssertionError("mixin");
	}

	@Accessor("MOVE_DOWN_SPRITE")
	static ResourceLocation weavepacks$moveDown() {
		throw new AssertionError("mixin");
	}

	@Accessor("MOVE_DOWN_HIGHLIGHTED_SPRITE")
	static ResourceLocation weavepacks$moveDownHighlighted() {
		throw new AssertionError("mixin");
	}
}
