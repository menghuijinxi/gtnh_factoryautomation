package dev.gtnh.factoryautomation.machineweb;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import gregtech.api.covers.CoverContext;
import gregtech.api.interfaces.tileentity.ICoverable;

public class MachineWebCoverTest {

    @Test
    public void persistsOwnershipVisibilityAndDoesNotBlockNativeMachineConnections() {
        MachineWebCover original = cover(null), restored = cover(null);
        NBTTagCompound data = (NBTTagCompound) original.saveDataToNbt();
        String owner = UUID.randomUUID()
            .toString();
        data.setString("owner", owner);
        data.setString("team", "team");
        data.setString("label", "主线反应釜");
        data.setBoolean("enabled", false);
        restored.readDataFromNbt(data);
        NBTTagCompound saved = (NBTTagCompound) restored.saveDataToNbt();
        assertEquals(data.getString("webId"), saved.getString("webId"));
        assertEquals(owner, saved.getString("owner"));
        assertEquals("team", saved.getString("team"));
        assertEquals("主线反应釜", saved.getString("label"));
        assertFalse(saved.getBoolean("enabled"));
        assertTrue(restored.letsEnergyIn());
        assertTrue(restored.letsEnergyOut());
        assertTrue(restored.letsFluidIn(null));
        assertTrue(restored.letsFluidOut(null));
        assertTrue(restored.letsItemsIn(-1));
        assertTrue(restored.letsItemsOut(-1));
        assertTrue(restored.letsRedstoneGoIn());
        assertTrue(restored.letsRedstoneGoOut());
        assertFalse(restored.allowsCopyPasteTool());
    }

    @Test
    public void reloadKeepsIdentityButBlueprintAtAnotherPositionGetsItsOwnIdentity() throws Exception {
        WorldServer world = allocate(WorldServer.class);
        Field provider = World.class.getDeclaredField("provider");
        provider.setAccessible(true);
        provider.set(world, allocate(WorldProviderSurface.class));
        int[] x = { 12 };
        ICoverable tile = (ICoverable) Proxy.newProxyInstance(
            ICoverable.class.getClassLoader(),
            new Class<?>[] { ICoverable.class },
            (proxy, method, args) -> switch (method.getName()) {
            case "getWorld" -> world;
            case "getXCoord" -> x[0];
            case "getYCoord" -> (short) 64;
            case "getZCoord" -> -5;
            default -> throw new AssertionError(method.getName());
            });
        Method locate = MachineWebCover.class.getDeclaredMethod("rememberLocation", ICoverable.class);
        locate.setAccessible(true);
        MachineWebCover original = cover(tile);
        locate.invoke(original, tile);
        NBTTagCompound saved = (NBTTagCompound) original.saveDataToNbt();
        MachineWebCover same = cover(tile);
        same.readDataFromNbt(saved);
        locate.invoke(same, tile);
        assertEquals(saved.getString("webId"), ((NBTTagCompound) same.saveDataToNbt()).getString("webId"));
        x[0] = 20;
        MachineWebCover copy = cover(tile);
        copy.readDataFromNbt(saved);
        locate.invoke(copy, tile);
        assertNotEquals(saved.getString("webId"), ((NBTTagCompound) copy.saveDataToNbt()).getString("webId"));
    }

    private static MachineWebCover cover(ICoverable tile) {
        ItemStack stack = ToolBagTestItems.ordinary(1);
        return new MachineWebCover(new CoverContext(stack, ForgeDirection.NORTH, tile));
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(
            unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field.get(null), type));
    }
}
