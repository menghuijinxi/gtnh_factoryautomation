package dev.gtnh.portprobe.api.web;

import static org.junit.Assert.*;

import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

public class WebCatalogSearchTest {

    @BeforeClass
    public static void fluids() throws Exception {
        WebPresentationTest.vanillaFluidFixture();
    }

    @After
    public void clear() {
        WebCatalog.clear();
    }

    @Test
    public void exactGasNamePrecedesHundredsOfContainingItemNamesBeforePagination() throws Exception {
        Item compound = new Item() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                return "\u6c1f\u5316\u94a0\u7c89 " + stack.getItemDamage();
            }
        }.setHasSubtypes(true);
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 31986, "gas_search:compound_" + UUID.randomUUID(), compound);
        for (int i = 0; i < 420; i++) WebCatalog.key(new ItemStack(compound, 1, i));
        Fluid gas = new Fluid("fluorine_catalog_" + UUID.randomUUID()) {

            @Override
            public String getLocalizedName(FluidStack stack) {
                return "\u6c1f";
            }
        }.setGaseous(true);
        FluidRegistry.registerFluid(gas);
        String key = WebCatalog.key(new FluidStack(gas, 1000));
        for (int limit : new int[] { 12, 60 }) {
            JsonObject input = new JsonObject();
            input.addProperty("type", "all");
            input.addProperty("limit", Integer.toString(limit));
            input.addProperty("q", "\u6c1f");
            JsonObject search = WebCatalog.search(input);
            assertEquals(
                421,
                search.get("total")
                    .getAsInt());
            JsonArray first = search.getAsJsonArray("items");
            assertEquals(
                "An exact gas name must be on the first page",
                key,
                first.get(0)
                    .getAsJsonObject()
                    .get("presentationKey")
                    .getAsString());
            assertEquals(limit, first.size());
            input.addProperty("page", "1");
            JsonArray second = WebCatalog.search(input)
                .getAsJsonArray("items");
            assertEquals(limit, second.size());
            assertEquals(
                limit - 1,
                second.get(0)
                    .getAsJsonObject()
                    .get("meta")
                    .getAsInt());
            input.addProperty("page", "0");
            input.addProperty("type", "item");
            assertEquals(
                420,
                WebCatalog.search(input)
                    .get("total")
                    .getAsInt());
            assertFalse(
                WebCatalog.search(input)
                    .getAsJsonArray("items")
                    .get(0)
                    .getAsJsonObject()
                    .has("fluid"));
            input.addProperty("type", "all");
            input.addProperty("q", "fluorine");
            assertEquals(
                1,
                WebCatalog.search(input)
                    .get("total")
                    .getAsInt());
        }
    }
}
