package cn.ataraxia.weavepacks.client.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

public final class PackIconButton extends AbstractWidget {

	private static final int ICON_WIDTH = 11;
	private static final int ICON_HEIGHT = 9;

	private static final int BACKGROUND = 0x80101418;
	private static final int BACKGROUND_HOVERED = 0xB01E3A52;
	private static final int BORDER = 0x60FFFFFF;
	private static final int BORDER_HOVERED = 0xC0FFFFFF;
	private static final int ICON_ACTIVE = 0xFFE8E8E8;
	private static final int ICON_DISABLED = 0xFF4A4A4A;

	private static final String[] GLYPH_TOP = {
			"###########",
			".....#.....",
			"....###....",
			"...#####...",
			"..#######..",
			".....#.....",
			".....#.....",
			".....#.....",
			".....#.....",
	};

	private static final String[] GLYPH_BOTTOM = {
			".....#.....",
			".....#.....",
			".....#.....",
			".....#.....",
			"..#######..",
			"...#####...",
			"....###....",
			".....#.....",
			"###########",
	};

	private static final String[] GLYPH_ENABLE = {
			"...........",
			"...........",
			"........#..",
			".......##..",
			"#.....##...",
			"##...##....",
			".##.##.....",
			"..###......",
			"...#.......",
	};

	private static final String[] GLYPH_DISABLE = {
			"...........",
			"..#.....#..",
			"...#...#...",
			"....#.#....",
			".....#.....",
			"....#.#....",
			"...#...#...",
			"..#.....#..",
			"...........",
	};

	private static final String[] GLYPH_PROFILES = {
			"...........",
			"....######.",
			"....#....#.",
			".######..#.",
			".#....#..#.",
			".#....#..#.",
			".#....#..#.",
			".######..#.",
			"....######.",
	};

	public static final String[] GLYPH_BOOKMARK = {
			"..#######..",
			"..#######..",
			"..#######..",
			"..#######..",
			"..#######..",
			"..#######..",
			"..###.###..",
			"..##...##..",
			"..##...##..",
	};

	private final PackToolbar.Action action;
	private final String[] glyph;
	private final Component tooltip;
	private final Runnable onPress;

	public PackIconButton(PackToolbar.Action action, Component tooltip, Consumer<PackToolbar.Action> onPress) {
		this(action, glyphFor(action), tooltip, () -> onPress.accept(action));
	}

	private PackIconButton(PackToolbar.Action action, String[] glyph, Component tooltip, Runnable onPress) {
		super(0, 0, PackToolbar.BUTTON_WIDTH, PackToolbar.BUTTON_HEIGHT, tooltip);
		this.action = action;
		this.glyph = glyph;
		this.tooltip = tooltip;
		this.onPress = onPress;
	}

	public static PackIconButton of(String[] glyph, Component tooltip, Runnable onPress) {
		return new PackIconButton(null, glyph, tooltip, onPress);
	}

	public PackToolbar.Action action() {
		return action;
	}

	private static String[] glyphFor(PackToolbar.Action action) {
		return switch (action) {
			case TOP -> GLYPH_TOP;
			case BOTTOM -> GLYPH_BOTTOM;
			case ENABLE -> GLYPH_ENABLE;
			case DISABLE -> GLYPH_DISABLE;
			case PROFILES -> GLYPH_PROFILES;
			case SAVE -> GLYPH_BOOKMARK;
		};
	}

	@Override
	public void renderButton(PoseStack graphics, int mouseX, int mouseY, float partialTick) {
		boolean hovered = this.active && this.isHoveredOrFocused();
		int left = this.x;
		int top = this.y;
		int right = left + this.width;
		int bottom = top + this.height;

		GuiCompat.fill(graphics, left, top, right, bottom, hovered ? BACKGROUND_HOVERED : BACKGROUND);

		int border = hovered ? BORDER_HOVERED : BORDER;
		GuiCompat.fill(graphics, left, top, right, top + 1, border);
		GuiCompat.fill(graphics, left, bottom - 1, right, bottom, border);
		GuiCompat.fill(graphics, left, top, left + 1, bottom, border);
		GuiCompat.fill(graphics, right - 1, top, right, bottom, border);

		drawPixels(graphics, this.glyph, (left + right - ICON_WIDTH) / 2, (top + bottom - ICON_HEIGHT) / 2,
				this.active ? ICON_ACTIVE : ICON_DISABLED);

		if (hovered && Minecraft.getInstance().screen != null) {
			Minecraft.getInstance().screen.renderTooltip(graphics, this.tooltip, mouseX, mouseY);
		}
	}

	private static void drawPixels(PoseStack graphics, String[] glyph, int originX, int originY, int color) {
		for (int row = 0; row < glyph.length; row++) {
			String line = glyph[row];
			for (int column = 0; column < line.length(); column++) {
				if (line.charAt(column) == '#') {
					GuiCompat.fill(graphics, originX + column, originY + row, originX + column + 1, originY + row + 1, color);
				}
			}
		}
	}

	@Override
	public void onClick(double mouseX, double mouseY) {
		this.onPress.run();
	}

	@Override
	public void updateNarration(NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
