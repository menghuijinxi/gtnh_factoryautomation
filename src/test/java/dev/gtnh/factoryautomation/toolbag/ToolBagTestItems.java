package dev.gtnh.factoryautomation.toolbag;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.inventory.Container;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;

import dev.gtnh.factoryautomation.FactoryAutomation;
import dev.gtnh.factoryautomation.item.ToolBagItem;

public final class ToolBagTestItems {

    private static final AtomicInteger IDS = new AtomicInteger(22000);
    private static ToolBagItem bag;

    private ToolBagTestItems() {}

    public static void initializeVanillaHelper() throws ReflectiveOperationException {
        // EntityPlayer loads Items before a real game bootstrap. Match the existing headless material fixtures first.
        Method register = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        register.setAccessible(true);
        register.invoke(Item.itemRegistry, 288, "minecraft:feather", new Item());
    }

    public static ItemStack bag() {
        if (bag == null) bag = register(new ToolBagItem());
        FactoryAutomation.toolBag = bag;
        ItemStack stack = new ItemStack(bag);
        ToolBagContents.ensureIdentity(stack);
        return stack;
    }

    public static <T extends Item> T register(T item) {
        try {
            Method register = Item.itemRegistry.getClass()
                .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            int id = IDS.getAndIncrement();
            register.invoke(Item.itemRegistry, id, "factoryautomation_test:bag_item_" + id, item);
            return item;
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    public static ItemStack ordinary(int count) {
        return new ItemStack(register(new Item()), count);
    }

    public static ItemStack tool() {
        return new ItemStack(
            register(
                new Item().setMaxStackSize(1)
                    .setMaxDamage(100)));
    }

    public static EntityPlayerMP player() throws ReflectiveOperationException {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field field = allocator.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Object instance = field.get(null);
        Method allocate = allocator.getMethod("allocateInstance", Class.class);
        BagPlayer player = (BagPlayer) allocate.invoke(instance, BagPlayer.class);
        player.id = UUID.randomUUID();
        player.inventory = new InventoryPlayer(player);
        player.capabilities = new PlayerCapabilities();
        player.worldObj = (WorldServer) allocate.invoke(instance, WorldServer.class);
        player.inventoryContainer = new Container() {

            @Override
            public boolean canInteractWith(EntityPlayer owner) {
                return true;
            }
        };
        player.openContainer = player.inventoryContainer;
        return player;
    }

    private static final class BagPlayer extends EntityPlayerMP {

        private UUID id;

        private BagPlayer() {
            super(null, null, null, null);
        }

        @Override
        public UUID getUniqueID() {
            return id;
        }
    }
}
