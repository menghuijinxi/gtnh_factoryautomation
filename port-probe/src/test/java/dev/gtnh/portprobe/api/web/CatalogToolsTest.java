package dev.gtnh.portprobe.api.web;

import static org.junit.Assert.*;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import com.google.gson.JsonObject;

public class CatalogToolsTest {

    @BeforeClass
    public static void initialize() throws Exception {
        WebPresentationTest.vanillaFluidFixture();
    }

    @After
    public void clear() {
        WebCatalog.clear();
    }

    @Test
    public void recipeBrowsingExcludesAssembledCombinationsBeforePaginationButKeepsPartsAndActualTools()
        throws Exception {
        Item tool = family("gregtech/api/items/MetaGeneratedTool");
        register(tool, 31971);
        String first = null;
        for (int material = 0; material < 150; material++) {
            ItemStack stack = new ItemStack(tool, 1, 12);
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("material", material);
            stack.setTagCompound(tag);
            WebCatalog.publish(stack);
            if (first == null) first = WebCatalog.key(stack);
        }
        ItemStack part = new ItemStack(register(new Item(), 31972)), raw = new ItemStack(register(new Item(), 31973));
        WebCatalog.publish(part);
        WebCatalog.publish(raw);
        JsonObject input = new JsonObject();
        input.addProperty("view", "recipes");
        assertEquals(
            2,
            WebCatalog.search(input)
                .get("total")
                .getAsInt());
        assertEquals(
            WebCatalog.key(part),
            WebCatalog.search(input)
                .getAsJsonArray("items")
                .get(0)
                .getAsJsonObject()
                .get("key")
                .getAsString());
        assertSame(
            tool,
            WebCatalog.stack(first)
                .getItem());
        assertEquals(
            first,
            WebCatalog.describe(first)
                .get("key")
                .getAsString());
        input.remove("view");
        assertEquals(
            152,
            WebCatalog.search(input)
                .get("total")
                .getAsInt());
        assertFalse(CatalogTools.assembled(part.getItem()));
        assertTrue(CatalogTools.assembled(family("tconstruct/library/tools/ToolCore")));
    }

    private static Item register(Item item, int id) throws Exception {
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, id, "catalog_tools:" + java.util.UUID.randomUUID(), item);
        return item;
    }

    @Test
    @SuppressWarnings("unchecked")
    public void toolCombinationsRemainQueryableFromMaterialsWithoutFillingThePublicCatalog() throws Exception {
        Item tool = register(family("gregtech/api/items/MetaGeneratedTool"), 31974);
        ItemStack material = new ItemStack(register(new Item(), 31975));
        java.lang.reflect.Field sourcesField = WebRecipes.class.getDeclaredField("sources");
        sourcesField.setAccessible(true);
        java.util.List<java.util.function.Supplier<java.util.Iterator<WebRecipes.Entry>>> sources = (java.util.List<java.util.function.Supplier<java.util.Iterator<WebRecipes.Entry>>>) sourcesField
            .get(null);
        java.util.List<java.util.function.Supplier<java.util.Iterator<WebRecipes.Entry>>> saved = new java.util.ArrayList<>(
            sources);
        try {
            sources.clear();
            java.util.List<WebRecipes.Entry> entries = new java.util.ArrayList<>();
            for (int index = 0; index < 150; index++) {
                ItemStack output = new ItemStack(tool);
                NBTTagCompound identity = new NBTTagCompound();
                identity.setInteger("material", index);
                output.setTagCompound(identity);
                entries.add(new WebRecipes.Entry() {

                    public ItemStack output() {
                        return output;
                    }

                    public Object[] itemInputs() {
                        return new Object[] { java.util.Arrays.asList(material, material.copy()) };
                    }

                    public JsonObject describe() {
                        JsonObject row = new JsonObject();
                        row.addProperty("machine", "crafting");
                        row.add("inputs", WebRecipes.ingredients(itemInputs()));
                        com.google.gson.JsonArray products = new com.google.gson.JsonArray();
                        products.add(WebCatalog.describe(output, 1));
                        row.add("outputs", products);
                        return row;
                    }
                });
            }
            WebRecipes.register(entries::iterator);
            WebRecipes.start();
            for (int tick = 0; tick < 100; tick++) WebRecipes.tick();
            assertEquals(1, WebCatalog.presentationCount());
            JsonObject input = new JsonObject();
            input.addProperty("item", WebCatalog.key(material));
            input.addProperty("mode", "uses");
            assertEquals(
                150,
                WebRecipes.query(input)
                    .get("total")
                    .getAsInt());
            input.addProperty("page", 1);
            assertEquals(
                12,
                WebRecipes.query(input)
                    .getAsJsonArray("recipes")
                    .size());
            input.remove("mode");
            input.remove("page");
            input.addProperty(
                "item",
                WebCatalog.key(
                    entries.get(149)
                        .output()));
            assertEquals(
                1,
                WebRecipes.query(input)
                    .get("total")
                    .getAsInt());
            JsonObject catalog = new JsonObject();
            catalog.addProperty("view", "recipes");
            assertEquals(
                1,
                WebCatalog.search(catalog)
                    .get("total")
                    .getAsInt());
        } finally {
            WebRecipes.clear();
            sources.clear();
            sources.addAll(saved);
        }
    }

    /** Optional tool APIs are absent headlessly; only the native inheritance boundary is relevant to this policy. */
    private static Item family(String name) throws Exception {
        ClassWriter bytes = new ClassWriter(0);
        bytes.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, name, null, "net/minecraft/item/Item", null);
        MethodVisitor constructor = bytes.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "net/minecraft/item/Item", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(1, 1);
        constructor.visitEnd();
        bytes.visitEnd();
        byte[] content = bytes.toByteArray();
        return (Item) new ClassLoader(CatalogToolsTest.class.getClassLoader()) {

            Class<?> define() {
                return defineClass(name.replace('/', '.'), content, 0, content.length);
            }
        }.define()
            .getConstructor()
            .newInstance();
    }
}
