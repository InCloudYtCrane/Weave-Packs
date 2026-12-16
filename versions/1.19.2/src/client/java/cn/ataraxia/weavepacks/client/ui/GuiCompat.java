package cn.ataraxia.weavepacks.client.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.network.chat.Component;

/** 1.19.2 drawing helper: this version draws through GuiComponent + PoseStack. */
public final class GuiCompat {

	private GuiCompat() {
	}

	public static void fill(PoseStack pose, int x1, int y1, int x2, int y2, int color) {
		GuiComponent.fill(pose, x1, y1, x2, y2, color);
	}

	public static void drawString(PoseStack pose, Font font, String text, int x, int y, int color, boolean shadow) {
		if (shadow) {
			GuiComponent.drawString(pose, font, text, x, y, color);
		} else {
			font.draw(pose, text, (float) x, (float) y, color);
		}
	}

	public static void drawString(PoseStack pose, Font font, Component text, int x, int y, int color, boolean shadow) {
		if (shadow) {
			GuiComponent.drawString(pose, font, text, x, y, color);
		} else {
			font.draw(pose, text, (float) x, (float) y, color);
		}
	}

	public static void drawCenteredString(PoseStack pose, Font font, String text, int x, int y, int color) {
		GuiComponent.drawCenteredString(pose, font, text, x, y, color);
	}

	public static void drawCenteredString(PoseStack pose, Font font, Component text, int x, int y, int color) {
		GuiComponent.drawCenteredString(pose, font, text, x, y, color);
	}

	public static void enableScissor(int x1, int y1, int x2, int y2) {
		GuiComponent.enableScissor(x1, y1, x2, y2);
	}

	public static void disableScissor() {
		GuiComponent.disableScissor();
	}
}
