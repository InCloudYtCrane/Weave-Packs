package cn.ataraxia.weavepacks.client.ui;

public final class PackDragState {

	private static final int THRESHOLD = 4;

	private static final PackDragState INSTANCE = new PackDragState();

	public static PackDragState get() {
		return INSTANCE;
	}

	private Object list;
	private String packId;
	private int fromIndex;
	private int anchorTop;
	private int rowHeight = 1;
	private double pressY;
	private boolean dragging;
	private int slot;

	private PackDragState() {
	}

	public void begin(Object list, String packId, int index, int rowTop, int rowHeight, double mouseY) {
		this.list = list;
		this.packId = packId;
		this.fromIndex = index;
		this.anchorTop = rowTop;
		this.rowHeight = Math.max(1, rowHeight);
		this.pressY = mouseY;
		this.dragging = false;
		this.slot = index;
	}

	public void reset() {
		list = null;
		packId = null;
		fromIndex = 0;
		anchorTop = 0;
		rowHeight = 1;
		pressY = 0;
		dragging = false;
		slot = 0;
	}

	public boolean isPendingOn(Object candidate) {
		return list != null && list == candidate && packId != null;
	}

	public boolean isDragging() {
		return dragging;
	}

	public boolean isDraggingOn(Object candidate) {
		return dragging && isPendingOn(candidate);
	}

	public String packId() {
		return packId;
	}

	public int fromIndex() {
		return fromIndex;
	}

	public int slot() {
		return slot;
	}

	public int targetIndex() {
		return slot > fromIndex ? slot - 1 : slot;
	}

	public boolean update(double mouseY, int rowCount, double minY, double maxY) {
		if (packId == null) {
			return false;
		}
		if (!dragging) {
			if (Math.abs(mouseY - pressY) < THRESHOLD) {
				return false;
			}
			dragging = true;
		}
		slot = computeSlot(mouseY, rowCount, minY, maxY);
		return true;
	}

	private int computeSlot(double mouseY, int rowCount, double minY, double maxY) {
		if (rowCount <= 1) {
			return 0;
		}
		double y = Math.max(minY, Math.min(maxY, mouseY));
		double relative = y - anchorTop;

		int hovered = fromIndex + (int) Math.floor(relative / rowHeight);
		hovered = Math.max(0, Math.min(rowCount - 1, hovered));

		double offsetInsideRow = relative - (hovered - fromIndex) * rowHeight;
		return hovered + (offsetInsideRow > rowHeight / 2.0 ? 1 : 0);
	}

	public int finish() {
		int result = dragging ? slot : -1;
		reset();
		return result;
	}
}
