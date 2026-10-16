package dev.gtnh.portprobe.api.web;

import net.minecraft.item.Item;

/** Material combinations belong in recipe results, not in the material browsing index. */
final class CatalogTools {

    private static final ClassValue<Boolean> assembled = new ClassValue<Boolean>() {

        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> parent = type; parent != null; parent = parent.getSuperclass()) {
                String name = parent.getName();
                if (name.equals("gregtech.api.items.MetaGeneratedTool")
                    || name.equals("tconstruct.library.tools.ToolCore")) return true;
            }
            return false;
        }
    };

    private static final ClassValue<java.lang.reflect.Method> stats = new ClassValue<java.lang.reflect.Method>() {

        @Override
        protected java.lang.reflect.Method computeValue(Class<?> type) {
            try {
                return type.getMethod("getToolStats", net.minecraft.item.ItemStack.class);
            } catch (NoSuchMethodException unavailable) {
                return null;
            }
        }
    };

    static boolean assembled(Item item) {
        return item != null && assembled.get(item.getClass());
    }

    static boolean assembled(net.minecraft.item.ItemStack stack) {
        Item item = stack.getItem();
        if (!assembled(item)) return false;
        java.lang.reflect.Method method = stats.get(item.getClass());
        if (method != null) try {
            Object tool = method.invoke(item, stack);
            // GT rotors share the tool item class but are machine parts.
            if (tool != null && tool.getClass()
                .getName()
                .equals("gregtech.common.tools.ToolTurbine")) return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // Keep optional integrations out of the standalone mod's class linkage.
        }
        return true;
    }

    private CatalogTools() {}
}
