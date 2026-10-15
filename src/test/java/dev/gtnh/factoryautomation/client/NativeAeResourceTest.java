package dev.gtnh.factoryautomation.client;

import static org.junit.Assert.*;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import com.google.gson.JsonObject;

import appeng.api.storage.data.AEStackTypeRegistry;
import appeng.api.storage.data.IAEStackType;
import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;
import thaumcraft.api.aspects.Aspect;
import thaumicenergistics.common.storage.AEEssentiaStack;
import thaumicenergistics.common.storage.AEEssentiaStackType;

/** A real addon resource reaches the production text/render dispatch without a fake item or fluid. */
public class NativeAeResourceTest {

    private static IAEStackType<?> previous;

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
        previous = AEStackTypeRegistry.getType("essentia");
        AEStackTypeRegistry.register(AEEssentiaStackType.ESSENTIA_STACK_TYPE);
    }

    @AfterClass
    public static void restore() throws Exception {
        java.lang.reflect.Field field = AEStackTypeRegistry.class.getDeclaredField("registry");
        field.setAccessible(true);
        ((java.util.Map<?, ?>) field.get(null)).remove("essentia");
        if (previous != null) AEStackTypeRegistry.register(previous);
        AeWebPlanTest.restoreVanilla();
    }

    @Test
    public void resourceDescriptorSelectsTheNativeRendererAndModLocalizedName() throws Exception {
        AEEssentiaStack air = new AEEssentiaStack(Aspect.AIR, 1);
        NBTTagCompound tag = air.toNBTGeneric();
        NativeAeResource restored = new NativeAeResource(tag);
        assertSame(Aspect.AIR, ((AEEssentiaStack) restored.stack).getAspect());
        JsonObject descriptor = new JsonObject();
        descriptor.addProperty("aeResource", true);
        descriptor.addProperty(
            "nbt",
            java.util.Base64.getEncoder()
                .encodeToString(CompressedStreamTools.compress(tag)));
        NativePresentationText text = new NativePresentationText(descriptor);
        assertEquals(air.getDisplayName(), text.data.name);
        assertNotNull("Render dispatch must call the mod's drawInGui", text.resourceDraw);
        assertNull(text.fluid);
        assertNull(text.category);
    }

    @Test(expected = IllegalArgumentException.class)
    public void anUnavailableResourceTypeCannotBecomeAnUnrelatedItem() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("StackType", "not_installed");
        new NativeAeResource(tag);
    }
}
