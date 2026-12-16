package cn.ataraxia.weavepacks.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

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

	public static void drawSelection(GuiGraphicsExtractor graphics, int rowLeft, int rowTop, int width, int height) {
		graphics.fill(rowLeft, rowTop, rowLeft + width, rowTop + height, SELECTION_TINT);
		graphics.fill(rowLeft, rowTop, rowLeft + 2, rowTop + height, SELECTION_BAR);
	}

	public static void drawGrip(GuiGraphicsExtractor graphics, int rowRight, int rowTop, int rowHeight,
								boolean hovered, boolean selected) {
		int color = selected ? GRIP_SELECTED : hovered ? GRIP_HOVERED : GRIP_IDLE;

		int baseX = rowRight - GRIP_INSET - 5;
		int baseY = rowTop + rowHeight / 2 - 5;

		for (int row = 0; row < 3; row++) {
			for (int column = 0; column < 2; column++) {
				int x = baseX + column * 3;
				int y = baseY + row * 4;
				graphics.fill(x, y, x + 2, y + 2, color);
			}
		}
	}

	public static void drawPlaceholder(GuiGraphicsExtractor graphics, int rowLeft, int rowTop, int width, int height) {
		int left = rowLeft + 1;
		int right = rowLeft + width - 3;
		int top = rowTop + 1;
		int bottom = rowTop + height - 1;

		graphics.fill(left, top, right, bottom, PLACEHOLDER_FILL);
		graphics.fill(left, top, right, top + 1, PLACEHOLDER_BORDER);
		graphics.fill(left, bottom - 1, right, bottom, PLACEHOLDER_BORDER);
		graphics.fill(left, top, left + 1, bottom, PLACEHOLDER_BORDER);
		graphics.fill(right - 1, top, right, bottom, PLACEHOLDER_BORDER);
	}
}
