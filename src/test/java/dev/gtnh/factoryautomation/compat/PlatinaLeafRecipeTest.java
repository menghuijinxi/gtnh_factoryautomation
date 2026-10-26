package dev.gtnh.factoryautomation.compat;

import java.lang.reflect.Field;
import java.util.Collections;

import org.junit.Test;

import cpw.mods.fml.common.Loader;

public class PlatinaLeafRecipeTest {

    @Test
    public void missingOptionalModsDoNotLoadTheirClassesOrTouchRecipes() throws Exception {
        Field singleton = Loader.class.getDeclaredField("instance");
        singleton.setAccessible(true);
        Object previous = singleton.get(null);
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field instance = unsafe.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        Loader loader = (Loader) unsafe.getMethod("allocateInstance", Class.class)
            .invoke(instance.get(null), Loader.class);
        Field mods = Loader.class.getDeclaredField("namedMods");
        mods.setAccessible(true);
        mods.set(loader, Collections.emptyMap());
        try {
            singleton.set(null, loader);
            // Neither TST nor CropsNH is on this runtime classpath. No game/bootstrap registries are initialized.
            PlatinaLeafRecipe.register();
        } finally {
            singleton.set(null, previous);
        }
    }
}
