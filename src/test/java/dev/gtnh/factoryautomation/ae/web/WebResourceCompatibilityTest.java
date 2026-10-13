package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.Test;

import com.google.gson.JsonObject;

import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebResources;
import dev.gtnh.portprobe.catalog.AppliedEnergisticsWeb;
import dev.gtnh.portprobe.catalog.GregTechWeb;

/** Real baseline JAR assets, with no world, OpenGL, atlas registration or game client export. */
public class WebResourceCompatibilityTest {

    @Test
    public void realJarVariantsCellsWiresCasingsAndBorrowedFluidTexturesRenderHeadlessly() throws Exception {
        Path mods = Paths.get("D:/Game/PrismLauncher/instances/GT_New_Horizons_2.9.0-RC-1_Java_17-26/.minecraft/mods");
        org.junit.Assume.assumeTrue(Files.isRegularFile(mods.resolve("gregtech-5.09.54.183.jar")));
        ToolBagTestItems.initializeVanillaHelper();
        java.lang.reflect.Field loaderField = cpw.mods.fml.common.Loader.class.getDeclaredField("instance");
        loaderField.setAccessible(true);
        Object oldLoader = loaderField.get(null);
        if (oldLoader == null) loaderField.set(null, allocate(cpw.mods.fml.common.Loader.class));
        Object oldWater = net.minecraft.init.Blocks.water, oldLava = net.minecraft.init.Blocks.lava;
        if (oldWater == null) setBlock(
            "water",
            new net.minecraft.block.Block(net.minecraft.block.material.Material.water) {}.setBlockName("water"));
        if (oldLava == null) setBlock(
            "lava",
            new net.minecraft.block.Block(net.minecraft.block.material.Material.lava) {}.setBlockName("lava"));
        WebResources.close();
        WebCatalog.clear();
        try {
            java.lang.reflect.Method index = WebResources.class
                .getDeclaredMethod("indexSources", java.util.List.class, long.class);
            index.setAccessible(true);
            index.invoke(
                null,
                Arrays.asList(
                    mods.resolve("gregtech-5.09.54.183.jar"),
                    mods.resolve("Galacticraft-3.4.34-GTNH.jar"),
                    mods.resolve("ae2fc-1.5.110-gtnh.jar")),
                ((Number) WebCatalog.field(WebResources.class, WebResources.class, "generation")).longValue());
            assertEquals("铁锭", WebResources.name("item.ingotIron", "Iron Ingot"));
            assertEquals("石头", WebResources.name("tile.stone", "Stone"));
            AppliedEnergisticsWeb.register();
            Item engine = new Item() {

                @Override
                public String getUnlocalizedName(ItemStack stack) {
                    return "item.engine.tier1engine";
                }
            }.setTextureName("galacticraftcore:engine");
            register(engine, "GalacticraftCore:item.engine", 24001);
            JsonObject engineRow = WebCatalog.describe(new ItemStack(engine), 1);
            WebResources.Sprite engineSprite = WebCatalog.sprite(
                engineRow.get("key")
                    .getAsString());
            assertEquals("assets/galacticraftcore/textures/items/engine.tier1engine.png", engineSprite.base);
            assertEquals(
                "1阶火箭引擎",
                engineRow.get("name")
                    .getAsString());
            Item cell = new Item().setUnlocalizedName("ItemBasicFluidStorageCell.16k");
            register(cell, "ae2fc:fluid_storage16", 24002);
            JsonObject cellRow = WebCatalog.describe(new ItemStack(cell), 1);
            assertEquals(
                "16k-ME流体存储元件",
                cellRow.get("name")
                    .getAsString());
            WebResources.Sprite cellSprite = WebCatalog.sprite(
                cellRow.get("key")
                    .getAsString());
            assertEquals("assets/ae2fc/textures/items/fluid_storage.16.png", cellSprite.base);
            WebResources.Sprite casing = GregTechWeb
                .sprite(gregtech.api.enums.Textures.BlockIcons.MACHINECASINGS_SIDE[6], null, true);
            assertNotNull(casing);
            assertTrue(WebResources.contains(casing.base));
            WebResources.Sprite wire = GregTechWeb.sprite(
                gregtech.api.enums.TextureSet.SET_METALLIC.mTextures[gregtech.api.enums.MaterialIconRegistry.IconType.WIRE
                    .ordinal()],
                new short[] { 184, 115, 51, 0 },
                true);
            assertNotNull(wire);
            assertTrue(WebResources.contains(wire.base) || WebResources.contains(wire.fallback));
            Fluid baseFluid = (Fluid) new gregtech.common.fluid.GTFluidBuilder("webtest_base")
                .withTextureName("autogenerated")
                .withStateAndTemperature(gregtech.api.enums.FluidState.LIQUID, 300)
                .build();
            Fluid fluid = (Fluid) new gregtech.common.fluid.GTFluidBuilder("webtest_borrowed").withIconsFrom(baseFluid)
                .withColorRGBA(new short[] { 64, 160, 255, 0 })
                .withStateAndTemperature(gregtech.api.enums.FluidState.LIQUID, 300)
                .build();
            FluidRegistry.registerFluid(fluid);
            JsonObject fluidRow = WebCatalog.describe(new FluidStack(fluid, 1000), 9876543210L);
            assertEquals(
                "9876543210",
                fluidRow.get("count")
                    .getAsString());
            String fluidHash = fluidRow.get("icon")
                .getAsString()
                .substring("/api/v1/icons/".length(), "/api/v1/icons/".length() + 64);
            WebResources.Sprite fluidSprite = WebCatalog.sprite(fluidHash);
            assertEquals("assets/gregtech/textures/blocks/fluids/fluid.autogenerated.png", fluidSprite.base);
            assertEquals(0x40a0ff, fluidSprite.color);
            fluidRow.addProperty("private_mutation", true);
            JsonObject cachedFluid = WebCatalog.describe(new FluidStack(fluid, 1000), 42);
            assertEquals(
                "42",
                cachedFluid.get("count")
                    .getAsString());
            assertFalse(cachedFluid.has("private_mutation"));
            Item drop = new com.glodblock.github.common.item.ItemFluidDrop();
            register(drop, "ae2fc:fluid_drop", 24003);
            ItemStack dropStack = new ItemStack(drop, 1000);
            net.minecraft.nbt.NBTTagCompound dropTag = new net.minecraft.nbt.NBTTagCompound();
            dropTag.setString("Fluid", fluid.getName());
            dropStack.setTagCompound(dropTag);
            JsonObject dropRow = WebCatalog.describe(dropStack, 5000);
            assertTrue(
                dropRow.get("fluid")
                    .getAsBoolean());
            assertEquals(fluidRow.get("name"), dropRow.get("name"));
            assertEquals(
                "5000",
                dropRow.get("count")
                    .getAsString());
            WebResources.Sprite dropSprite = WebCatalog.sprite(
                dropRow.get("key")
                    .getAsString());
            assertEquals(fluidSprite.base, dropSprite.base);
            assertEquals(fluidSprite.color, dropSprite.color);
            java.lang.reflect.Method png = WebResources.class.getDeclaredMethod("png", WebResources.Sprite.class);
            png.setAccessible(true);
            Path output = Paths.get("build/verification");
            Files.createDirectories(output);
            WebResources.Sprite luv = cable(gregtech.api.enums.TextureSet.SET_SHINY, 0x994c00, .625F, false);
            WebResources.Sprite naquadah = cable(gregtech.api.enums.TextureSet.SET_METALLIC, 0x323232, .625F, false);
            WebResources.Sprite insulated = cable(gregtech.api.enums.TextureSet.SET_METALLIC, 0xb87333, .375F, true);
            assertTrue(luv.pipe);
            assertEquals(.625, luv.thickness, 0);
            assertNull(luv.side);
            assertTrue(insulated.side.endsWith("INSULATION_FULL.png"));
            assertTrue(insulated.overlay.endsWith("INSULATION_SMALL.png"));
            for (WebResources.Sprite sprite : Arrays.asList(luv, naquadah, insulated)) {
                assertTrue(WebResources.contains(sprite.base) || WebResources.contains(sprite.fallback));
                java.awt.image.BufferedImage icon = javax.imageio.ImageIO
                    .read(new java.io.ByteArrayInputStream((byte[]) png.invoke(null, sprite)));
                assertEquals(128, icon.getWidth());
                assertEquals(128, icon.getHeight());
            }
            Files.write(output.resolve("wire-12x-luv.png"), (byte[]) png.invoke(null, luv));
            Files.write(output.resolve("wire-12x-naquadah.png"), (byte[]) png.invoke(null, naquadah));
            Files.write(output.resolve("cable-2x-copper.png"), (byte[]) png.invoke(null, insulated));
            int n = 0;
            for (WebResources.Sprite sprite : Arrays.asList(engineSprite, cellSprite, casing, wire, fluidSprite)) {
                byte[] bytes = (byte[]) png.invoke(null, sprite);
                assertTrue(bytes.length > 200);
                Files.write(output.resolve("compat-icon-" + (n++) + ".png"), bytes);
            }
        } finally {
            WebResources.close();
            WebCatalog.clear();
            loaderField.set(null, oldLoader);
            setBlock("water", oldWater);
            setBlock("lava", oldLava);
        }
    }

    private static WebResources.Sprite cable(gregtech.api.enums.TextureSet texture, int color, float thickness,
        boolean insulated) throws Exception {
        // Native MTECable fields, using the material texture/color definitions from the target GT version.
        gregtech.api.enums.Materials material = (gregtech.api.enums.Materials) allocate(
            gregtech.api.enums.Materials.class);
        java.lang.reflect.Field rgba = gregtech.api.enums.Materials.class.getField("mRGBa");
        rgba.setAccessible(true);
        rgba.set(
            material,
            new short[] { (short) (color >> 16 & 255), (short) (color >> 8 & 255), (short) (color & 255), 0 });
        material.mIconSet = texture;
        Class<?> type = gregtech.api.metatileentity.implementations.MTECable.class;
        gregtech.api.metatileentity.implementations.MTECable cable = (gregtech.api.metatileentity.implementations.MTECable) allocate(
            type);
        setField(type, cable, "mMaterial", material);
        setField(type, cable, "mThickNess", thickness);
        setField(type, cable, "mInsulated", insulated);
        short[] insulation = gregtech.api.enums.Dyes.CABLE_INSULATION.getRGBA();
        short[] previous = insulation.clone();
        try {
            // Simulate the native default client color config in this headless fixture.
            if (insulated) insulation[0] = insulation[1] = insulation[2] = 64;
            return GregTechWeb.cableSprite(cable);
        } finally {
            System.arraycopy(previous, 0, insulation, 0, insulation.length);
        }
    }

    private static void setField(Class<?> type, Object target, String name, Object value) throws Exception {
        java.lang.reflect.Field field = type.getField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object allocate(Class<?> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return unsafe.getMethod("allocateInstance", Class.class)
            .invoke(field.get(null), type);
    }

    private static void setBlock(String name, Object value) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Object instance = field.get(null);
        java.lang.reflect.Field target = net.minecraft.init.Blocks.class.getDeclaredField(name);
        Object base = unsafe.getMethod("staticFieldBase", java.lang.reflect.Field.class)
            .invoke(instance, target);
        long offset = (Long) unsafe.getMethod("staticFieldOffset", java.lang.reflect.Field.class)
            .invoke(instance, target);
        unsafe.getMethod("putObject", Object.class, long.class, Object.class)
            .invoke(instance, base, offset, value);
    }

    private static void register(Item item, String name, int id) throws Exception {
        java.lang.reflect.Method method = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        method.setAccessible(true);
        method.invoke(Item.itemRegistry, id, name, item);
    }

}
