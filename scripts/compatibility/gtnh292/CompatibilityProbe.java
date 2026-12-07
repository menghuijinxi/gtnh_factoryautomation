package dev.gtnh.compat233;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLServerStartedEvent;

/** Runs only in the disposable test server; never ship this mod to production. */
@Mod(modid="compat233probe", name="Local compatibility checks", version="test", dependencies="required-after:factoryautomation")
public final class CompatibilityProbe {
    private final List<String> results = new ArrayList<>();
    private static Class<?> type(String name) throws Exception { return Class.forName(name); }
    private static Method method(Class<?> owner, String name, String fallback, Class<?>... args) throws Exception {
        try { return owner.getMethod(name, args); }
        catch (NoSuchMethodException ex) { return owner.getMethod(fallback, args); }
    }
    private static Field field(Class<?> owner, String name, String fallback) throws Exception {
        try { return owner.getField(name); }
        catch (NoSuchFieldException ex) { return owner.getField(fallback); }
    }
    private void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        results.add("PASS " + message);
    }
    @Mod.EventHandler
    public void started(FMLServerStartedEvent event) throws Exception {
        Path report = Paths.get("compatibility-checks.txt");
        try {
            verifyVersions();
            Class<?> worldType = type("net.minecraft.world.World");
            Class<?> posType = type("dev.gtnh.factoryautomation.upgrade.BlockPos");
            Class<?> playerType = type("net.minecraft.entity.player.EntityPlayer");
            Class<?> stateType = type("dev.gtnh.factoryautomation.blueprint.BlueprintState");
            Object common = type("cpw.mods.fml.common.FMLCommonHandler").getMethod("instance").invoke(null);
            Object server = common.getClass().getMethod("getMinecraftServerInstance").invoke(common);
            Object world = method(server.getClass(), "worldServerForDimension", "func_71218_a", int.class).invoke(server, 0);
            Object player = type("net.minecraftforge.common.util.FakePlayerFactory")
                .getMethod("getMinecraft", type("net.minecraft.world.WorldServer")).invoke(null, world);
            Object capabilities = field(playerType, "capabilities", "field_71075_bZ").get(player);
            field(capabilities.getClass(), "isCreativeMode", "field_75098_d").setBoolean(capabilities, true);
            Method chunk = method(worldType, "getChunkFromChunkCoords", "func_72964_e", int.class, int.class);
            Method meta = method(worldType, "getBlockMetadata", "func_72805_g", int.class, int.class, int.class);
            Method tile = method(worldType, "getTileEntity", "func_147438_o", int.class, int.class, int.class);
            Class<?> bwAdapter = type("dev.gtnh.factoryautomation.blueprint.BlueprintBartWorks");
            Method supports = bwAdapter.getDeclaredMethod("supports", type("net.minecraft.block.Block"), type("net.minecraft.tileentity.TileEntity"));
            supports.setAccessible(true);
            require(Boolean.FALSE.equals(supports.invoke(null, null, null)), "Removed BartWorks tile classes are not resolved");
            int offset = 0;
            for (String blockField : Arrays.asList("BWBlockCasings", "BWBlockCasingsAdvanced")) {
                Object block = type("bartworks.system.material.WerkstoffLoader").getField(blockField).get(null);
                Object prefix = block.getClass().getField("prefix").get(block);
                int material = findMaterial(prefix);
                require(material > 15, blockField + " uses registered material ID above 4-bit metadata: " + material);
                int x = 8 + offset, y = 100, z = 8;
                offset += 4;
                chunk.invoke(world, 0, 0);
                block.getClass().getMethod("setBlock", worldType, int.class, int.class, int.class, int.class)
                    .invoke(block, world, x, y, z, material);
                require(((Integer) meta.invoke(world, x, y, z)) == material, blockField + " native 16-bit placement");
                require(tile.invoke(world, x, y, z) == null, blockField + " has no legacy tile entity");
                Object source = posType.getConstructor(int.class, int.class, int.class).newInstance(x, y, z);
                Object captured = stateType.getMethod("capture", worldType, posType, posType, playerType)
                    .invoke(null, world, source, source, player);
                Class<?> cellType = captured.getClass();
                require(cellType.getField("meta").getInt(captured) == material, blockField + " blueprint captures full material metadata");
                Object settings = cellType.getField("settings").get(captured);
                require(Boolean.TRUE.equals(method(settings.getClass(), "hasNoTags", "func_82582_d").invoke(settings)),
                    blockField + " blueprint uses tileless block settings");
                Object item = cellType.getField("material").get(captured);
                require(((Integer) method(item.getClass(), "getItemDamage", "func_77960_j").invoke(item)) == material,
                    blockField + " material bill retains the correct ID");
                Object written = cellType.getMethod("write").invoke(captured);
                Object decoded = cellType.getMethod("read", written.getClass()).invoke(null, written);
                require(cellType.getField("meta").getInt(decoded) == material, blockField + " blueprint serialization round trip");
                Object legacy = settings.getClass().getConstructor().newInstance();
                method(legacy.getClass(), "setString", "func_74778_a", String.class, String.class).invoke(legacy, "adapter", "bartworksCasing");
                method(legacy.getClass(), "setShort", "func_74777_a", String.class, short.class).invoke(legacy, "material", (short) material);
                Object oldDecoded = cellType.getConstructor(posType, String.class, int.class, item.getClass(), legacy.getClass())
                    .newInstance(cellType.getField("relative").get(captured), cellType.getField("block").get(captured), 0, item, legacy);
                require(cellType.getField("meta").getInt(oldDecoded) == material, blockField + " old blueprint material migrates to metadata");
                Object oldSettings = cellType.getField("settings").get(oldDecoded);
                require(Boolean.TRUE.equals(method(oldSettings.getClass(), "hasNoTags", "func_82582_d").invoke(oldSettings)),
                    blockField + " old tile settings removed after migration");
                require(((Set<?>) method(legacy.getClass(), "func_150296_c", "func_150296_c").invoke(legacy)).size() == 2,
                    blockField + " migration does not modify source NBT");
                Object malformed = settings.getClass().getConstructor().newInstance();
                method(malformed.getClass(), "setString", "func_74778_a", String.class, String.class).invoke(malformed, "adapter", "bartworksCasing");
                method(malformed.getClass(), "setShort", "func_74777_a", String.class, short.class).invoke(malformed, "material", (short) (material + 1));
                boolean rejected = false;
                try {
                    cellType.getConstructor(posType, String.class, int.class, item.getClass(), malformed.getClass())
                        .newInstance(cellType.getField("relative").get(captured), cellType.getField("block").get(captured), 0, item, malformed);
                } catch (InvocationTargetException expected) { rejected = expected.getCause() instanceof IllegalArgumentException; }
                require(rejected, blockField + " mismatched legacy material is rejected");
                Class<?> dataType = type("dev.gtnh.factoryautomation.blueprint.BlueprintData");
                Object data = dataType.getConstructor(String.class, List.class, boolean.class)
                    .newInstance("BartWorks compatibility", Collections.singletonList(oldDecoded), false);
                Class<?> planType = type("dev.gtnh.factoryautomation.blueprint.BlueprintPlan");
                Object destination = posType.getConstructor(int.class, int.class, int.class).newInstance(x, 110, z);
                Object plan = planType.getConstructor(type("net.minecraft.entity.player.EntityPlayerMP"), dataType, posType, int.class)
                    .newInstance(player, data, destination, 0);
                planType.getMethod("query", type("net.minecraft.entity.player.EntityPlayerMP")).invoke(plan, player);
                Object placed = type("dev.gtnh.factoryautomation.blueprint.BlueprintPlacement")
                    .getMethod("execute", type("net.minecraft.entity.player.EntityPlayerMP"), planType).invoke(null, player, plan);
                require(placed.getClass().getField("complete").getBoolean(placed), blockField + " blueprint placement completes");
                require(((Integer) meta.invoke(world, x, 110, z)) == material, blockField + " blueprint placed material ID is correct");
                Object recaptured = stateType.getMethod("capture", worldType, posType, posType, playerType)
                    .invoke(null, world, destination, destination, player);
                require(Boolean.TRUE.equals(stateType.getMethod("same", cellType, cellType).invoke(null, captured, recaptured)),
                    blockField + " captured and placed blocks match");
            }
            results.add("SUCCESS " + results.size() + " checks; dedicated-server lifecycle completed");
            Files.write(report, results, StandardCharsets.UTF_8);
            System.out.println("COMPAT233 SUCCESS: " + results.size() + " report lines");
        } catch (Throwable error) {
            StringWriter trace = new StringWriter();
            error.printStackTrace(new PrintWriter(trace));
            results.add("FAIL " + trace);
            Files.write(report, results, StandardCharsets.UTF_8);
            throw new RuntimeException("Local compatibility checks failed", error);
        }
    }
    private int findMaterial(Object prefix) throws Exception {
        Class<?> materialType = type("bartworks.system.material.Werkstoff");
        Iterable<?> materials = (Iterable<?>) materialType.getField("werkstoffHashSet").get(null);
        for (Object material : materials) {
            int id = ((Short) materialType.getMethod("getmID").invoke(material)).intValue();
            if (id > 15 && Boolean.TRUE.equals(materialType.getMethod("hasItemType", prefix.getClass()).invoke(material, prefix))) return id;
        }
        throw new AssertionError("No registered casing material");
    }
    private void verifyVersions() throws Exception {
        Object loader = type("cpw.mods.fml.common.Loader").getMethod("instance").invoke(null);
        Map<?, ?> mods = (Map<?, ?>) loader.getClass().getMethod("getIndexedModList").invoke(loader);
        String[][] versions = {{"factoryautomation", "0.9.81-naquadah-fuel.1-gtnh292.1"}, {"gregtech", "5.09.54.277"},
            {"appliedenergistics2", "rv3-beta-1104-GTNH"}, {"ae2fc", "1.6.0-gtnh"}};
        for (String[] expected : versions) {
            Object mod = mods.get(expected[0]);
            require(mod != null && expected[1].equals(type("cpw.mods.fml.common.ModContainer").getMethod("getVersion").invoke(mod)),
                expected[0] + " loaded with version " + expected[1]);
        }
    }
}
