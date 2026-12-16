package cn.ataraxia.weavepacks.client.profile;

import cn.ataraxia.weavepacks.core.profile.Profile;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;

public class NameProfileScreen extends Screen {

	private static final int PANEL_WIDTH = 300;
	private static final int PANEL_HEIGHT = 132;

	private static final int PANEL_COLOR = 0xF00E0E12;
	private static final int BORDER_COLOR = 0xFF6E6E6E;
	private static final int COLOR_TITLE = 0xFFFFFFFF;
	private static final int COLOR_ERROR = 0xFFFF7B72;

	@FunctionalInterface
	public interface Action {
		void run(String name) throws IOException;
	}

	private final ProfileScreen parent;
	private final String initialName;
	private final Component confirmLabel;
	private final Action action;

	private EditBox nameField;
	private Component error = Component.empty();

	public NameProfileScreen(ProfileScreen parent, Component title, String initialName, Component confirmLabel,
			Action action) {
		super(title);
		this.parent = parent;
		this.initialName = initialName;
		this.confirmLabel = confirmLabel;
		this.action = action;
	}

	@Override
	protected void init() {
		int x = weavepacks$panelX();
		int y = weavepacks$panelY();

		this.nameField = new EditBox(this.font, x + 18, y + 44, PANEL_WIDTH - 36, 20,
				Component.translatable("weavepacks.profile.name_prompt"));
		this.nameField.setMaxLength(Profile.MAX_NAME_LENGTH);
		this.nameField.setValue(this.initialName);
		addRenderableWidget(this.nameField);

		addRenderableWidget(Button.builder(this.confirmLabel, button -> confirm())
				.bounds(x + 18, y + PANEL_HEIGHT - 42, 126, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
				.bounds(x + PANEL_WIDTH - 144, y + PANEL_HEIGHT - 42, 126, 20).build());

		setInitialFocus(this.nameField);
		this.nameField.setCursorPosition(this.initialName.length());
		this.nameField.setHighlightPos(0);
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(graphics, mouseX, mouseY, partialTick);
		graphics.fill(0, 0, this.width, this.height, 0x99000000);

		int x = weavepacks$panelX();
		int y = weavepacks$panelY();
		graphics.fill(x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, PANEL_COLOR);
		graphics.fill(x, y, x + PANEL_WIDTH, y + 1, BORDER_COLOR);
		graphics.fill(x, y + PANEL_HEIGHT - 1, x + PANEL_WIDTH, y + PANEL_HEIGHT, BORDER_COLOR);
		graphics.fill(x, y, x + 1, y + PANEL_HEIGHT, BORDER_COLOR);
		graphics.fill(x + PANEL_WIDTH - 1, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, BORDER_COLOR);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		graphics.drawCenteredString(this.font, this.title, this.width / 2, weavepacks$panelY() + 16, COLOR_TITLE);
		if (!this.error.getString().isEmpty()) {
			graphics.drawCenteredString(this.font,
					this.font.plainSubstrByWidth(this.error.getString(), PANEL_WIDTH - 24),
					this.width / 2, weavepacks$panelY() + 74, COLOR_ERROR);
		}
	}

	@Override
	public boolean keyPressed(KeyEvent keyEvent) {
		if (this.nameField != null && this.nameField.isFocused()
				&& (keyEvent.key() == GLFW.GLFW_KEY_ENTER || keyEvent.key() == GLFW.GLFW_KEY_KP_ENTER)) {
			confirm();
			return true;
		}
		return super.keyPressed(keyEvent);
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.setScreen(this.parent);
		}
	}

	private int weavepacks$panelX() {
		return (this.width - PANEL_WIDTH) / 2;
	}

	private int weavepacks$panelY() {
		return (this.height - PANEL_HEIGHT) / 2;
	}

	private void confirm() {
		if (this.nameField == null) {
			return;
		}
		String name = this.nameField.getValue().trim();
		if (name.isEmpty()) {
			this.error = Component.translatable("weavepacks.profile.name_required");
			return;
		}
		try {
			Profile.requireValidName(name);
		} catch (IllegalArgumentException e) {

			this.error = Component.translatable("weavepacks.profile.name_invalid");
			return;
		}

		try {
			this.action.run(name);
		} catch (IOException | RuntimeException e) {
			this.error = Component.literal(String.valueOf(e.getMessage()));
			return;
		}
		onClose();
	}
}
