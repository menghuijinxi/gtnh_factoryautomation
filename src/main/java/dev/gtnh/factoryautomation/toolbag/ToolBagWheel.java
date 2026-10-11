package dev.gtnh.factoryautomation.toolbag;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;

/** Screen-independent layout, shared by hit testing and drawing. Slot IDs stay stable across empty slots. */
public final class ToolBagWheel {

    public static final int PAGE_SIZE = 12;
    public static final int CENTER = -1;
    public static final int NONE = -2;
    private final List<Integer> slots = new ArrayList<>();
    private int page;

    public ToolBagWheel(ItemStack[] items) {
        for (int i = 0; i < Math.min(items.length, ToolBagContents.SIZE); i++) {
            if (items[i] != null && items[i].stackSize > 0) slots.add(i);
        }
    }

    public int pageCount() {
        return Math.max(1, (slots.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    public int page() {
        return page;
    }

    public void turn(int direction) {
        page = (page + (direction < 0 ? -1 : 1) + pageCount()) % pageCount();
    }

    public int count() {
        return Math.min(PAGE_SIZE, slots.size() - page * PAGE_SIZE);
    }

    public int slot(int segment) {
        return segment >= 0 && segment < count() ? slots.get(page * PAGE_SIZE + segment) : NONE;
    }

    public int hover(double dx, double dy, double centerRadius) {
        if (dx * dx + dy * dy <= centerRadius * centerRadius) return CENTER;
        if (count() == 0) return NONE;
        // The first segment is centered at twelve o'clock. Mouse selection remains directional beyond the ring.
        double angle = Math.atan2(dx, -dy);
        if (angle < 0) angle += Math.PI * 2;
        int segment = (int) Math.floor((angle + Math.PI / count()) / (Math.PI * 2 / count())) % count();
        return slot(segment);
    }

    public double angle(int segment) {
        return -Math.PI / 2 + segment * Math.PI * 2 / Math.max(1, count());
    }
}
