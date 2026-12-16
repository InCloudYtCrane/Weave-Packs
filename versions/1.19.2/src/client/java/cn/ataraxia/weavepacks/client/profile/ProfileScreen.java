package cn.ataraxia.weavepacks.client.profile;

import cn.ataraxia.weavepacks.client.ui.GuiCompat;
import cn.ataraxia.weavepacks.client.backup.ExportService;
import cn.ataraxia.weavepacks.client.backup.ImportService;
import cn.ataraxia.weavepacks.client.backup.RestoreService;
import cn.ataraxia.weavepacks.client.mixin.PackSelectionScreenAccessor;
import cn.ataraxia.weavepacks.client.mixin.PackSelectionScreenInvoker;
import cn.ataraxia.weavepacks.client.ui.PackSelectionState;
import cn.ataraxia.weavepacks.core.backup.LoadedProfile;
import cn.ataraxia.weavepacks.core.profile.PackRef;
import cn.ataraxia.weavepacks.core.profile.Profile;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ProfileScreen extends Screen {

	private static final int ROW_HEIGHT = 26;

	private static final int MENU_ITEM_HEIGHT = 16;
	private static final int MENU_PADDING = 2;
	private static final int MENU_WIDTH = 112;

	private static final int PANEL_MAX_WIDTH = 420;

	private static final int PANEL_TOP = 48;

	private static final int DETAIL_LINE_HEIGHT = 10;
	private static final int DETAIL_PADDING = 5;

	private static final int DETAIL_MAX_LINES = 9;

	private static final int MODAL_MAX_WIDTH = 400;
	private static final int MODAL_ROW_HEIGHT = 18;
	private static final int MODAL_MAX_ROWS = 8;
	private static final int EXPORT_MODAL_HEIGHT = 176;

	private static final int COLOR_TITLE = 0xFFFFFFFF;
	private static final int COLOR_SUBTITLE = 0xFFA8A8A8;
	private static final int COLOR_DIVIDER = 0x22FFFFFF;
	private static final int COLOR_NAME = 0xFFEDEDED;
	private static final int COLOR_META = 0xFF8A8A8A;
	private static final int COLOR_FAINT = 0xFFB4B4B4;
	private static final int COLOR_ROW_HOVER = 0x26FFFFFF;
	private static final int COLOR_ROW_OPEN = 0x1EFFFFFF;
	private static final int COLOR_ROW_SEPARATOR = 0x1AFFFFFF;
	private static final int COLOR_ROW_DANGER = 0x30FF5555;
	private static final int COLOR_DELETE = 0xFF7A7A7A;
	private static final int COLOR_DELETE_HOT = 0xFFFF6B6B;
	private static final int COLOR_ACTION = 0xFF8A8A8A;
	private static final int COLOR_ACTION_HOT = 0xFFD8D8D8;
	private static final int COLOR_BORDER = 0xFF6E6E6E;
	private static final int COLOR_PANEL = 0xF00C0C10;
	private static final int COLOR_OK = 0xFF7FE07F;
	private static final int COLOR_WARN = 0xFFFFD166;
	private static final int COLOR_ERROR = 0xFFFF7B72;
	private static final int COLOR_BODY = 0xFFD8D8D8;

	private enum Modal {
		NONE,
		EXPORT,
		IMPORT,
		IMPORT_DB
	}

	private final PackSelectionScreen packScreen;
	private final List<Profile> profiles = new ArrayList<>();

	private ProfileList list;
	private Button importButton;
	private Button folderButton;
	private Button backButton;

	private Modal modal = Modal.NONE;
	private Profile exportTarget;
	private boolean includeFiles;
	private boolean includeBuiltin = true;
	private boolean exportBusy;
	private volatile ExportService.ExportResult pendingExport;
	private volatile Throwable pendingExportError;
	private ExportService.ExportResult exportResult;

	private Button builtinButton;
	private Button filesButton;
	private Button exportStartButton;
	private Button exportCancelButton;
	private Button exportFolderButton;
	private Button exportDoneButton;

	private List<Path> importFiles = List.of();
	private int importScroll;
	private Path dbFile;
	private List<LoadedProfile> dbProfiles = List.of();
	private final Set<Integer> dbPicked = new HashSet<>();
	private int dbScroll;

	private boolean restoreFiles = true;
	private boolean importBusy;
	private volatile RestoreService.RestoreResult pendingRestore;
	private volatile int pendingImported;
	private volatile Throwable pendingImportError;

	private Button restoreButton;
	private Button importFolderButton;
	private Button importCancelButton;
	private Button importSelectedButton;
	private Button importBackButton;

	private int modalX;
	private int modalY;
	private int modalW;
	private int modalH;

	private Component status = Component.empty();
	private int statusColor = COLOR_SUBTITLE;

	private Profile openDetail;

	private Profile menuTarget;
	private boolean menuAnchored;
	private int menuX;
	private int menuY;
	private int menuWidth;
	private int menuHeight;
	private int detailScroll;
	private int detailX;
	private int detailY;
	private int detailWidth;
	private int detailHeight;
	private boolean detailAnchored;
	private int anchorLeft;
	private int anchorTop;
	private int anchorWidth;
	private int anchorHeight;

	public ProfileScreen(PackSelectionScreen packScreen) {
		super(Component.translatable("weavepacks.profile.title"));
		this.packScreen = packScreen;
	}

	@Override
	protected void init() {
		reload();

		this.list = new ProfileList(this.minecraft, this.width, this.height, PANEL_TOP, ROW_HEIGHT);
		this.list.setProfiles(this.profiles);
		addRenderableWidget(this.list);

		this.importButton = new Button(0, 0, 130, 20, Component.translatable("weavepacks.import.button"),
				button -> weavepacks$openImport());
		addRenderableWidget(this.importButton);

		this.folderButton = new Button(0, 0, 150, 20, Component.translatable("weavepacks.profile.open_folder"),
				button -> weavepacks$openFolder(ProfileService.get().store().directory()));
		addRenderableWidget(this.folderButton);

		this.backButton = new Button(0, 0, 100, 20, CommonComponents.GUI_BACK, button -> onClose());
		addRenderableWidget(this.backButton);

		weavepacks$createModalWidgets();
		weavepacks$layout();
		weavepacks$applyModal();
	}

	private void weavepacks$createModalWidgets() {
		this.builtinButton = new Button(0, 0, 10, 20, weavepacks$builtinLabel(), button -> {
			this.includeBuiltin = !this.includeBuiltin;
			this.builtinButton.setMessage(weavepacks$builtinLabel());
		});
		this.filesButton = new Button(0, 0, 10, 20, weavepacks$filesLabel(), button -> {
			this.includeFiles = !this.includeFiles;
			this.filesButton.setMessage(weavepacks$filesLabel());
		});
		this.exportStartButton = new Button(0, 0, 10, 20, Component.translatable("weavepacks.export.button"),
				button -> weavepacks$startExport());
		this.exportCancelButton = new Button(0, 0, 10, 20, CommonComponents.GUI_CANCEL, button -> weavepacks$closeModal());
		this.exportFolderButton = new Button(0, 0, 10, 20, Component.translatable("weavepacks.export.open_folder"),
				button -> weavepacks$openFolder(ExportService.exportDirectory()));
		this.exportDoneButton = new Button(0, 0, 10, 20, CommonComponents.GUI_DONE, button -> weavepacks$closeModal());

		this.restoreButton = new Button(0, 0, 10, 20, weavepacks$restoreLabel(), button -> {
			this.restoreFiles = !this.restoreFiles;
			this.restoreButton.setMessage(weavepacks$restoreLabel());
		});

		this.importFolderButton = new Button(0, 0, 10, 20, Component.translatable("weavepacks.export.open_folder"),
				button -> weavepacks$openFolder(ImportService.importDirectory()));
		this.importCancelButton = new Button(0, 0, 10, 20, CommonComponents.GUI_CANCEL, button -> weavepacks$closeModal());
		this.importSelectedButton = new Button(0, 0, 10, 20, Component.translatable("weavepacks.import.selected", 0),
				button -> weavepacks$importSelected());
		this.importBackButton = new Button(0, 0, 10, 20, CommonComponents.GUI_BACK, button -> weavepacks$openImport());

		for (Button button : List.of(this.builtinButton, this.filesButton, this.exportStartButton,
				this.exportCancelButton, this.exportFolderButton, this.exportDoneButton,
				this.importFolderButton, this.importCancelButton, this.importSelectedButton,
				this.importBackButton, this.restoreButton)) {
			addRenderableWidget(button);
		}
	}


	private void weavepacks$layout() {
		int panelWidth = Math.min(PANEL_MAX_WIDTH, this.width - 40);
		int panelX = (this.width - panelWidth) / 2;
		int panelBottom = this.height - 58;
		int panelHeight = Math.max(48, panelBottom - PANEL_TOP);

		this.list.weavepacks$setBounds(panelX, PANEL_TOP, panelWidth, panelHeight);

		int footerY = this.height - 30;
		int x = (this.width - 396) / 2;
		this.importButton.x = x;
		this.importButton.y = footerY;
		this.folderButton.x = x + 138;
		this.folderButton.y = footerY;
		this.backButton.x = x + 296;
		this.backButton.y = footerY;

		weavepacks$layoutModal();
	}

	private void weavepacks$layoutModal() {
		if (this.modal == Modal.NONE) {
			return;
		}
		this.modalW = Math.min(MODAL_MAX_WIDTH, this.width - 30);
		this.modalH = switch (this.modal) {
			case EXPORT -> EXPORT_MODAL_HEIGHT;
			case IMPORT -> 98 + weavepacks$importRows() * MODAL_ROW_HEIGHT;
			case IMPORT_DB -> 118 + weavepacks$dbRows() * MODAL_ROW_HEIGHT;
			case NONE -> 0;
		};
		this.modalX = (this.width - this.modalW) / 2;
		this.modalY = (this.height - this.modalH) / 2;

		int left = this.modalX + 16;
		int right = this.modalX + this.modalW - 16;
		int buttonY = this.modalY + this.modalH - 26;
		int half = (this.modalW - 44) / 2;

		this.builtinButton.x = left;
		this.builtinButton.y = this.modalY + 40;
		this.builtinButton.setWidth(right - left);
		this.filesButton.x = left;
		this.filesButton.y = this.modalY + 64;
		this.filesButton.setWidth(right - left);

		this.exportStartButton.x = left;
		this.exportStartButton.y = buttonY;
		this.exportStartButton.setWidth(half);
		this.exportCancelButton.x = right - half;
		this.exportCancelButton.y = buttonY;
		this.exportCancelButton.setWidth(half);

		this.exportFolderButton.x = left;
		this.exportFolderButton.y = buttonY;
		this.exportFolderButton.setWidth(half);
		this.exportDoneButton.x = right - half;
		this.exportDoneButton.y = buttonY;
		this.exportDoneButton.setWidth(half);

		this.importFolderButton.x = left;
		this.importFolderButton.y = buttonY;
		this.importFolderButton.setWidth(half);
		this.importCancelButton.x = right - half;
		this.importCancelButton.y = buttonY;
		this.importCancelButton.setWidth(half);

		this.restoreButton.x = left;
		this.restoreButton.y = this.modalY + 48;
		this.restoreButton.setWidth(right - left);

		this.importSelectedButton.x = left;
		this.importSelectedButton.y = buttonY;
		this.importSelectedButton.setWidth(half);
		this.importBackButton.x = right - half;
		this.importBackButton.y = buttonY;
		this.importBackButton.setWidth(half);
	}

	private void weavepacks$applyModal() {
		boolean none = this.modal == Modal.NONE;
		this.list.weavepacks$setVisible(none);
		this.importButton.visible = none;
		this.folderButton.visible = none;
		this.backButton.visible = none;
		this.builtinButton.visible = false;
		this.filesButton.visible = false;
		this.exportStartButton.visible = false;
		this.exportCancelButton.visible = false;
		this.exportFolderButton.visible = false;
		this.exportDoneButton.visible = false;
		this.importFolderButton.visible = false;
		this.importCancelButton.visible = false;
		this.importSelectedButton.visible = false;
		this.importBackButton.visible = false;
		this.restoreButton.visible = false;

		boolean exportForm = this.modal == Modal.EXPORT && !this.exportBusy && this.exportResult == null;
		boolean exportDone = this.modal == Modal.EXPORT && this.exportResult != null;
		if (exportForm) {
			this.builtinButton.visible = true;
			this.filesButton.visible = true;
			this.exportStartButton.visible = true;
			this.exportCancelButton.visible = true;
		} else if (exportDone) {
			this.exportFolderButton.visible = true;
			this.exportDoneButton.visible = true;
		} else if (this.modal == Modal.IMPORT) {
			this.importFolderButton.visible = true;
			this.importCancelButton.visible = true;
		} else if (this.modal == Modal.IMPORT_DB && !this.importBusy) {
			this.importSelectedButton.visible = true;
			this.importBackButton.visible = true;
			this.restoreButton.visible = true;
			this.importSelectedButton.setMessage(Component.translatable("weavepacks.import.selected",
					this.dbPicked.size()));
			this.importSelectedButton.active = !this.dbPicked.isEmpty();
		}
	}

	@Override
	public void render(PoseStack graphics, int mouseX, int mouseY, float partialTick) {
		// 1.19.2 Screen#render does not draw the background itself
		this.renderBackground(graphics);
		this.detailAnchored = false;
		this.menuAnchored = false;

		if (this.exportBusy && (this.pendingExport != null || this.pendingExportError != null)) {
			weavepacks$finishExport();
		}
		if (this.importBusy && (this.pendingRestore != null || this.pendingImportError != null)) {
			weavepacks$finishImport();
		}

		super.render(graphics, mouseX, mouseY, partialTick);

		GuiCompat.drawCenteredString(graphics, this.font, this.title, this.width / 2, 18, COLOR_TITLE);
		GuiCompat.drawCenteredString(graphics, this.font, weavepacks$subtitle(), this.width / 2, 32, COLOR_SUBTITLE);
		if (this.list != null && this.modal == Modal.NONE) {
			GuiCompat.fill(graphics, this.list.weavepacks$left() + 8, 43, this.list.weavepacks$left() + this.list.weavepacks$width() - 8, 44, COLOR_DIVIDER);
		}

		if (this.profiles.isEmpty() && this.modal == Modal.NONE) {
			int centerY = this.list.weavepacks$top() + this.list.weavepacks$height() / 2;
			GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.profile.empty.title"),
					this.width / 2, centerY - 12, COLOR_NAME);
			GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.profile.empty.hint"),
					this.width / 2, centerY + 2, COLOR_SUBTITLE);
		}

		if (!this.status.getString().isEmpty()) {
			GuiCompat.drawCenteredString(graphics, this.font, this.status, this.width / 2, this.height - 46, this.statusColor);
		}

		weavepacks$renderDetail(graphics);
		weavepacks$renderMenu(graphics, mouseX, mouseY);
		weavepacks$renderModal(graphics, mouseX, mouseY);
	}

	private Component weavepacks$subtitle() {
		if (this.profiles.isEmpty()) {
			return Component.translatable("weavepacks.profile.hint.empty");
		}
		return Component.translatable("weavepacks.profile.hint.count", this.profiles.size());
	}

	private void weavepacks$renderModal(PoseStack graphics, int mouseX, int mouseY) {
		if (this.modal == Modal.NONE) {
			return;
		}
		GuiCompat.fill(graphics, 0, 0, this.width, this.height, 0x99000000);
		GuiCompat.fill(graphics, this.modalX, this.modalY, this.modalX + this.modalW, this.modalY + this.modalH, COLOR_PANEL);
		weavepacks$stroke(graphics, this.modalX, this.modalY, this.modalW, this.modalH);

		int centerX = this.width / 2;
		switch (this.modal) {
			case EXPORT -> weavepacks$renderExportModal(graphics, centerX);
			case IMPORT -> weavepacks$renderImportModal(graphics, mouseX, mouseY);
			case IMPORT_DB -> weavepacks$renderDbModal(graphics, mouseX, mouseY);
			case NONE -> {
			}
		}
	}

	private void weavepacks$renderExportModal(PoseStack graphics, int centerX) {
		String name = this.exportTarget == null ? "" : this.exportTarget.name();
		if (this.exportBusy) {
			GuiCompat.drawCenteredString(graphics, this.font,
					Component.translatable("weavepacks.export.title_for", name), centerX, this.modalY + 16, COLOR_TITLE);
			GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.export.working"),
					centerX, this.modalY + this.modalH / 2 - 4, COLOR_BODY);
			return;
		}
		if (this.exportResult != null) {
			GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.export.done"),
					centerX, this.modalY + 16, COLOR_OK);
			GuiCompat.drawCenteredString(graphics, this.font,
					Component.translatable("weavepacks.export.summary", this.exportResult.files(),
							weavepacks$size(this.exportResult.size())),
					centerX, this.modalY + 44, COLOR_META);
			GuiCompat.drawCenteredString(graphics, this.font,
					this.font.plainSubstrByWidth(this.exportResult.file().getFileName().toString(), this.modalW - 32),
					centerX, this.modalY + 62, COLOR_NAME);

			if (this.exportResult.packedPacks() > 0) {
				int licensed = this.exportResult.licensedPacks();
				int unlicensed = this.exportResult.packedPacks() - licensed;
				int y = this.modalY + 84;
				if (licensed > 0) {
					GuiCompat.drawCenteredString(graphics, this.font,
							Component.translatable("weavepacks.export.license_note", licensed), centerX, y, COLOR_OK);
					y += 14;
				}
				if (unlicensed > 0) {
					GuiCompat.drawCenteredString(graphics, this.font,
							Component.translatable("weavepacks.export.no_license_note", unlicensed), centerX, y,
							COLOR_WARN);
				}
			}
			return;
		}

		GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.export.title_for", name),
				centerX, this.modalY + 16, COLOR_TITLE);
		GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.export.include_hint"),
				centerX, this.modalY + 92, COLOR_META);
	}

	private void weavepacks$renderImportModal(PoseStack graphics, int mouseX, int mouseY) {
		GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.import.title"),
				this.width / 2, this.modalY + 16, COLOR_TITLE);
		GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.import.hint"),
				this.width / 2, this.modalY + 32, COLOR_META);

		if (this.importFiles.isEmpty()) {
			GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.import.empty"),
					this.width / 2, this.modalY + 62, COLOR_SUBTITLE);
			return;
		}
		int top = this.modalY + 50;
		int visible = weavepacks$importRows();
		for (int i = 0; i < visible; i++) {
			int index = this.importScroll + i;
			if (index >= this.importFiles.size()) {
				break;
			}
			Path file = this.importFiles.get(index);
			int rowTop = top + i * MODAL_ROW_HEIGHT;
			boolean hovered = weavepacks$inRect(mouseX, mouseY, this.modalX + 12, rowTop,
					this.modalW - 24, MODAL_ROW_HEIGHT);
			if (hovered) {
				GuiCompat.fill(graphics, this.modalX + 12, rowTop, this.modalX + this.modalW - 12,
						rowTop + MODAL_ROW_HEIGHT, COLOR_ROW_HOVER);
			}
			String name = this.font.plainSubstrByWidth(file.getFileName().toString(),
					Math.max(20, this.modalW - 36));
			GuiCompat.drawString(graphics, this.font, name, this.modalX + 18, rowTop + 5, COLOR_NAME, false);
		}
		weavepacks$renderScrollBar(graphics, this.modalX + this.modalW - 8, top, visible, this.importScroll,
				this.importFiles.size(), MODAL_ROW_HEIGHT);
	}

	private void weavepacks$renderDbModal(PoseStack graphics, int mouseX, int mouseY) {
		if (this.importBusy) {
			GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.import.title"),
					this.width / 2, this.modalY + 16, COLOR_TITLE);
			GuiCompat.drawCenteredString(graphics, this.font, Component.translatable("weavepacks.import.working"),
					this.width / 2, this.modalY + this.modalH / 2 - 4, COLOR_BODY);
			return;
		}
		GuiCompat.drawCenteredString(graphics, this.font,
				Component.translatable("weavepacks.import.pick", this.dbProfiles.size()),
				this.width / 2, this.modalY + 16, COLOR_TITLE);
		GuiCompat.drawCenteredString(graphics, this.font,
				this.dbFile == null ? Component.empty()
						: Component.literal(this.font.plainSubstrByWidth(this.dbFile.getFileName().toString(),
								this.modalW - 40)),
				this.width / 2, this.modalY + 32, COLOR_META);

		int top = this.modalY + 72;
		int visible = weavepacks$dbRows();
		for (int i = 0; i < visible; i++) {
			int index = this.dbScroll + i;
			if (index >= this.dbProfiles.size()) {
				break;
			}
			LoadedProfile loaded = this.dbProfiles.get(index);
			int rowTop = top + i * MODAL_ROW_HEIGHT;
			boolean hovered = weavepacks$inRect(mouseX, mouseY, this.modalX + 12, rowTop,
					this.modalW - 24, MODAL_ROW_HEIGHT);
			if (hovered) {
				GuiCompat.fill(graphics, this.modalX + 12, rowTop, this.modalX + this.modalW - 12,
						rowTop + MODAL_ROW_HEIGHT, COLOR_ROW_HOVER);
			}
			boolean picked = this.dbPicked.contains(index);

			int boxLeft = this.modalX + 18;
			int boxTop = rowTop + 5;
			GuiCompat.fill(graphics, boxLeft, boxTop, boxLeft + 8, boxTop + 8, 0xFF202024);
			weavepacks$stroke(graphics, boxLeft, boxTop, 8, 8);
			if (picked) {
				GuiCompat.fill(graphics, boxLeft + 2, boxTop + 2, boxLeft + 6, boxTop + 6, COLOR_OK);
			}

			Profile profile = loaded.profile();
			Component meta = Component.translatable("weavepacks.profile.row.meta",
					profile.enabled().size(), profile.disabled().size());
			int metaLeft = this.modalX + this.modalW - 16 - this.font.width(meta);
			String name = this.font.plainSubstrByWidth(profile.name(),
					Math.max(20, metaLeft - (boxLeft + 14) - 8));
			GuiCompat.drawString(graphics, this.font, name, boxLeft + 14, rowTop + 5, COLOR_NAME, false);
			GuiCompat.drawString(graphics, this.font, meta, metaLeft, rowTop + 5, COLOR_META, false);
		}
		weavepacks$renderScrollBar(graphics, this.modalX + this.modalW - 8, top, visible, this.dbScroll,
				this.dbProfiles.size(), MODAL_ROW_HEIGHT);
	}

	private void weavepacks$renderScrollBar(PoseStack graphics, int x, int top, int visible, int scroll,
			int total, int rowHeight) {
		if (total <= visible) {
			return;
		}
		int height = visible * rowHeight;
		int thumbHeight = Math.max(10, height * visible / total);
		int max = total - visible;
		int thumbTop = top + (height - thumbHeight) * scroll / Math.max(1, max);
		GuiCompat.fill(graphics, x, top, x + 2, top + height, 0x30FFFFFF);
		GuiCompat.fill(graphics, x, thumbTop, x + 2, thumbTop + thumbHeight, 0x90FFFFFF);
	}

	private void weavepacks$openModal(Modal next) {
		this.modal = next;
		this.openDetail = null;
		weavepacks$layoutModal();
		weavepacks$applyModal();
	}

	private void weavepacks$closeModal() {
		this.modal = Modal.NONE;
		this.exportBusy = false;
		this.exportResult = null;
		this.exportTarget = null;
		this.pendingExport = null;
		this.pendingExportError = null;
		this.dbPicked.clear();
		this.importBusy = false;
		this.pendingRestore = null;
		this.pendingImportError = null;
		weavepacks$applyModal();
	}

	private void weavepacks$openExport(Profile profile) {
		this.exportTarget = profile;
		this.exportResult = null;
		this.exportBusy = false;
		this.pendingExport = null;
		this.pendingExportError = null;
		if (!ExportService.disclaimerAccepted() && !weavepacks$confirmDisclaimer()) {
			return;
		}
		weavepacks$openModal(Modal.EXPORT);
	}

	private boolean weavepacks$confirmDisclaimer() {
		if (this.minecraft == null) {
			return false;
		}
		List<Component> lines = new ArrayList<>();
		for (int i = 1; i <= 3; i++) {
			lines.add(Component.translatable("weavepacks.export.disclaimer.body" + i));
		}
		this.minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(
				agreed -> {
					this.minecraft.setScreen(this);
					if (agreed) {
						try {
							ExportService.acceptDisclaimer();
						} catch (IOException e) {

						}
						weavepacks$openModal(Modal.EXPORT);
					}
				},
				Component.translatable("weavepacks.export.disclaimer.title"),
				Component.translatable("weavepacks.export.disclaimer.body1"),
				Component.translatable("weavepacks.export.disclaimer.agree"), CommonComponents.GUI_CANCEL));
		return false;
	}

	private void weavepacks$startExport() {
		if (this.exportTarget == null) {
			return;
		}
		this.exportBusy = true;
		this.pendingExport = null;
		this.pendingExportError = null;
		weavepacks$applyModal();

		Profile profile = this.exportTarget;
		boolean withFiles = this.includeFiles;
		boolean withBuiltin = this.includeBuiltin;
		Thread worker = new Thread(() -> {
			try {
				this.pendingExport = ExportService.export(profile, withFiles, withBuiltin);
			} catch (Throwable e) {
				this.pendingExportError = e;
			}
		}, "weavepacks-export");
		worker.setDaemon(true);
		worker.start();
	}

	private void weavepacks$finishExport() {
		this.exportBusy = false;
		Throwable error = this.pendingExportError;
		if (error != null) {
			this.pendingExportError = null;
			weavepacks$closeModal();
			setStatus(Component.translatable("weavepacks.export.failed", String.valueOf(error.getMessage())),
					COLOR_ERROR);
			return;
		}
		this.exportResult = this.pendingExport;
		this.pendingExport = null;
		weavepacks$applyModal();
		if (this.exportResult != null && !this.exportResult.problems().isEmpty()) {
			setStatus(Component.literal(this.exportResult.problems().get(0)), COLOR_WARN);
		} else {
			setStatus(Component.empty(), COLOR_SUBTITLE);
		}
	}

	private void weavepacks$openImport() {
		try {
			this.importFiles = ImportService.candidates();
		} catch (IOException e) {
			setStatus(Component.literal(String.valueOf(e.getMessage())), COLOR_ERROR);
			return;
		}
		this.importScroll = 0;
		weavepacks$openModal(Modal.IMPORT);
	}

	private void weavepacks$chooseImport(Path file) {
		try {
			this.dbFile = file;
			this.dbProfiles = ImportService.readBackup(file);
			this.dbPicked.clear();
			this.dbScroll = 0;
			for (int i = 0; i < this.dbProfiles.size(); i++) {
				this.dbPicked.add(i);
			}
			weavepacks$openModal(Modal.IMPORT_DB);
		} catch (IOException | RuntimeException e) {
			setStatus(Component.translatable("weavepacks.import.failed", String.valueOf(e.getMessage())),
					COLOR_ERROR);
		}
	}

	private void weavepacks$importSelected() {
		List<LoadedProfile> chosen = new ArrayList<>();
		for (int index : this.dbPicked) {
			if (index >= 0 && index < this.dbProfiles.size()) {
				chosen.add(this.dbProfiles.get(index));
			}
		}
		if (chosen.isEmpty()) {
			return;
		}

		Path file = this.dbFile;
		boolean withFiles = this.restoreFiles;
		if (!withFiles) {
			weavepacks$saveProfiles(chosen, null);
			return;
		}

		List<Profile> incomingProfiles = chosen.stream().map(LoadedProfile::profile).toList();
		this.pendingMissing = weavepacks$missingCount(incomingProfiles);

		this.importBusy = true;
		this.pendingRestore = null;
		this.pendingImportError = null;
		weavepacks$applyModal();
		Thread worker = new Thread(() -> {
			try {

				cn.ataraxia.weavepacks.core.backup.BackupContents contents =
						cn.ataraxia.weavepacks.core.backup.BackupReader.read(file, true);
				this.pendingRestore = RestoreService.restore(contents, chosen);
				this.pendingImported = weavepacks$saveProfiles(chosen, null);
			} catch (Throwable e) {
				this.pendingImportError = e;
			}
		}, "weavepacks-import");
		worker.setDaemon(true);
		worker.start();
	}

	private int weavepacks$saveProfiles(List<LoadedProfile> chosen, List<String> problemsOut) {
		int imported = 0;
		List<String> problems = problemsOut == null ? new ArrayList<>() : problemsOut;
		for (LoadedProfile loaded : chosen) {
			try {
				ImportService.saveAsNew(loaded.profile());
				imported++;
			} catch (IOException | RuntimeException e) {
				problems.add(String.valueOf(e.getMessage()));
			}
		}
		if (problemsOut == null) {
			this.weavepacks$lastSaveProblems = problems;
		}
		return imported;
	}

	private List<String> weavepacks$lastSaveProblems = new ArrayList<>();

	private int pendingMissing;

	private int weavepacks$missingCount(List<Profile> profiles) {
		if (this.packScreen == null) {
			return 0;
		}
		try {
			PackSelectionModel model = ((PackSelectionScreenAccessor) this.packScreen).weavepacks$screenModel();
			int total = 0;
			for (Profile profile : profiles) {
				total += ProfileService.get().preview(model, profile).missing().size();
			}
			return total;
		} catch (RuntimeException e) {

			return 0;
		}
	}

	private void weavepacks$finishImport() {
		this.importBusy = false;
		Throwable error = this.pendingImportError;
		if (error != null) {
			this.pendingImportError = null;
			weavepacks$closeModal();
			setStatus(Component.translatable("weavepacks.import.failed", String.valueOf(error.getMessage())),
					COLOR_ERROR);
			return;
		}
		RestoreService.RestoreResult restore = this.pendingRestore;
		int imported = this.pendingImported;
		this.pendingRestore = null;
		weavepacks$closeModal();
		weavepacks$refreshList();
		if (restore != null && !restore.problems().isEmpty()) {
			setStatus(Component.literal(restore.problems().get(0)), COLOR_WARN);
		} else if (restore != null && restore.restored() > 0) {
			setStatus(Component.translatable("weavepacks.import.restored", imported, restore.restored()), COLOR_OK);
		} else if (this.pendingMissing > 0) {
			setStatus(Component.translatable("weavepacks.import.done_many_missing", imported, this.pendingMissing),
					COLOR_WARN);
		} else {
			setStatus(Component.translatable("weavepacks.import.done_many", imported), COLOR_OK);
		}
	}

	private Component weavepacks$restoreLabel() {
		return Component.translatable("weavepacks.import.restore_files",
				Component.translatable(this.restoreFiles ? "weavepacks.export.on" : "weavepacks.export.off"));
	}

	private void weavepacks$openFolder(Path path) {
		try {
			java.nio.file.Files.createDirectories(path);
		} catch (IOException e) {
			setStatus(Component.literal(String.valueOf(e.getMessage())), COLOR_ERROR);
			return;
		}
		Util.getPlatform().openFile(path.toFile());
	}

	private Component weavepacks$builtinLabel() {
		return Component.translatable("weavepacks.export.include_builtin",
				Component.translatable(this.includeBuiltin ? "weavepacks.export.on" : "weavepacks.export.off"));
	}

	private Component weavepacks$filesLabel() {
		return Component.translatable("weavepacks.export.include_files",
				Component.translatable(this.includeFiles ? "weavepacks.export.on" : "weavepacks.export.off"));
	}

	private int weavepacks$importRows() {
		return Math.min(MODAL_MAX_ROWS, Math.max(1, this.importFiles.size()));
	}

	private int weavepacks$dbRows() {
		return Math.min(MODAL_MAX_ROWS, Math.max(1, this.dbProfiles.size()));
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (this.modal != Modal.NONE) {
			if (!weavepacks$inRect(mouseX, mouseY, this.modalX, this.modalY, this.modalW, this.modalH)) {

				weavepacks$closeModal();
				return true;
			}
			if (button == 0) {
				int row = weavepacks$modalRowAt(mouseX, mouseY);
				if (row >= 0) {
					if (this.modal == Modal.IMPORT) {
						weavepacks$chooseImport(this.importFiles.get(row));
					} else if (this.modal == Modal.IMPORT_DB) {
						if (!this.dbPicked.remove(row)) {
							this.dbPicked.add(row);
						}
						weavepacks$applyModal();
					}
					return true;
				}
			}
			return super.mouseClicked(mouseX, mouseY, button);
		}

		if (this.menuTarget != null) {
			if (weavepacks$inRect(mouseX, mouseY, this.menuX, this.menuY, this.menuWidth, this.menuHeight)) {
				int index = (int) ((mouseY - this.menuY - MENU_PADDING) / MENU_ITEM_HEIGHT);
				Profile target = this.menuTarget;
				this.menuTarget = null;
				if (index == 0) {
					weavepacks$openRename(target);
				} else {
					weavepacks$openDuplicate(target);
				}
				return true;
			}

			this.menuTarget = null;
		}

		if (this.openDetail != null) {
			if (!weavepacks$inRect(mouseX, mouseY, this.detailX, this.detailY, this.detailWidth, this.detailHeight)) {
				this.openDetail = null;
			}
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	private int weavepacks$modalRowAt(double mouseX, double mouseY) {
		if (this.modal != Modal.IMPORT && this.modal != Modal.IMPORT_DB) {
			return -1;
		}
		int total = this.modal == Modal.IMPORT ? this.importFiles.size() : this.dbProfiles.size();
		int scroll = this.modal == Modal.IMPORT ? this.importScroll : this.dbScroll;
		int visible = this.modal == Modal.IMPORT ? weavepacks$importRows() : weavepacks$dbRows();
		int top = this.modalY + (this.modal == Modal.IMPORT ? 50 : 72);
		if (mouseX < this.modalX + 12 || mouseX > this.modalX + this.modalW - 12) {
			return -1;
		}
		for (int i = 0; i < visible; i++) {
			int rowTop = top + i * MODAL_ROW_HEIGHT;
			if (mouseY >= rowTop && mouseY < rowTop + MODAL_ROW_HEIGHT) {
				int index = scroll + i;
				return index < total ? index : -1;
			}
		}
		return -1;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
		if (this.modal == Modal.IMPORT || this.modal == Modal.IMPORT_DB) {
			int total = this.modal == Modal.IMPORT ? this.importFiles.size() : this.dbProfiles.size();
			int visible = this.modal == Modal.IMPORT ? weavepacks$importRows() : weavepacks$dbRows();
			int max = Math.max(0, total - visible);
			int step = scrollY > 0 ? -1 : 1;
			if (this.modal == Modal.IMPORT) {
				this.importScroll = Math.max(0, Math.min(max, this.importScroll + step));
			} else {
				this.dbScroll = Math.max(0, Math.min(max, this.dbScroll + step));
			}
			return true;
		}
		if (this.openDetail != null
				&& weavepacks$inRect(mouseX, mouseY, this.detailX, this.detailY, this.detailWidth, this.detailHeight)) {
			int total = weavepacks$detailLines(this.openDetail).size();
			int visible = Math.min(total, DETAIL_MAX_LINES);
			int max = Math.max(0, total - visible);
			int step = scrollY > 0 ? -1 : 1;
			this.detailScroll = Math.max(0, Math.min(max, this.detailScroll + step));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollY);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.modal != Modal.NONE) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				if (this.modal == Modal.IMPORT_DB) {
					weavepacks$openImport();
				} else {
					weavepacks$closeModal();
				}
				return true;
			}
			return super.keyPressed(keyCode, scanCode, modifiers);
		}
		if (this.menuTarget != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.menuTarget = null;
			return true;
		}
		if (this.openDetail != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.openDetail = null;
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

	private void setStatus(Component message, int color) {
		this.status = message == null ? Component.empty() : message;
		this.statusColor = color;
	}

	private void reload() {
		this.profiles.clear();
		try {
			this.profiles.addAll(ProfileService.get().store().list());
		} catch (IOException e) {
			setStatus(Component.literal(String.valueOf(e.getMessage())), COLOR_ERROR);
		}
	}

	private void weavepacks$refreshList() {
		reload();
		this.openDetail = null;
		if (this.list != null) {
			this.list.setProfiles(this.profiles);
		}
	}

	private void applyProfile(Profile profile) {
		try {
			PackSelectionModel model = ((PackSelectionScreenAccessor) this.packScreen).weavepacks$screenModel();
			ProfileService.ApplyResult result = ProfileService.get().apply(model, profile);
			((PackSelectionScreenInvoker) this.packScreen).weavepacks$populateLists();
			PackSelectionState.get().clearSelection();

			if (result.isClean() && result.fuzzy().isEmpty()) {
				if (this.minecraft != null) {
					this.minecraft.setScreen(this.packScreen);
				}
				return;
			}
			setStatus(describeApply(profile, result), result.isClean() ? COLOR_OK : COLOR_WARN);
		} catch (RuntimeException e) {
			setStatus(Component.literal(String.valueOf(e.getMessage())), COLOR_ERROR);
		}
	}

	private Component describeApply(Profile profile, ProfileService.ApplyResult result) {
		List<Component> parts = new ArrayList<>();
		if (result.fuzzy().isEmpty()) {
			parts.add(Component.translatable("weavepacks.profile.applied", profile.name()));
		} else {
			parts.add(Component.translatable("weavepacks.profile.applied_fuzzy", profile.name(),
					result.fuzzy().size()));
		}
		if (!result.missing().isEmpty()) {
			parts.add(Component.translatable("weavepacks.profile.missing_count", result.missing().size()));
		}
		if (!result.ambiguities().isEmpty()) {
			parts.add(Component.translatable("weavepacks.profile.ambiguous_count", result.ambiguities().size()));
		}

		Component joined = parts.get(0);
		for (int i = 1; i < parts.size(); i++) {
			joined = joined.copy().append(Component.literal(" · ")).append(parts.get(i));
		}
		return joined;
	}

	private void deleteProfile(Profile profile) {
		try {
			ProfileService.get().store().delete(profile.name());
			weavepacks$refreshList();
			setStatus(Component.translatable("weavepacks.profile.deleted", profile.name()), COLOR_OK);
		} catch (IOException e) {
			setStatus(Component.literal(String.valueOf(e.getMessage())), COLOR_ERROR);
		}
	}

	private void openMenu(Profile profile) {

		this.openDetail = null;
		this.menuTarget = this.menuTarget == profile ? null : profile;
	}

	private void weavepacks$openRename(Profile profile) {
		if (this.minecraft == null) {
			return;
		}
		this.minecraft.setScreen(new NameProfileScreen(this,
				Component.translatable("weavepacks.profile.rename_title"), profile.name(),
				Component.translatable("weavepacks.profile.rename"), name -> {
					if (name.equalsIgnoreCase(profile.name())) {
						return;
					}
					if (ProfileService.get().store().exists(name)) {
						throw new IOException(Component.translatable("weavepacks.profile.name_taken", name).getString());
					}
					ProfileService.get().store().rename(profile.name(), name);
					weavepacks$refreshList();
					setStatus(Component.translatable("weavepacks.profile.renamed", name), COLOR_OK);
				}));
	}

	private void weavepacks$openDuplicate(Profile profile) {
		if (this.minecraft == null) {
			return;
		}
		this.minecraft.setScreen(new NameProfileScreen(this,
				Component.translatable("weavepacks.profile.duplicate_title"), weavepacks$copyName(profile),
				Component.translatable("weavepacks.profile.duplicate"), name -> {
					if (ProfileService.get().store().exists(name)) {
						throw new IOException(Component.translatable("weavepacks.profile.name_taken", name).getString());
					}
					ProfileService.get().store().duplicate(profile.name(), name);
					weavepacks$refreshList();
					setStatus(Component.translatable("weavepacks.profile.duplicated", name), COLOR_OK);
				}));
	}

	private String weavepacks$copyName(Profile profile) {
		String suffix = Component.translatable("weavepacks.profile.copy_suffix").getString();
		String candidate = weavepacks$fitName(profile.name(), suffix);
		try {
			for (int i = 2; ProfileService.get().store().exists(candidate); i++) {
				candidate = weavepacks$fitName(profile.name(), " (" + i + ")");
			}
		} catch (IOException e) {

		}
		return candidate;
	}

	private static String weavepacks$fitName(String base, String suffix) {
		int limit = Profile.MAX_NAME_LENGTH - suffix.length();
		String trimmed = base.length() <= limit ? base : base.substring(0, Math.max(1, limit));
		return trimmed.replaceAll("[\\s.]+$", "") + suffix;
	}

	private void toggleDetail(Profile profile) {
		this.openDetail = this.openDetail == profile ? null : profile;
		this.detailScroll = 0;
	}

	private record DetailLine(String text, int color) {
	}

	private List<DetailLine> weavepacks$detailLines(Profile profile) {
		List<DetailLine> lines = new ArrayList<>();
		lines.add(new DetailLine(Component.translatable("weavepacks.profile.detail.enabled",
				profile.enabled().size()).getString(), COLOR_META));

		int index = 1;
		for (PackRef ref : profile.enabled()) {
			lines.add(new DetailLine(index++ + ". " + ref.displayName(), COLOR_NAME));
		}

		if (!profile.disabled().isEmpty()) {
			lines.add(new DetailLine("", COLOR_NAME));
			lines.add(new DetailLine(Component.translatable("weavepacks.profile.detail.disabled",
					profile.disabled().size()).getString(), COLOR_META));
			int off = 1;
			for (PackRef ref : profile.disabled()) {
				lines.add(new DetailLine(off++ + ". " + ref.displayName(), COLOR_FAINT));
			}
		}
		return lines;
	}

	private void weavepacks$renderMenu(PoseStack graphics, int mouseX, int mouseY) {
		if (this.menuTarget == null) {
			return;
		}
		if (!this.menuAnchored || this.modal != Modal.NONE) {
			this.menuTarget = null;
			return;
		}

		GuiCompat.fill(graphics, this.menuX, this.menuY, this.menuX + this.menuWidth, this.menuY + this.menuHeight, COLOR_PANEL);
		weavepacks$stroke(graphics, this.menuX, this.menuY, this.menuWidth, this.menuHeight);

		List<Component> items = List.of(Component.translatable("weavepacks.profile.rename"),
				Component.translatable("weavepacks.profile.duplicate"));
		for (int i = 0; i < items.size(); i++) {
			int top = this.menuY + MENU_PADDING + i * MENU_ITEM_HEIGHT;
			boolean hovered = weavepacks$inRect(mouseX, mouseY, this.menuX + 1, top, this.menuWidth - 2,
					MENU_ITEM_HEIGHT);
			if (hovered) {
				GuiCompat.fill(graphics, this.menuX + 1, top, this.menuX + this.menuWidth - 1, top + MENU_ITEM_HEIGHT,
						COLOR_ROW_HOVER);
			}
			GuiCompat.drawString(graphics, this.font, items.get(i), this.menuX + 8, top + 4,
					hovered ? COLOR_NAME : COLOR_ACTION, false);
		}
	}

	private void anchorMenu(int rowLeft, int rowWidth, int rowTop, int rowHeight) {
		int height = MENU_PADDING * 2 + 2 * MENU_ITEM_HEIGHT;
		int x = rowLeft + rowWidth - 6 - MENU_WIDTH;
		int y = rowTop + rowHeight + 2;
		if (y + height > this.height - 8) {
			int above = rowTop - 2 - height;
			y = above >= 8 ? above : Math.max(8, this.height - 8 - height);
		}
		this.menuX = Math.max(8, Math.min(x, this.width - 8 - MENU_WIDTH));
		this.menuY = y;
		this.menuWidth = MENU_WIDTH;
		this.menuHeight = height;
		this.menuAnchored = true;
	}

	private void weavepacks$renderDetail(PoseStack graphics) {
		if (this.openDetail == null || this.modal != Modal.NONE) {
			return;
		}
		if (!this.detailAnchored) {
			this.openDetail = null;
			return;
		}

		List<DetailLine> lines = weavepacks$detailLines(this.openDetail);
		int visible = Math.min(lines.size(), DETAIL_MAX_LINES);
		int height = DETAIL_PADDING * 2 + visible * DETAIL_LINE_HEIGHT;
		int x = this.anchorLeft;
		int width = this.anchorWidth;
		int y = this.anchorTop + this.anchorHeight + 2;

		if (y + height > this.height - 8) {
			int above = this.anchorTop - 2 - height;
			y = above >= 8 ? above : Math.max(8, this.height - 8 - height);
		}

		this.detailX = x;
		this.detailY = y;
		this.detailWidth = width;
		this.detailHeight = height;

		GuiCompat.fill(graphics, x, y, x + width, y + height, COLOR_PANEL);
		weavepacks$stroke(graphics, x, y, width, height);

		int textY = y + DETAIL_PADDING;
		int last = Math.min(lines.size(), this.detailScroll + visible);
		GuiCompat.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
		for (int i = this.detailScroll; i < last; i++) {
			DetailLine line = lines.get(i);
			if (!line.text().isEmpty()) {
				GuiCompat.drawString(graphics, this.font, this.font.plainSubstrByWidth(line.text(), width - 16),
						x + 8, textY, line.color(), false);
			}
			textY += DETAIL_LINE_HEIGHT;
		}
		GuiCompat.disableScissor();

		if (lines.size() > visible) {
			weavepacks$renderScrollBar(graphics, x + width - 4, y + 3, visible, this.detailScroll, lines.size(),
					DETAIL_LINE_HEIGHT);
		}
	}

	private static boolean weavepacks$inRect(double mouseX, double mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	private static void weavepacks$stroke(PoseStack graphics, int x, int y, int width, int height) {
		GuiCompat.fill(graphics, x, y, x + width, y + 1, COLOR_BORDER);
		GuiCompat.fill(graphics, x, y + height - 1, x + width, y + height, COLOR_BORDER);
		GuiCompat.fill(graphics, x, y, x + 1, y + height, COLOR_BORDER);
		GuiCompat.fill(graphics, x + width - 1, y, x + width, y + height, COLOR_BORDER);
	}

	private static void weavepacks$triangle(PoseStack graphics, int centerX, int centerY, boolean pointingUp,
			int color) {
		for (int row = 0; row < 4; row++) {
			int half = pointingUp ? row : 3 - row;
			int y = centerY - 2 + row;
			GuiCompat.fill(graphics, centerX - half, y, centerX + half + 1, y + 1, color);
		}
	}

	private static String weavepacks$size(long bytes) {
		if (bytes < 1024) {
			return bytes + " B";
		}
		if (bytes < 1024 * 1024) {
			return String.format("%.1f KB", bytes / 1024.0);
		}
		return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
	}

	private final class ProfileList extends ObjectSelectionList<ProfileList.Row> {

		private Row armed;

		ProfileList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
			super(minecraft, width, height, y, y + height, itemHeight);
			this.centerListVertically = false;
		}

		private boolean weavepacks$hidden;

		void weavepacks$setBounds(int x, int top, int w, int h) {
			this.x0 = x;
			this.x1 = x + w;
			this.width = w;
			this.y0 = top;
			this.y1 = top + h;
			this.height = top + h;
		}

		int weavepacks$left() {
			return this.x0;
		}

		int weavepacks$top() {
			return this.y0;
		}

		int weavepacks$width() {
			return this.width;
		}

		int weavepacks$height() {
			return this.y1 - this.y0;
		}

		void weavepacks$setVisible(boolean visible) {
			this.weavepacks$hidden = !visible;
		}

		@Override
		public void render(PoseStack graphics, int mouseX, int mouseY, float partialTick) {
			if (this.weavepacks$hidden) {
				return;
			}
			super.render(graphics, mouseX, mouseY, partialTick);
		}

		@Override
		public boolean isMouseOver(double mouseX, double mouseY) {
			return !this.weavepacks$hidden && super.isMouseOver(mouseX, mouseY);
		}

		@Override
		public int getRowWidth() {
			return Math.max(120, this.width - 28);
		}

		void setProfiles(List<Profile> profiles) {
			this.clearEntries();
			this.armed = null;
			for (Profile profile : profiles) {
				this.addEntry(new Row(profile));
			}
		}

		void arm(Row row) {
			if (this.armed != null && this.armed != row) {
				this.armed.confirmingDelete = false;
			}
			row.confirmingDelete = true;
			this.armed = row;
		}

		Row armed() {
			return this.armed;
		}

		final class Row extends ObjectSelectionList.Entry<Row> {

			private final Profile profile;
			private boolean confirmingDelete;

			Row(Profile profile) {
				this.profile = profile;
			}

			@Override
			public void render(PoseStack graphics, int index, int top, int left, int width, int height,
							   int mouseX, int mouseY, boolean hovering, float partialTick) {
				boolean danger = this.confirmingDelete;
				boolean open = openDetail == this.profile;
				if (hovering || danger || open) {
					GuiCompat.fill(graphics, left, top, left + width, top + height,
							danger ? COLOR_ROW_DANGER : (open ? COLOR_ROW_OPEN : COLOR_ROW_HOVER));
				}
				GuiCompat.fill(graphics, left + 6, top + height - 1, left + width - 6, top + height, COLOR_ROW_SEPARATOR);

				if (open) {
					detailAnchored = true;
					anchorLeft = left;
					anchorTop = top;
					anchorWidth = width;
					anchorHeight = height;
				}

				int textY = top + (height - 8) / 2;

				boolean overCaret = weavepacks$inRect(mouseX, mouseY, caretLeft(left, width), top,
						caretRight(left, width) - caretLeft(left, width), height);
				boolean overExport = weavepacks$inRect(mouseX, mouseY, exportLeft(left, width), top,
						exportRight(left, width) - exportLeft(left, width), height);
				boolean overMore = weavepacks$inRect(mouseX, mouseY, moreLeft(left, width), top,
						moreRight(left, width) - moreLeft(left, width), height);
				boolean overDelete = weavepacks$inRect(mouseX, mouseY, deleteLeft(left, width), top,
						deleteRight(left, width) - deleteLeft(left, width), height);

				if (menuTarget == this.profile) {
					anchorMenu(left, width, top, height);
				}

				Component meta = danger
						? Component.translatable("weavepacks.profile.confirm_delete")
						: Component.translatable("weavepacks.profile.row.meta",
								this.profile.enabled().size(), this.profile.disabled().size());
				int metaRight = caretLeft(left, width) - 4;
				int metaLeft = metaRight - font.width(meta);

				String name = font.plainSubstrByWidth(this.profile.name(),
						Math.max(24, metaLeft - (left + 8) - 8));
				GuiCompat.drawString(graphics, font, name, left + 8, textY, COLOR_NAME, false);
				GuiCompat.drawString(graphics, font, meta, metaLeft, textY, danger ? COLOR_DELETE_HOT : COLOR_META, false);

				weavepacks$triangle(graphics, (caretLeft(left, width) + caretRight(left, width)) / 2,
						top + height / 2, open, overCaret || open ? 0xFFEDEDED : 0xFFA0A0A0);

				GuiCompat.drawString(graphics, font, "\u2193", exportLeft(left, width) + 4, textY,
						overExport ? COLOR_ACTION_HOT : COLOR_ACTION, false);

				String more = "...";
				GuiCompat.drawString(graphics, font, more, moreLeft(left, width) + (18 - font.width(more)) / 2, textY,
						overMore ? COLOR_ACTION_HOT : COLOR_ACTION, false);

				GuiCompat.drawString(graphics, font, "\u00d7", deleteLeft(left, width) + 5, textY,
						(overDelete || danger) ? COLOR_DELETE_HOT : COLOR_DELETE, false);
			}

			private int caretLeft(int left, int width) {
				return left + width - 90;
			}

			private int caretRight(int left, int width) {
				return left + width - 72;
			}

			private int exportLeft(int left, int width) {
				return left + width - 68;
			}

			private int exportRight(int left, int width) {
				return left + width - 50;
			}

			private int moreLeft(int left, int width) {
				return left + width - 46;
			}

			private int moreRight(int left, int width) {
				return left + width - 28;
			}

			private int deleteLeft(int left, int width) {
				return left + width - 24;
			}

			private int deleteRight(int left, int width) {
				return left + width - 6;
			}

			@Override
			public boolean mouseClicked(double mouseX, double mouseY, int button) {
				if (button != 0) {
					return false;
				}
				int left = ProfileList.this.getRowLeft();
				int width = ProfileList.this.getRowWidth();

				if (weavepacks$inRect(mouseX, mouseY, caretLeft(left, width), 0,
						caretRight(left, width) - caretLeft(left, width), Integer.MAX_VALUE)) {
					toggleDetail(this.profile);
					return true;
				}

				if (weavepacks$inRect(mouseX, mouseY, exportLeft(left, width), 0,
						exportRight(left, width) - exportLeft(left, width), Integer.MAX_VALUE)) {
					weavepacks$openExport(this.profile);
					return true;
				}

				if (weavepacks$inRect(mouseX, mouseY, moreLeft(left, width), 0,
						moreRight(left, width) - moreLeft(left, width), Integer.MAX_VALUE)) {
					openMenu(this.profile);
					return true;
				}

				if (weavepacks$inRect(mouseX, mouseY, deleteLeft(left, width), 0,
						deleteRight(left, width) - deleteLeft(left, width), Integer.MAX_VALUE)) {
					if (this.confirmingDelete) {
						deleteProfile(this.profile);
					} else {
						arm(this);
					}
					return true;
				}

				if (armed() != null) {
					armed().confirmingDelete = false;
					armed = null;
					return true;
				}

				applyProfile(this.profile);
				return true;
			}

			@Override
			public Component getNarration() {
				return Component.literal(this.profile.name());
			}
		}
	}
}