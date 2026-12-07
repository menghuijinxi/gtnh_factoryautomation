package dev.gtnh.factoryautomation.compat;

import java.lang.reflect.Method;
import java.util.Set;

/** Converts legacy BartWorks blueprint settings to GT 277 block metadata. */
public final class Gtnh292BlueprintMetadata {
    private Gtnh292BlueprintMetadata() {}

    private static Method method(Class<?> owner, String mcp, String srg, Class<?>... args) throws Exception {
        try { return owner.getMethod(mcp, args); }
        catch (NoSuchMethodException error) { return owner.getMethod(srg, args); }
    }

    public static int migrate(String blockId, int metadata, Object material, Object copiedSettings) {
        try {
            Class<?> nbt = copiedSettings.getClass();
            String adapter = (String) method(nbt, "getString", "func_74779_i", String.class).invoke(copiedSettings, "adapter");
            if (!"bartworksCasing".equals(adapter)) return metadata;
            Class<?> blockClass = Class.forName("net.minecraft.block.Block");
            Object registry;
            try { registry = blockClass.getField("blockRegistry").get(null); }
            catch (NoSuchFieldException error) { registry = blockClass.getField("field_149771_c").get(null); }
            Object block = method(registry.getClass(), "getObject", "func_82594_a", String.class).invoke(registry, blockId);
            Set<?> keys = (Set<?>) method(nbt, "func_150296_c", "func_150296_c").invoke(copiedSettings);
            if (block == null || !block.getClass().getName().equals("bartworks.system.material.BWMetaGeneratedBlocksCasing")
                || keys.size() != 2 || material == null) throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
            int id = ((Number) method(nbt, "getShort", "func_74765_d", String.class).invoke(copiedSettings, "material")).intValue();
            int itemId = ((Number) method(material.getClass(), "getItemDamage", "func_77960_j").invoke(material)).intValue();
            Class<?> itemClass = Class.forName("net.minecraft.item.Item");
            Object expectedItem = method(itemClass, "getItemFromBlock", "func_150898_a", blockClass).invoke(null, block);
            Object actualItem = method(material.getClass(), "getItem", "func_77973_b").invoke(material);
            if (id <= 0 || id != itemId || actualItem != expectedItem) throw new IllegalArgumentException("factoryautomation.blueprint.invalid");
            Method remove = method(nbt, "removeTag", "func_82580_o", String.class);
            remove.invoke(copiedSettings, "adapter");
            remove.invoke(copiedSettings, "material");
            return id;
        } catch (RuntimeException error) {
            throw error;
        } catch (Exception error) {
            throw new IllegalArgumentException("factoryautomation.blueprint.invalid", error);
        }
    }
}
