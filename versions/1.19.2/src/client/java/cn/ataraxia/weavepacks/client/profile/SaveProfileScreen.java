package cn.ataraxia.weavepacks.client.profile;

import cn.ataraxia.weavepacks.client.ui.GuiCompat;
import cn.ataraxia.weavepacks.client.mixin.PackSelectionScreenAccessor;
import cn.ataraxia.weavepacks.core.profile.Profile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class SaveProfileScreen extends Screen {

	private static final int PANEL_WIDTH = 300;
	private static final int PANEL_HEIGHT = 132;

	private static final int PANEL_COLOR = 0xF00E0E12;
	private static final int BORDER_COLOR = 0xFF6E6E6E;
	private static final int COLOR_TITLE = 0xFFFFFFFF;
	private static final int COLOR_WARN = 0xFFFFD166;
	private static final int COLOR_ERROR = 0xFFFF7B72;

	private final PackSelectionScreen packScreen;
	private final List<String> existing = new ArrayList<>();

	private EditBox nameField;
	private Component error = Component.empty();

	public SaveProfileScreen(PackSelectionScreen packScreen) {
		super(Component.translatable("weavepacks.profile.save_title"));
		this.packScreen = packScreen;
		try {
			ProfileService.get().store().list().forEach(profile -> this.existing.add(profile.name()));
		} catch (IOException e) {
			this.error = Component.literal(String.valueOf(e.getMessage()));
		}
	}

	@Override
	protected void init() {
		int x = weavepacks$panelX();
		int y = weavepacks$panelY();

		this.nameField = new EditBox(this.font, x + 18, y + 44, PANEL_WIDTH - 36, 20,
				Component.translatable("weavepacks.profile.name_prompt"));
		this.nameField.setMaxLength(Profile.MAX_NAME_LENGTH);
		this.nameField.setSuggestion(Component.translatable("weavepacks.profile.name_prompt").getString());
		addRenderableWidget(this.nameField);

		addRenderableWidget(new Button(x + 18, y + PANEL_HEIGHT - 42, 126, 20,
				Component.translatable("weavepacks.profile.save"), button -> save()));
		addRenderableWidget(new Button(x + PANEL_WIDTH - 144, y + PANEL_HEIGHT - 42, 126, 20,
				CommonComponents.GUI_CANCEL, button -> onClose()));

		setInitialFocus(this.nameField);
	}

	@Override
	public void renderBackground(PoseStack graphics) {
		super.renderBackground(graphics);

		GuiCompat.fill(graphics, 0, 0, this.width, this.height, 0x99000000);

		int x = weavepacks$panelX();
		int y = weavepacks$panelY();
		GuiCompat.fill(graphics, x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, PANEL_COLOR);
		GuiCompat.fill(graphics, x, y, x + PANEL_WIDTH, y + 1, BORDER_COLOR);
		GuiCompat.fill(graphics, x, y + PANEL_HEIGHT - 1, x + PANEL_WIDTH, y + PANEL_HEIGHT, BORDER_COLOR);
		GuiCompat.fill(graphics, x, y, x + 1, y + PANEL_HEIGHT, BORDER_COLOR);
		GuiCompat.fill(graphics, x + PANEL_WIDTH - 1, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, BORDER_COLOR);
	}

	@Override
	public void render(PoseStack graphics, int mouseX, int mouseY, float partialTick) {
		this.renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, partialTick);

		GuiCompat.drawCenteredString(graphics, this.font, this.title, this.width / 2, weavepacks$panelY() + 16, COLOR_TITLE);

		Component note = weavepacks$note();
		if (!note.getString().isEmpty()) {
			GuiCompat.drawCenteredString(graphics, this.font, note, this.width / 2, weavepacks$panelY() + 70,
					weavepacks$noteColor());
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.nameField != null && this.nameField.isFocused()
				&& (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
			save();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.setScreen(this.packScreen);
		}
	}

	private int weavepacks$panelX() {
		return (this.width - PANEL_WIDTH) / 2;
	}

	private int weavepacks$panelY() {
		return (this.height - PANEL_HEIGHT) / 2;
	}

	private Component weavepacks$note() {
		if (!this.error.getString().isEmpty()) {
			return this.error;
		}
		if (this.nameField == null) {
			return Component.empty();
		}
		String name = this.nameField.getValue().trim();
		if (!name.isEmpty() && this.existing.stream().anyMatch(existingName -> existingName.equalsIgnoreCase(name))) {
			return Component.translatable("weavepacks.profile.overwrite_note");
		}
		return Component.empty();
	}

	private int weavepacks$noteColor() {
		return this.error.getString().isEmpty() ? COLOR_WARN : COLOR_ERROR;
	}

	private void save() {
		if (this.nameField == null) {
			return;
		}
		String name = this.nameField.getValue().trim();
		if (name.isEmpty()) {
			this.error = Component.translatable("weavepacks.profile.name_required");
			return;
		}

		try {
			PackSelectionModel model = ((PackSelectionScreenAccessor) this.packScreen).weavepacks$screenModel();
			ProfileService.CaptureResult result = ProfileService.get().capture(name, model);
			ProfileService.get().store().save(result.profile());

			onClose();
		} catch (IOException | RuntimeException e) {
			this.error = Component.literal(String.valueOf(e.getMessage()));
		}
	}
}