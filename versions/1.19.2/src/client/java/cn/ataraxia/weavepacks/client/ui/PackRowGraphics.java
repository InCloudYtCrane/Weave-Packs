package cn.ataraxia.weavepacks.client.ui;

import com.mojang.blaze3d.vertex.PoseStack;

public final class PackRowGraphics {

	public static final int GRIP_WIDTH = 14;

	public static final int GRIP_INSET = 8;

	private static final int GRIP_IDLE = 0x50FFFFFF;
	private static final int GRIP_HOVERED = 0xC0FFFFFF;
	private static final int GRIP_SELECTED = 0xFFFFD166;

	private static final int SELECTION_TINT = 0x2E7FB3FF;
	private static final int SELECTION_BAR = 0xFF7FB3FF;

	private static final int PLACEHOLDER_FILL = 0x66FFFFFF;
	private static final int PLACEHOLDER_BORDER = 0xD0FFFFFF;

	private PackRowGraphics() {
	}

	public static void drawSelection(PoseStack graphics, int rowLeft, int rowTop, int width, int height) {
		GuiCompat.fill(graphics, rowLeft, rowTop, rowLeft + width, rowTop + height, SELECTION_TINT);
		GuiCompat.fill(graphics, rowLeft, rowTop, rowLeft + 2, rowTop + height, SELECTION_BAR);
	}

	public static void drawGrip(PoseStack graphics, int rowRight, int rowTop, int rowHeight,
								boolean hovered, boolean selected) {
		int color = selected ? GRIP_SELECTED : hovered ? GRIP_HOVERED : GRIP_IDLE;

		int baseX = rowRight - GRIP_INSET - 5;
		int baseY = rowTop + rowHeight / 2 - 5;

		for (int row = 0; row < 3; row++) {
			for (int column = 0; column < 2; column++) {
				int x = baseX + column * 3;
				int y = baseY + row * 4;
				GuiCompat.fill(graphics, x, y, x + 2, y + 2, color);
			}
		}
	}

	public static void drawPlaceholder(PoseStack graphics, int rowLeft, int rowTop, int width, int height) {
		int left = rowLeft + 1;
		int right = rowLeft + width - 3;
		int top = rowTop + 1;
		int bottom = rowTop + height - 1;

		GuiCompat.fill(graphics, left, top, right, bottom, PLACEHOLDER_FILL);
		GuiCompat.fill(graphics, left, top, right, top + 1, PLACEHOLDER_BORDER);
		GuiCompat.fill(graphics, left, bottom - 1, right, bottom, PLACEHOLDER_BORDER);
		GuiCompat.fill(graphics, left, top, left + 1, bottom, PLACEHOLDER_BORDER);
		GuiCompat.fill(graphics, right - 1, top, right, bottom, PLACEHOLDER_BORDER);
	}
}
