package cn.ataraxia.weavepacks.client.ui;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class PackToolbar {

	public static final int BUTTON_WIDTH = 20;
	public static final int BUTTON_HEIGHT = 20;

	public static final int GAP = 2;

	public static final int GROUP_GAP = 6;

	public enum Action {
		TOP("weavepacks.action.move_top"),
		BOTTOM("weavepacks.action.move_bottom"),
		ENABLE("weavepacks.action.enable"),
		DISABLE("weavepacks.action.disable"),
		PROFILES("weavepacks.button.profiles"),
		SAVE("weavepacks.profile.save_button");

		private final String translationKey;

		Action(String translationKey) {
			this.translationKey = translationKey;
		}

		public String translationKey() {
			return translationKey;
		}

		public boolean startsGroup() {
			return this == ENABLE || this == PROFILES;
		}
	}

	private final List<PackIconButton> buttons = new ArrayList<>();

	public PackToolbar(Consumer<Action> onAction) {
		for (Action action : Action.values()) {
			buttons.add(new PackIconButton(action,
					Component.translatable(action.translationKey()),
					onAction));
		}
	}

	public List<PackIconButton> buttons() {
		return List.copyOf(buttons);
	}

	public PackIconButton button(Action action) {
		return buttons.get(action.ordinal());
	}

	public void layoutHorizontal(int x, int y) {
		int cursor = x;
		for (PackIconButton button : buttons) {
			if (button.action().startsGroup()) {
				cursor += GROUP_GAP;
			}
			button.setX(cursor);
			button.setY(y);
			cursor += BUTTON_WIDTH + GAP;
		}
	}

	public void layoutVertical(int x, int y) {
		int cursor = y;
		for (PackIconButton button : buttons) {
			if (button.action().startsGroup()) {
				cursor += GROUP_GAP;
			}
			button.setX(x);
			button.setY(cursor);
			cursor += BUTTON_HEIGHT + GAP;
		}
	}

	public int width() {
		return buttons.size() * BUTTON_WIDTH + (buttons.size() - 1) * GAP + groupGaps() * GROUP_GAP;
	}

	public int height() {
		return buttons.size() * BUTTON_HEIGHT + (buttons.size() - 1) * GAP + groupGaps() * GROUP_GAP;
	}

	private int groupGaps() {
		int groups = 0;
		for (PackIconButton button : buttons) {
			if (button.action().startsGroup()) {
				groups++;
			}
		}
		return groups;
	}
}
