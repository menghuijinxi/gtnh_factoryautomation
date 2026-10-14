package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import appeng.tile.AEBaseTile;
import appeng.util.SettingsFrom;
import gregtech.api.interfaces.ITexture;
import gregtech.api.metatileentity.MetaTileEntity;

public class WirelessDropBindingTest {

    @Test
    public void aeDropsClearBindingWhileWorldAndBlueprintSettingsKeepIt() {
        WirelessAEState state = new WirelessAEState(new AEBaseTile());
        NBTTagCompound source = binding();
        source.setString(
            "factoryWirelessOwner",
            UUID.randomUUID()
                .toString());
        state.read(source);
        NBTTagCompound nativeConfig = new NBTTagCompound();
        nativeConfig.setInteger("priority", 42);
        nativeConfig.setString("filter", "original filter");
        NBTTagCompound drop = state.settings(nativeConfig, SettingsFrom.DISMANTLE_ITEM);
        assertFalse(drop.hasKey("factoryWireless"));
        assertEquals(42, drop.getInteger("priority"));
        assertEquals("original filter", drop.getString("filter"));
        assertEquals(source.getString("factoryWirelessOwner"), drop.getString("factoryWirelessOwner"));
        NBTTagCompound copied = state.settings(new NBTTagCompound(), SettingsFrom.MEMORY_CARD);
        assertEquals(source, copied);
        NBTTagCompound saved = new NBTTagCompound();
        state.write(saved);
        assertEquals(source, saved);
    }

    @Test
    public void everyGtVariantDropsWithoutBindingAndPreservesOtherItemConfiguration() throws Exception {
        List<MetaTileEntity> variants = new ArrayList<>();
        for (boolean advanced : new boolean[] { false, true }) {
            for (Class<?> type : new Class<?>[] { WirelessInputBus.class, WirelessInputHatch.class }) {
                Constructor<?> constructor = type.getDeclaredConstructor(
                    String.class,
                    boolean.class,
                    int.class,
                    String[].class,
                    ITexture[][][].class);
                constructor.setAccessible(true);
                variants.add((MetaTileEntity) constructor.newInstance("input_test", advanced, 10, null, null));
            }
        }
        for (Class<?> type : new Class<?>[] { WirelessOutputBus.class, WirelessOutputHatch.class }) {
            Constructor<?> constructor = type
                .getDeclaredConstructor(String.class, int.class, String[].class, ITexture[][][].class);
            constructor.setAccessible(true);
            variants.add((MetaTileEntity) constructor.newInstance("output_test", 10, null, null));
        }
        for (boolean fluids : new boolean[] { false, true })
            variants.add(new WirelessCraftingInput("crafting_test", fluids ? 10 : 6, null, null, fluids));
        for (MetaTileEntity variant : variants) {
            NBTTagCompound source = binding();
            WirelessBinding binding = ((WirelessHatch) variant).wirelessBinding();
            binding.load(source);
            NBTTagCompound dropped = (NBTTagCompound) source.copy();
            dropped.setString("displayName", "测试配置");
            variant.setItemNBT(dropped);
            assertFalse(
                variant.getClass()
                    .getSimpleName(),
                dropped.hasKey("factoryWireless"));
            assertEquals("测试配置", dropped.getString("displayName"));
            NBTTagCompound saved = new NBTTagCompound();
            binding.save(saved);
            assertEquals(source, saved);
        }
    }

    private static NBTTagCompound binding() {
        NBTTagCompound root = new NBTTagCompound();
        NBTTagCompound saved = new NBTTagCompound();
        saved.setString(
            "network",
            UUID.randomUUID()
                .toString());
        saved.setString(
            "world",
            UUID.randomUUID()
                .toString());
        saved.setString(
            "boundBy",
            UUID.randomUUID()
                .toString());
        saved.setInteger("playerId", 123);
        root.setTag("factoryWireless", saved);
        return root;
    }
}
