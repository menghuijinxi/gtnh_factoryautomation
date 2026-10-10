package dev.gtnh.factoryautomation.gui;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

import org.junit.Test;

import dev.gtnh.factoryautomation.ae.ItemCategory;

public class GuiCategoryCardTest {

    @Test
    public void eachClickMovesOnePageAndBothDirectionsWrapWithoutReplacingButtons() throws Exception {
        ContainerCategoryCard container = new ContainerCategoryCard();
        int selected = ItemCategory.SWORD.bit() | ItemCategory.DUST_SMALL.bit()
            | ItemCategory.GEM_CRUSHED_PURIFIED.bit();
        container.updateProgressBar(0, (short) selected);
        container.updateProgressBar(1, (short) (selected >>> 16));
        GuiCategoryCard gui = new GuiCategoryCard(container);
        gui.createButtons();
        Field field = GuiScreen.class.getDeclaredField("buttonList");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<GuiButton> buttons = (List<GuiButton>) field.get(gui);
        List<GuiButton> initial = new ArrayList<>(buttons);
        assertPage(buttons, 0);
        int pages = (ItemCategory.SELECTABLE.size() + 9) / 10;
        for (int click = 1; click <= pages; click++) {
            click(gui, buttons, 200);
            assertPage(buttons, (pages - click) % pages);
            assertEquals(initial, buttons);
        }
        for (int click = 1; click <= pages; click++) {
            click(gui, buttons, 201);
            assertPage(buttons, click % pages);
            assertEquals(initial, buttons);
        }
        assertEquals(selected, container.selected());
        for (GuiButton button : buttons)
            assertTrue(button.id != 100 && button.id != 101 && button.id != ItemCategory.DUST_NORMAL.ordinal());
    }

    private static void click(GuiCategoryCard gui, List<GuiButton> buttons, int id) {
        GuiButton target = buttons.stream()
            .filter(button -> button.id == id)
            .findFirst()
            .get();
        int x = target.xPosition + 1;
        int y = target.yPosition + 1;
        int actions = 0;
        // Reproduce GuiScreen's indexed iteration: it continues after actionPerformed returns.
        for (int i = 0; i < buttons.size(); i++) {
            GuiButton button = buttons.get(i);
            if (button.mousePressed(null, x, y)) {
                gui.actionPerformed(button);
                actions++;
            }
        }
        assertEquals("One mouse click must trigger only one action", 1, actions);
    }

    private static void assertPage(List<GuiButton> buttons, int page) {
        int visible = 0;
        for (GuiButton button : buttons) {
            if (button.id >= ItemCategory.values().length) continue;
            int position = ItemCategory.SELECTABLE.indexOf(ItemCategory.values()[button.id]);
            assertTrue(position >= 0);
            assertEquals(position / 10 == page, button.visible);
            if (button.visible) visible++;
        }
        assertEquals(Math.min(10, ItemCategory.SELECTABLE.size() - page * 10), visible);
    }
}
