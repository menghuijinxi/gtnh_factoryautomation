package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import com.google.gson.JsonObject;

import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebRecipes;
import thaumcraft.api.aspects.Aspect;
import thaumicenergistics.common.storage.AEEssentiaStack;
import thaumicenergistics.common.storage.AEEssentiaStackType;

/** Use the exact installed addon's stack and registered NBT loader, without initializing the modpack. */
public class AeWebResourcesTest {

    private static IAEStackType<?> previous;

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
        previous = AEStackTypeRegistry.getType("essentia");
        AEStackTypeRegistry.register(AEEssentiaStackType.ESSENTIA_STACK_TYPE);
    }

    @AfterClass
    public static void restore() throws Exception {
        registry().remove("essentia");
        if (previous != null) AEStackTypeRegistry.register(previous);
        AeWebPlanTest.restoreVanilla();
    }

    @After
    public void clear() {
        WebCatalog.clear();
    }

    @Test
    public void essentiaKeepsItsNativeTypeAndStableIdentityAcrossInventoryAndCraftingCounts() throws Exception {
        AEEssentiaStack air = new AEEssentiaStack(Aspect.AIR, 12345);
        air.setCraftable(true)
            .setCountRequestable(64)
            .setCountRequestableCrafts(8)
            .setUsedPercent(12.5f);
        JsonObject row = AeWebServer.describe(air, air.getStackSize());
        String key = row.get("key")
            .getAsString();
        assertEquals(
            "essentia",
            row.get("resourceType")
                .getAsString());
        assertEquals(
            "12345",
            row.get("count")
                .getAsString());
        assertFalse(row.has("fluid"));
        assertFalse(row.has("meta"));
        assertEquals(
            air.getDisplayName(),
            row.get("name")
                .getAsString());
        assertEquals(
            key,
            AeWebServer.describe(new AEEssentiaStack(Aspect.AIR, 0), 0)
                .get("key")
                .getAsString());
        assertNotEquals(
            key,
            AeWebServer.describe(new AEEssentiaStack(Aspect.FIRE, 1), 1)
                .get("key")
                .getAsString());
        assertEquals(12345, air.getStackSize());
        assertTrue(air.isCraftable());
        assertEquals(64, air.getCountRequestable());
        assertEquals(8, air.getCountRequestableCrafts());
        assertEquals(12.5f, air.getUsedPercent(), 0);
        JsonObject descriptor = WebCatalog.presentationTask(key);
        assertTrue(
            descriptor.get("aeResource")
                .getAsBoolean());
        NBTTagCompound identity = CompressedStreamTools.func_152457_a(
            java.util.Base64.getDecoder()
                .decode(
                    descriptor.get("nbt")
                        .getAsString()),
            new NBTSizeTracker(1048576));
        AEEssentiaStack restored = (AEEssentiaStack) IAEStack.fromNBTGeneric(identity);
        assertSame(Aspect.AIR, restored.getAspect());
        assertEquals(1, restored.getStackSize());
        assertFalse(restored.isCraftable());
        assertEquals(0, restored.getCountRequestable());
        AEEssentiaStack request = (AEEssentiaStack) AeWebResources.stack(key);
        assertSame(Aspect.AIR, request.getAspect());
        request.setStackSize(99);
        assertEquals(
            1,
            AeWebResources.stack(key)
                .getStackSize());
    }

    @Test
    public void nativeResourcesAppearOnlyInTheFullCatalogAndRecipeLookupDoesNotTreatThemAsItems() {
        JsonObject row = AeWebServer.describe(new AEEssentiaStack(Aspect.AIR, 80), 80);
        String key = row.get("key")
            .getAsString();
        JsonObject parameters = new JsonObject();
        parameters.addProperty("q", "aer");
        assertEquals(
            0,
            WebCatalog.search(parameters)
                .get("total")
                .getAsInt());
        parameters.addProperty("type", "all");
        assertEquals(
            1,
            WebCatalog.search(parameters)
                .get("total")
                .getAsInt());
        parameters = new JsonObject();
        parameters.addProperty("item", key);
        assertEquals(
            0,
            WebRecipes.query(parameters)
                .get("total")
                .getAsInt());
        assertTrue(WebCatalog.presentationPublic(key));
    }

    @SuppressWarnings("unchecked")
    private static java.util.Map<String, IAEStackType<?>> registry() throws Exception {
        java.lang.reflect.Field field = AEStackTypeRegistry.class.getDeclaredField("registry");
        field.setAccessible(true);
        return (java.util.Map<String, IAEStackType<?>>) field.get(null);
    }
}
