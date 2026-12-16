package cn.ataraxia.weavepacks.client.mixin;

import cn.ataraxia.weavepacks.client.profile.ProfileScreen;
import cn.ataraxia.weavepacks.client.profile.SaveProfileScreen;
import cn.ataraxia.weavepacks.client.ui.PackDragState;
import cn.ataraxia.weavepacks.client.ui.PackIconButton;
import cn.ataraxia.weavepacks.client.ui.PackIds;
import cn.ataraxia.weavepacks.client.ui.PackIds;
import cn.ataraxia.weavepacks.client.ui.PackOrderActions;
import cn.ataraxia.weavepacks.client.ui.PackReorder;
import cn.ataraxia.weavepacks.client.ui.PackSelectionState;
import cn.ataraxia.weavepacks.client.ui.PackToolbar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.packs.PackSelectionModel;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Mixin(PackSelectionScreen.class)
public abstract class PackSelectionScreenMixin {

	@Unique
	private static final int WEAVEPACKS_TOOLBAR_MARGIN = 22;

	@Unique
	private static final int WEAVEPACKS_GAP = 6;

	@Unique
	private static final int FOOTER_BUTTON_MAX_WIDTH = 110;

	@Unique
	private static final int FOOTER_BUTTON_MIN_WIDTH = 48;

	@Unique
	private static final int FOOTER_BUTTON_GAP = 8;

	@Unique
	private static final int FOOTER_BUTTON_COUNT = 4;

	@Unique
	private PackToolbar weavepacks$toolbar;

	@Unique
	private boolean weavepacks$initialised;

	@Unique
	private Button weavepacks$applyButton;

	@Unique
	private Button weavepacks$cancelButton;

	@Unique
	private List<String> weavepacks$baselineSelected = List.of();

	@Unique
	private List<String> weavepacks$baselineUnselected = List.of();

	private PackSelectionScreenAccessor weavepacks$accessor() {
		return (PackSelectionScreenAccessor) (Object) this;
	}

	private PackSelectionModel weavepacks$model() {
		return weavepacks$accessor().weavepacks$screenModel();
	}

	private TransferableSelectionList weavepacks$availableList() {
		return weavepacks$accessor().weavepacks$screenAvailableList();
	}

	private TransferableSelectionList weavepacks$selectedList() {
		return weavepacks$accessor().weavepacks$screenSelectedList();
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void weavepacks$addToolbar(CallbackInfo ci) {
		TransferableSelectionList right = weavepacks$selectedList();
		if (right == null) {
			return;
		}

		PackSelectionState state = PackSelectionState.get();

		PackDragState.get().reset();

		if (!weavepacks$initialised) {
			state.reset();
			state.setOnChange(this::weavepacks$refreshButtons);
			state.setRefreshHook(this::weavepacks$refreshButtons);
			state.setFocusedList(right);

			weavepacks$captureBaseline();
			weavepacks$initialised = true;
		} else if (state.focusedList() == null) {
			state.setFocusedList(right);
		}

		TransferableSelectionList left = weavepacks$availableList();
		if (left != null) {
			left.setRenderSelection(false);
		}
		right.setRenderSelection(false);

		if (weavepacks$toolbar == null) {
			weavepacks$toolbar = new PackToolbar(this::weavepacks$apply);
		}

		for (PackIconButton button : weavepacks$toolbar.buttons()) {
			weavepacks$attach(button);
		}

		if (weavepacks$applyButton == null) {
			weavepacks$applyButton = new Button(0, 0, FOOTER_BUTTON_MAX_WIDTH, 20,
					Component.translatable("weavepacks.button.apply"), button -> weavepacks$commitState());
		}
		weavepacks$attach(weavepacks$applyButton);

		if (weavepacks$cancelButton == null) {
			weavepacks$cancelButton = new Button(0, 0, FOOTER_BUTTON_MAX_WIDTH, 20,
					Component.translatable("weavepacks.button.cancel"), button -> weavepacks$revertState());
		}
		weavepacks$attach(weavepacks$cancelButton);

		if (state.selectedIds().isEmpty()) {
			List<TransferableSelectionList.PackEntry> entries = right.children();
			if (!entries.isEmpty()) {
				state.selectOnly(PackIds.of(entries.get(0)));
			}
		}

		weavepacks$reposition();
	}

	@Unique
	private void weavepacks$reposition() {
		if (weavepacks$toolbar == null) {
			return;
		}
		TransferableSelectionList left = weavepacks$availableList();
		TransferableSelectionList right = weavepacks$selectedList();
		if (left == null || right == null) {
			return;
		}

		Screen screen = (Screen) (Object) this;
		int rightEdge = weavepacks$right(right);
		int marginRight = screen.width - rightEdge;

		if (marginRight >= PackToolbar.BUTTON_WIDTH + WEAVEPACKS_GAP * 2) {
			weavepacks$toolbar.layoutVertical(rightEdge + WEAVEPACKS_GAP, weavepacks$top(right) + 4);
		} else {
			int x = weavepacks$left(left);
			int maxX = screen.width - 4 - weavepacks$toolbar.width();
			if (x > maxX) {
				x = Math.max(2, maxX);
			}
			int y = Math.max(2, weavepacks$top(left) - WEAVEPACKS_TOOLBAR_MARGIN);
			weavepacks$toolbar.layoutHorizontal(x, y);
		}

		weavepacks$layoutFooter();
		weavepacks$refreshButtons();
	}

	@Unique
	private static int weavepacks$left(TransferableSelectionList list) {
		return ((AbstractSelectionListAccessor) (Object) list).weavepacks$left();
	}

	@Unique
	private static int weavepacks$top(TransferableSelectionList list) {
		return ((AbstractSelectionListAccessor) (Object) list).weavepacks$listTop();
	}

	@Unique
	private static int weavepacks$right(TransferableSelectionList list) {
		return ((AbstractSelectionListAccessor) (Object) list).weavepacks$right();
	}

	@Unique
	private void weavepacks$attach(AbstractWidget widget) {
		ScreenWidgetsAccessor screen = (ScreenWidgetsAccessor) (Object) this;
		screen.weavepacks$renderables().remove(widget);
		screen.weavepacks$children().remove(widget);
		screen.weavepacks$narratables().remove(widget);

		screen.weavepacks$renderables().add(widget);
		screen.weavepacks$children().add(widget);
		screen.weavepacks$narratables().add(widget);
	}

	@Unique
	private void weavepacks$layoutFooter() {
		if (weavepacks$applyButton == null || weavepacks$cancelButton == null) {
			return;
		}

		Button done = weavepacks$accessor().weavepacks$screenDoneButton();
		if (done == null) {
			return;
		}

		AbstractWidget openFolder = null;
		for (GuiEventListener child : ((Screen) (Object) this).children()) {
			if (!(child instanceof AbstractWidget widget)) {
				continue;
			}
			if (widget == done || widget == weavepacks$applyButton || widget == weavepacks$cancelButton) {
				continue;
			}
			if (widget instanceof Button) {
				openFolder = widget;
				break;
			}
		}
		if (openFolder == null) {
			return;
		}

		AbstractWidget[] order = {openFolder, weavepacks$cancelButton, weavepacks$applyButton, done};
		int width = weavepacks$footerButtonWidth();
		int total = width * order.length + FOOTER_BUTTON_GAP * (order.length - 1);
		int x = Math.max(4, (((Screen) (Object) this).width - total) / 2);
		int y = done.y;

		for (AbstractWidget widget : order) {
			widget.setWidth(width);
			widget.x = x;
			widget.y = y;
			x += width + FOOTER_BUTTON_GAP;
		}
	}

	@Unique
	private int weavepacks$footerButtonWidth() {
		int available = ((Screen) (Object) this).width - FOOTER_BUTTON_GAP * 2;
		int each = (available - FOOTER_BUTTON_GAP * (FOOTER_BUTTON_COUNT - 1)) / FOOTER_BUTTON_COUNT;
		return Math.max(FOOTER_BUTTON_MIN_WIDTH, Math.min(FOOTER_BUTTON_MAX_WIDTH, each));
	}

	@Unique
	private PackSelectionModelAccessor weavepacks$modelAccessor() {
		return (PackSelectionModelAccessor) weavepacks$model();
	}

	@Unique
	private void weavepacks$captureBaseline() {
		PackSelectionModelAccessor accessor = weavepacks$modelAccessor();
		if (accessor == null) {
			return;
		}
		weavepacks$baselineSelected = weavepacks$ids(accessor.weavepacks$selected());
		weavepacks$baselineUnselected = weavepacks$ids(accessor.weavepacks$unselected());
	}

	@Unique
	private static List<String> weavepacks$ids(List<Pack> packs) {
		List<String> ids = new ArrayList<>(packs.size());
		for (Pack pack : packs) {
			ids.add(pack.getId());
		}
		return List.copyOf(ids);
	}

	@Unique
	private void weavepacks$commitState() {
		PackSelectionModelAccessor accessor = weavepacks$modelAccessor();
		if (accessor == null) {
			return;
		}

		accessor.weavepacks$updateRepoSelectedList();

		Minecraft minecraft = Minecraft.getInstance();
		PackRepository repository = accessor.weavepacks$repository();
		if (repository != null && repository == minecraft.getResourcePackRepository()) {
			// 1.19.2 has no Options#updateResourcePacks: rebuild the lists and reload only when order changed
			Options options = minecraft.options;
			List<String> previous = List.copyOf(options.resourcePacks);
			options.resourcePacks.clear();
			options.incompatibleResourcePacks.clear();
			for (Pack pack : repository.getSelectedPacks()) {
				if (!pack.isFixedPosition()) {
					options.resourcePacks.add(pack.getId());
					if (!pack.getCompatibility().isCompatible()) {
						options.incompatibleResourcePacks.add(pack.getId());
					}
				}
			}
			options.save();
			if (!options.resourcePacks.equals(previous)) {
				minecraft.reloadResourcePacks();
			}
		}

		weavepacks$captureBaseline();
	}

	@Unique
	private void weavepacks$revertState() {
		PackSelectionModel model = weavepacks$model();
		PackSelectionModelAccessor accessor = weavepacks$modelAccessor();
		if (model == null || accessor == null) {
			return;
		}

		for (PackSelectionModel.Entry entry : model.getSelected().toList()) {
			if (!weavepacks$baselineSelected.contains(PackIds.id(entry)) && entry.canUnselect()) {
				entry.unselect();
			}
		}

		for (PackSelectionModel.Entry entry : model.getUnselected().toList()) {
			if (weavepacks$baselineSelected.contains(PackIds.id(entry)) && entry.canSelect()) {
				entry.select();
			}
		}

		PackReorder.apply(accessor.weavepacks$selected(), weavepacks$baselineSelected);
		PackReorder.apply(accessor.weavepacks$unselected(), weavepacks$baselineUnselected);
		accessor.weavepacks$updateRepoSelectedList();

		PackDragState.get().reset();
		PackSelectionState.get().clearSelection();
		((PackSelectionScreenInvoker) (Object) this).weavepacks$populateLists();
		weavepacks$refreshButtons();

		((PackSelectionScreen) (Object) this).onClose();
	}

	@Unique
	private List<PackSelectionModel.Entry> weavepacks$targets() {
		TransferableSelectionList list = weavepacks$targetList();
		return list == null ? List.of() : weavepacks$collectFrom(list);
	}

	@Unique
	private TransferableSelectionList weavepacks$targetList() {
		TransferableSelectionList focused = PackSelectionState.get().focusedList();
		if (focused == null) {
			return null;
		}
		if (!weavepacks$collectFrom(focused).isEmpty()) {
			return focused;
		}

		TransferableSelectionList other = focused == weavepacks$selectedList()
				? weavepacks$availableList()
				: weavepacks$selectedList();
		if (other != null && !weavepacks$collectFrom(other).isEmpty()) {
			return other;
		}
		return null;
	}

	@Unique
	private List<PackSelectionModel.Entry> weavepacks$collectFrom(TransferableSelectionList list) {
		Set<String> ids = PackSelectionState.get().selectedIds();
		if (ids.isEmpty()) {
			return List.of();
		}
		List<PackSelectionModel.Entry> targets = new ArrayList<>(ids.size());
		for (TransferableSelectionList.PackEntry entry : list.children()) {
			if (ids.contains(PackIds.of(entry))) {
				targets.add(((PackEntryAccessor) (Object) entry).weavepacks$entry());
			}
		}
		return targets;
	}

	@Unique
	private void weavepacks$refreshButtons() {
		if (weavepacks$toolbar == null) {
			return;
		}
		TransferableSelectionList list = weavepacks$targetList();
		List<PackSelectionModel.Entry> targets = list == null ? List.of() : weavepacks$collectFrom(list);
		boolean present = !targets.isEmpty();

		List<PackSelectionModel.Entry> movable = PackOrderActions.movableOnly(targets);
		boolean canUp = !movable.isEmpty() && movable.get(0).canMoveUp();
		boolean canDown = !movable.isEmpty() && movable.get(movable.size() - 1).canMoveDown();

		boolean inAvailable = present && list == weavepacks$availableList();
		boolean inSelected = present && list == weavepacks$selectedList();
		boolean canEnable = inAvailable && targets.stream().anyMatch(PackSelectionModel.Entry::canSelect);
		boolean canDisable = inSelected && targets.stream().anyMatch(PackSelectionModel.Entry::canUnselect);

		weavepacks$toolbar.button(PackToolbar.Action.TOP).active = canUp;
		weavepacks$toolbar.button(PackToolbar.Action.BOTTOM).active = canDown;
		weavepacks$toolbar.button(PackToolbar.Action.ENABLE).active = canEnable;
		weavepacks$toolbar.button(PackToolbar.Action.DISABLE).active = canDisable;
	}

	@Unique
	private void weavepacks$apply(PackToolbar.Action action) {

		if (action == PackToolbar.Action.PROFILES) {
			Minecraft.getInstance().setScreen(new ProfileScreen((PackSelectionScreen) (Object) this));
			return;
		}
		if (action == PackToolbar.Action.SAVE) {
			Minecraft.getInstance().setScreen(new SaveProfileScreen((PackSelectionScreen) (Object) this));
			return;
		}

		PackSelectionState state = PackSelectionState.get();
		TransferableSelectionList list = state.focusedList();
		List<PackSelectionModel.Entry> targets = weavepacks$targets();
		if (list == null || targets.isEmpty()) {
			return;
		}

		switch (action) {
			case TOP -> PackOrderActions.moveToTop(PackOrderActions.movableOnly(targets));
			case BOTTOM -> PackOrderActions.moveToBottom(PackOrderActions.movableOnly(targets));
			case ENABLE -> {
				for (PackSelectionModel.Entry entry : targets) {
					if (entry.canSelect()) {
						entry.select();
					}
				}
			}
			case DISABLE -> {
				for (PackSelectionModel.Entry entry : targets) {
					if (entry.canUnselect()) {
						entry.unselect();
					}
				}
			}
		}

		((PackSelectionScreenInvoker) (Object) this).weavepacks$populateLists();

		weavepacks$followSelection();

		weavepacks$refreshButtons();
	}

	@Unique
	private void weavepacks$followSelection() {
		PackSelectionState state = PackSelectionState.get();
		TransferableSelectionList available = weavepacks$availableList();
		TransferableSelectionList selected = weavepacks$selectedList();

		if (available != null && !weavepacks$collectFrom(available).isEmpty()) {
			state.setFocusedList(available);
		} else if (selected != null && !weavepacks$collectFrom(selected).isEmpty()) {
			state.setFocusedList(selected);
		}
	}
}