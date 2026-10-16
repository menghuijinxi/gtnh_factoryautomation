package dev.gtnh.factoryautomation.client;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.Test;

import com.google.gson.JsonObject;

public class NativeCatalogGroupTest {

    @Test
    public void nativeFiltersDetermineMembershipAcrossRegistriesAndKeepStableIdsAcrossReordering() throws Exception {
        Class<?> collapsible = Class.forName("codechicken.nei.CollapsibleItems");
        Field field = collapsible.getDeclaredField("groups");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<Object> groups = (List<Object>) field.get(null);
        List<Object> saved = new ArrayList<>(groups);
        try {
            Item first = item(31978), second = item(31979);
            Object group = group(stack -> stack.getItemDamage() % 2 == 0, "even-native-filter", "\u540c\u7c7b");
            groups.clear();
            groups.add(group);
            collapsible.getMethod("clearCache")
                .invoke(null);
            JsonObject descriptor = new JsonObject();
            descriptor.addProperty("registry", Item.itemRegistry.getNameForObject(first));
            descriptor.addProperty("meta", 2);
            NativePresentationText presentation = new NativePresentationText(descriptor);
            assertFalse(presentation.data.groupId.isEmpty());
            assertEquals("\u540c\u7c7b", presentation.data.groupName);
            NativeCatalogGroup other = NativeCatalogGroup.find(new ItemStack(second, 1, 4), null);
            assertNotNull(other);
            assertEquals(presentation.data.groupId, other.id);
            assertNull(NativeCatalogGroup.find(new ItemStack(first, 1, 3), null));
            groups.add(0, group(stack -> false, "another-native-filter", ""));
            collapsible.getMethod("clearCache")
                .invoke(null);
            assertEquals(presentation.data.groupId, NativeCatalogGroup.find(new ItemStack(first, 1, 2), null).id);
        } finally {
            groups.clear();
            groups.addAll(saved);
            collapsible.getMethod("clearCache")
                .invoke(null);
        }
    }

    private Item item(int id) throws Exception {
        Item item = new Item() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                return "Native variant " + stack.getItemDamage();
            }
        }.setHasSubtypes(true);
        java.lang.reflect.Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, id, "native_group:variant_" + UUID.randomUUID(), item);
        return item;
    }

    private Object group(java.util.function.Predicate<ItemStack> predicate, String guid, String name) throws Exception {
        Class<?> type = Class.forName("codechicken.nei.CollapsibleItems$GroupItem");
        java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object group = constructor.newInstance();
        Class<?> filter = Class.forName("codechicken.nei.api.ItemFilter");
        Object matches = Proxy.newProxyInstance(
            filter.getClassLoader(),
            new Class<?>[] { filter },
            (proxy, method, args) -> predicate.test((ItemStack) args[0]));
        java.lang.reflect.Method setFilter = type.getMethod("setFilter", filter, String.class);
        setFilter.setAccessible(true);
        setFilter.invoke(group, matches, guid);
        Field displayName = type.getField("displayName");
        displayName.setAccessible(true);
        displayName.set(group, name);
        return group;
    }
}
