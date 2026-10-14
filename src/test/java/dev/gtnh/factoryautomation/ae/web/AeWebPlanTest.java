package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import appeng.api.config.Actionable;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.crafting.MECraftingInventory;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.portprobe.api.web.PresentationCache;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebPresentation;
import dev.gtnh.webaccount.PresentationData;

/** Exercise AE's actual starting inventory and stack lists, without consuming items or submitting a job. */
public class AeWebPlanTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    private static final Map<String, Object> seededBlocks = new LinkedHashMap<>();
    private static final Map<String, Object> seededItems = new LinkedHashMap<>();
    private static Object previousLoader, previousSide;

    @BeforeClass
    public static void initializeVanilla() throws Exception {
        ToolBagTestItems.initializeVanillaHelper();
        previousSide = field(cpw.mods.fml.relauncher.FMLRelaunchLog.class, "side").get(null);
        field(cpw.mods.fml.relauncher.FMLRelaunchLog.class, "side").set(null, cpw.mods.fml.relauncher.Side.SERVER);
        previousLoader = field(cpw.mods.fml.common.Loader.class, "instance").get(null);
        if (previousLoader == null) {
            Object loader = allocate(cpw.mods.fml.common.Loader.class);
            Object controller = allocate(cpw.mods.fml.common.LoadController.class);
            cpw.mods.fml.common.ModMetadata metadata = new cpw.mods.fml.common.ModMetadata();
            metadata.modId = "web_plan_test";
            metadata.name = "Web plan test";
            field(cpw.mods.fml.common.LoadController.class, "activeContainer")
                .set(controller, new cpw.mods.fml.common.DummyModContainer(metadata));
            field(cpw.mods.fml.common.LoadController.class, "activeModList")
                .set(controller, java.util.Collections.emptyList());
            field(cpw.mods.fml.common.Loader.class, "namedMods").set(loader, java.util.Collections.emptyMap());
            field(cpw.mods.fml.common.Loader.class, "modController").set(loader, controller);
            field(cpw.mods.fml.common.Loader.class, "instance").set(null, loader);
        }
        // Native AE test stacks and Forge's ore/fluid registries require vanilla bootstrap fixtures.
        // Restore every seeded static field after this class, as the existing native crafting tests do.
        for (String name : new String[] { "fire", "water", "lava" }) {
            if (Blocks.class.getDeclaredField(name)
                .get(null) != null) continue;
            Block block = name.equals("fire") ? new net.minecraft.block.BlockFire() {}.setBlockName(name)
                : new Block(name.equals("water") ? Material.water : Material.lava) {}.setBlockName(name);
            int id = 3870 + seededBlocks.size();
            java.lang.reflect.Method register = Block.blockRegistry.getClass()
                .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(Block.blockRegistry, id, "web_plan_test:" + name, block);
            register = Item.itemRegistry.getClass()
                .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
            register.setAccessible(true);
            register.invoke(Item.itemRegistry, id, "web_plan_test:" + name, new ItemBlock(block));
            seededBlocks.put(name, null);
            setBlock(name, block);
        }
        Item dummy = ToolBagTestItems.register(new Item());
        for (java.lang.reflect.Field target : Items.class.getDeclaredFields()) {
            if (!Item.class.isAssignableFrom(target.getType()) || target.get(null) != null) continue;
            seededItems.put(target.getName(), null);
            setStatic(Items.class, target.getName(), dummy);
        }
        for (java.lang.reflect.Field target : Blocks.class.getDeclaredFields()) {
            if (!Block.class.isAssignableFrom(target.getType()) || target.get(null) != null) continue;
            seededBlocks.put(target.getName(), null);
            setBlock(target.getName(), Blocks.fire);
        }
    }

    @AfterClass
    public static void restoreVanilla() throws Exception {
        for (Map.Entry<String, Object> entry : seededBlocks.entrySet()) setBlock(entry.getKey(), entry.getValue());
        for (Map.Entry<String, Object> entry : seededItems.entrySet())
            setStatic(Items.class, entry.getKey(), entry.getValue());
        field(cpw.mods.fml.common.Loader.class, "instance").set(null, previousLoader);
        field(cpw.mods.fml.relauncher.FMLRelaunchLog.class, "side").set(null, previousSide);
    }

    private static void setBlock(String name, Object value) throws Exception {
        setStatic(Blocks.class, name, value);
    }

    private static java.lang.reflect.Field field(Class<?> type, String name) throws Exception {
        java.lang.reflect.Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Object allocate(Class<?> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        return unsafe.getMethod("allocateInstance", Class.class)
            .invoke(field(unsafe, "theUnsafe").get(null), type);
    }

    private static void setStatic(Class<?> type, String name, Object value) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Object instance = field.get(null);
        java.lang.reflect.Field target = type.getDeclaredField(name);
        Object base = unsafe.getMethod("staticFieldBase", java.lang.reflect.Field.class)
            .invoke(instance, target);
        long offset = (Long) unsafe.getMethod("staticFieldOffset", java.lang.reflect.Field.class)
            .invoke(instance, target);
        unsafe.getMethod("putObject", Object.class, long.class, Object.class)
            .invoke(instance, base, offset, value);
    }

    @Test
    public void simulationSeparatesPartialAndAbsentStockFromCraftableIntermediates() {
        IAEItemStack partial = item(64), absent = item(8), intermediate = item(0);
        intermediate.setCraftable(true)
            .setCountRequestable(16);
        MECraftingInventory storage = new MECraftingInventory();
        storage.injectItems(
            partial.copy()
                .setStackSize(12),
            Actionable.MODULATE);
        JsonObject result = materials(true, storage, partial, absent, intermediate);
        JsonObject partialRow = row(result, partial), absentRow = row(result, absent),
            craftRow = row(result, intermediate);
        assertEquals(
            "64",
            partialRow.get("required")
                .getAsString());
        assertEquals(
            "12",
            partialRow.get("stored")
                .getAsString());
        assertEquals(
            "52",
            partialRow.get("missingAmount")
                .getAsString());
        assertTrue(
            partialRow.get("missing")
                .getAsBoolean());
        assertEquals(
            "0",
            absentRow.get("stored")
                .getAsString());
        assertEquals(
            "8",
            absentRow.get("missingAmount")
                .getAsString());
        assertEquals(
            "16",
            craftRow.get("craft")
                .getAsString());
        assertEquals(
            "0",
            craftRow.get("missingAmount")
                .getAsString());
        assertFalse(
            craftRow.get("missing")
                .getAsBoolean());
        assertEquals(
            2,
            result.get("missingTypes")
                .getAsInt());
        assertTrue(
            result.get("missingKnown")
                .getAsBoolean());
        JsonArray rows = result.getAsJsonArray("materials");
        assertTrue(
            rows.get(0)
                .getAsJsonObject()
                .get("missing")
                .getAsBoolean());
        assertTrue(
            rows.get(1)
                .getAsJsonObject()
                .get("missing")
                .getAsBoolean());
        assertFalse(
            rows.get(2)
                .getAsJsonObject()
                .get("missing")
                .getAsBoolean());
    }

    @Test
    public void repeatedPreviewDoesNotConsumeSnapshotOrMutateThePlan() {
        IAEItemStack ingredient = item(100);
        ingredient.setCraftable(true)
            .setCountRequestable(24);
        MECraftingInventory storage = new MECraftingInventory();
        storage.injectItems(
            ingredient.copy()
                .setStackSize(40),
            Actionable.MODULATE);
        JsonObject first = materials(true, storage, ingredient), second = materials(true, storage, ingredient);
        assertEquals(first, second);
        assertEquals(
            40,
            storage.extractItems(ingredient, Actionable.SIMULATE)
                .getStackSize());
        assertEquals(100, ingredient.getStackSize());
        assertEquals(24, ingredient.getCountRequestable());
        assertTrue(ingredient.isCraftable());
    }

    @Test
    public void stockedIngredientIncludesNativeUsageWithoutCraftCountersOrChangingSnapshot() {
        IAEItemStack ingredient = item(128);
        MECraftingInventory storage = new MECraftingInventory();
        storage.injectItems(
            ingredient.copy()
                .setStackSize(16384),
            Actionable.MODULATE);
        JsonObject first = materials(false, storage, ingredient);
        JsonObject result = row(first, ingredient);
        assertEquals(
            "128",
            result.get("stored")
                .getAsString());
        assertEquals(
            "16384",
            result.get("available")
                .getAsString());
        assertEquals(
            0.78125,
            result.get("usedPercent")
                .getAsDouble(),
            0.000001);
        assertFalse(result.has("craftRounds"));
        assertEquals(first, materials(false, storage, ingredient));
        assertEquals(
            16384,
            storage.extractItems(
                ingredient.copy()
                    .setStackSize(Long.MAX_VALUE),
                Actionable.SIMULATE)
                .getStackSize());
        assertEquals(128, ingredient.getStackSize());
    }

    @Test
    public void nativeCraftRoundsArePreservedAndMixedOrMissingMaterialsHaveNoUsagePercentage() {
        IAEItemStack mixed = item(49), crafted = item(0), shortage = item(20);
        mixed.setCountRequestable(256)
            .setCountRequestableCrafts(2);
        crafted.setCountRequestable(320)
            .setCountRequestableCrafts(64);
        MECraftingInventory storage = new MECraftingInventory();
        storage.injectItems(
            mixed.copy()
                .setStackSize(4096),
            Actionable.MODULATE);
        storage.injectItems(
            shortage.copy()
                .setStackSize(12),
            Actionable.MODULATE);
        JsonObject result = materials(true, storage, mixed, crafted, shortage);
        assertEquals(
            "2",
            row(result, mixed).get("craftRounds")
                .getAsString());
        assertEquals(
            "64",
            row(result, crafted).get("craftRounds")
                .getAsString());
        assertEquals(
            "256",
            row(result, mixed).get("craft")
                .getAsString());
        assertEquals(
            "8",
            row(result, shortage).get("missingAmount")
                .getAsString());
        for (IAEItemStack ingredient : new IAEItemStack[] { mixed, crafted, shortage }) {
            assertFalse(row(result, ingredient).has("usedPercent"));
            assertFalse(row(result, ingredient).has("available"));
        }
        assertFalse(row(result, shortage).has("craftRounds"));
        assertEquals(2, mixed.getCountRequestableCrafts());
    }

    @Test
    public void usageAndRoundsKeepLongPrecisionAndUnknownValuesAreOmitted() {
        IAEItemStack stocked = item(1), crafted = item(0);
        crafted.setCountRequestable(Long.MAX_VALUE)
            .setCountRequestableCrafts(Long.MAX_VALUE);
        MECraftingInventory storage = new MECraftingInventory();
        storage.injectItems(
            stocked.copy()
                .setStackSize(Long.MAX_VALUE),
            Actionable.MODULATE);
        JsonObject result = materials(false, storage, stocked, crafted);
        assertEquals(
            "9223372036854775807",
            row(result, stocked).get("available")
                .getAsString());
        assertTrue(
            row(result, stocked).get("usedPercent")
                .getAsDouble() > 0);
        assertEquals(
            "9223372036854775807",
            row(result, crafted).get("craftRounds")
                .getAsString());
        JsonObject unknown = row(materials(true, null, stocked), stocked);
        assertFalse(unknown.has("available"));
        assertFalse(unknown.has("usedPercent"));
        assertFalse(unknown.has("craftRounds"));
        IAEItemStack noRounds = item(0);
        noRounds.setCountRequestable(16);
        assertFalse(row(materials(false, null, noRounds), noRounds).has("craftRounds"));
    }

    @Test
    public void successfulPlanDoesNotReportEveryPlannedCraftAsMissing() {
        IAEItemStack ingredient = item(8), intermediate = item(0);
        intermediate.setCraftable(true)
            .setCountRequestable(16);
        JsonObject result = materials(false, null, ingredient, intermediate);
        assertEquals(
            "8",
            row(result, ingredient).get("stored")
                .getAsString());
        assertEquals(
            "0",
            row(result, ingredient).get("missingAmount")
                .getAsString());
        assertEquals(
            "16",
            row(result, intermediate).get("craft")
                .getAsString());
        assertEquals(
            0,
            result.get("missingTypes")
                .getAsInt());
        assertTrue(
            result.get("missingKnown")
                .getAsBoolean());
    }

    @Test
    public void shortageNumbersRetainLongPrecision() {
        IAEItemStack ingredient = item(Long.MAX_VALUE);
        MECraftingInventory storage = new MECraftingInventory();
        storage.injectItems(
            ingredient.copy()
                .setStackSize(1),
            Actionable.MODULATE);
        JsonObject result = materials(true, storage, ingredient);
        JsonObject row = row(result, ingredient);
        assertEquals(
            "9223372036854775807",
            row.get("required")
                .getAsString());
        assertEquals(
            "1",
            row.get("stored")
                .getAsString());
        assertEquals(
            "9223372036854775806",
            row.get("missingAmount")
                .getAsString());
    }

    @Test
    public void fluidUsageAndOperationCountUseNativeMillibucketQuantities() {
        Fluid fluid = new Fluid("web_plan_grid_test");
        FluidRegistry.registerFluid(fluid);
        IAEStack<?> ingredient = AEFluidStack.create(new FluidStack(fluid, 1440));
        MECraftingInventory storage = new MECraftingInventory();
        storage.injectItems(
            ingredient.copy()
                .setStackSize(5760),
            Actionable.MODULATE);
        JsonObject stocked = materials(false, storage, ingredient).getAsJsonArray("materials")
            .get(0)
            .getAsJsonObject();
        assertTrue(
            stocked.get("fluid")
                .getAsBoolean());
        assertEquals(
            "1440",
            stocked.get("stored")
                .getAsString());
        assertEquals(
            "5760",
            stocked.get("available")
                .getAsString());
        assertEquals(
            25.0,
            stocked.get("usedPercent")
                .getAsDouble(),
            0.000001);
        ingredient.setStackSize(0)
            .setCountRequestable(1440)
            .setCountRequestableCrafts(10);
        JsonObject crafted = materials(false, storage, ingredient).getAsJsonArray("materials")
            .get(0)
            .getAsJsonObject();
        assertEquals(
            "1440",
            crafted.get("craft")
                .getAsString());
        assertEquals(
            "10",
            crafted.get("craftRounds")
                .getAsString());
        assertFalse(crafted.has("usedPercent"));
    }

    @Test
    public void fluidShortageIsComputedInMillibuckets() {
        Fluid fluid = new Fluid("web_plan_shortage_test");
        FluidRegistry.registerFluid(fluid);
        IAEStack<?> ingredient = AEFluidStack.create(new FluidStack(fluid, 1440));
        MECraftingInventory storage = new MECraftingInventory();
        storage.injectItems(
            ingredient.copy()
                .setStackSize(1000),
            Actionable.MODULATE);
        JsonObject result = materials(true, storage, ingredient);
        JsonObject row = result.getAsJsonArray("materials")
            .get(0)
            .getAsJsonObject();
        assertTrue(
            row.get("fluid")
                .getAsBoolean());
        assertEquals(
            "1000",
            row.get("stored")
                .getAsString());
        assertEquals(
            "440",
            row.get("missingAmount")
                .getAsString());
    }

    @Test
    public void stockOfAnotherNbtVariantCannotSatisfyARequirement() {
        ItemStack requested = ToolBagTestItems.ordinary(8), other = requested.copy();
        requested.setTagCompound(new NBTTagCompound());
        requested.getTagCompound()
            .setString("material", "first");
        other.setTagCompound(new NBTTagCompound());
        other.getTagCompound()
            .setString("material", "second");
        IAEItemStack ingredient = AEItemStack.create(requested);
        MECraftingInventory storage = new MECraftingInventory();
        storage.injectItems(AEItemStack.create(other), Actionable.MODULATE);
        JsonObject result = materials(true, storage, ingredient);
        assertEquals(
            "0",
            row(result, ingredient).get("stored")
                .getAsString());
        assertEquals(
            "8",
            row(result, ingredient).get("missingAmount")
                .getAsString());
    }

    @Test
    public void unavailableSnapshotDoesNotInventStockOrShortages() {
        JsonObject result = materials(true, null, item(8));
        JsonObject row = result.getAsJsonArray("materials")
            .get(0)
            .getAsJsonObject();
        assertFalse(
            result.get("missingKnown")
                .getAsBoolean());
        assertFalse(row.has("stored"));
        assertFalse(row.has("missingAmount"));
        assertEquals(
            "8",
            row.get("required")
                .getAsString());
    }

    @Test
    public void boundedMaterialResponseKeepsShortagesAheadOfStockedItems() {
        Item item = ToolBagTestItems.register(new Item().setHasSubtypes(true));
        List<IAEStack<?>> ingredients = new ArrayList<>();
        MECraftingInventory storage = new MECraftingInventory();
        for (int meta = 0; meta < 2050; meta++) {
            IAEItemStack ingredient = AEItemStack.create(new ItemStack(item, 10, meta));
            ingredients.add(ingredient);
            if (meta != 2049) storage.injectItems(ingredient.copy(), Actionable.MODULATE);
        }
        JsonObject result = materials(true, storage, ingredients.toArray(new IAEStack<?>[0]));
        assertEquals(
            2050,
            result.get("materialTypes")
                .getAsInt());
        assertEquals(
            2048,
            result.getAsJsonArray("materials")
                .size());
        assertEquals(
            1,
            result.get("missingTypes")
                .getAsInt());
        assertTrue(
            result.get("truncated")
                .getAsBoolean());
        assertFalse(
            result.get("missingTruncated")
                .getAsBoolean());
        assertEquals(
            "10",
            result.getAsJsonArray("materials")
                .get(0)
                .getAsJsonObject()
                .get("missingAmount")
                .getAsString());
        assertEquals(
            2049,
            result.getAsJsonArray("materials")
                .get(0)
                .getAsJsonObject()
                .get("meta")
                .getAsInt());
    }

    private static IAEItemStack item(long count) {
        return AEItemStack.create(ToolBagTestItems.ordinary(1))
            .setStackSize(count);
    }

    @Test
    public void previewSearchSupportsChinesePinyinInitialsAndRegistryWithMissingFilter() {
        Item item = ToolBagTestItems.register(new Item() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                return stack.getItemDamage() == 0 ? "高速钢锭" : "铜导线";
            }
        }.setHasSubtypes(true));
        IAEItemStack steel = AEItemStack.create(new ItemStack(item, 20, 0));
        IAEItemStack copper = AEItemStack.create(new ItemStack(item, 8, 1));
        MECraftingInventory storage = new MECraftingInventory();
        storage.injectItems(copper.copy(), Actionable.MODULATE);
        for (String query : new String[] { "高速钢", "gaosugang", "gsg", "高速g" }) {
            JsonObject result = materials(true, storage, query, false, steel, copper);
            assertEquals(
                1,
                result.getAsJsonArray("materials")
                    .size());
            assertEquals(
                "20",
                row(result, steel).get("missingAmount")
                    .getAsString());
            assertEquals(
                2,
                result.get("materialTypes")
                    .getAsInt());
            assertEquals(
                1,
                result.get("missingTypes")
                    .getAsInt());
            assertEquals(
                1,
                result.get("matchedMaterialTypes")
                    .getAsInt());
        }
        String registry = String.valueOf(Item.itemRegistry.getNameForObject(item));
        assertEquals(
            2,
            materials(true, storage, registry, false, steel, copper).getAsJsonArray("materials")
                .size());
        JsonObject hidden = materials(true, storage, "铜导线", true, steel, copper);
        assertEquals(
            0,
            hidden.getAsJsonArray("materials")
                .size());
        assertEquals(
            1,
            hidden.get("missingTypes")
                .getAsInt());
        assertEquals(
            8,
            storage.extractItems(copper, Actionable.SIMULATE)
                .getStackSize());
        assertEquals(20, steel.getStackSize());
    }

    @Test
    public void previewSearchUsesPersistedNativeTooltipWithoutChangingPlanQuantities() throws Exception {
        Item item = ToolBagTestItems.register(new Item() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                return "Server default";
            }
        }.setHasSubtypes(true));
        IAEItemStack machine = AEItemStack.create(new ItemStack(item, 20, 0));
        IAEItemStack other = AEItemStack.create(new ItemStack(item, 8, 1));
        String key = WebCatalog.describe(machine.getItemStack(), 20)
            .get("presentationKey")
            .getAsString();
        java.util.UUID player = java.util.UUID.randomUUID();
        PresentationCache cache = new PresentationCache(
            temporary.getRoot()
                .toPath(),
            134217728);
        cache.enabled(player, true);
        cache.putTexts(
            player,
            Arrays.asList(
                new PresentationCache.Text(
                    key,
                    new PresentationData("Advanced Circuit Assembly Line", Arrays.asList("机器类型：电路装配线")),
                    true)));
        WebPresentation.start(
            temporary.getRoot()
                .toPath());
        try {
            Object connection = new Object();
            long until = System.currentTimeMillis() + 5000;
            while (true) {
                java.util.concurrent.CompletableFuture<String> reply = new java.util.concurrent.CompletableFuture<>();
                WebPresentation.gameRequest(player, connection, "{\"action\":\"hello\"}", new byte[0], reply::complete);
                JsonObject hello = new com.google.gson.JsonParser()
                    .parse(reply.get(5, java.util.concurrent.TimeUnit.SECONDS))
                    .getAsJsonObject();
                if (!hello.has("error")) break;
                assertTrue("Native cache did not load", System.currentTimeMillis() < until);
                Thread.sleep(20);
            }
            WebPresentation.enter(player);
            MECraftingInventory storage = new MECraftingInventory();
            storage.injectItems(
                machine.copy()
                    .setStackSize(7),
                Actionable.MODULATE);
            for (String query : new String[] { "电路装配", "dianluzhuangp", "dlzpx", "电路zhuangpei" }) {
                JsonObject result = materials(true, storage, query, true, machine, other);
                assertEquals(
                    query,
                    1,
                    result.getAsJsonArray("materials")
                        .size());
                assertEquals(
                    "Advanced Circuit Assembly Line",
                    row(result, machine).get("name")
                        .getAsString());
                assertEquals(
                    "13",
                    row(result, machine).get("missingAmount")
                        .getAsString());
                assertEquals(
                    "7",
                    row(result, machine).get("stored")
                        .getAsString());
                assertEquals(
                    2,
                    result.get("missingTypes")
                        .getAsInt());
            }
            assertEquals(20, machine.getStackSize());
            assertEquals(
                7,
                storage.extractItems(machine, Actionable.SIMULATE)
                    .getStackSize());
        } finally {
            WebPresentation.leave();
            WebPresentation.stop();
        }
    }

    @Test
    public void previewSearchFindsMaterialsBeyondTheDisplayLimitWithoutHidingGlobalShortages() {
        Item item = ToolBagTestItems.register(new Item() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                return "材料" + String.format(java.util.Locale.ROOT, "%04d", stack.getItemDamage());
            }
        }.setHasSubtypes(true));
        IAEStack<?>[] ingredients = new IAEStack<?>[2050];
        for (int meta = 0; meta < ingredients.length; meta++)
            ingredients[meta] = AEItemStack.create(new ItemStack(item, 10, meta));
        MECraftingInventory storage = new MECraftingInventory();
        JsonObject initial = materials(true, storage, ingredients);
        java.util.Set<String> visible = new java.util.HashSet<>();
        for (com.google.gson.JsonElement element : initial.getAsJsonArray("materials")) visible.add(
            element.getAsJsonObject()
                .get("key")
                .getAsString());
        IAEItemStack excluded = Arrays.stream(ingredients)
            .map(stack -> (IAEItemStack) stack)
            .filter(stack -> !visible.contains(WebCatalog.key(stack.getItemStack())))
            .findFirst()
            .get();
        JsonObject result = materials(
            true,
            storage,
            "cl" + String.format(
                java.util.Locale.ROOT,
                "%04d",
                excluded.getItemStack()
                    .getItemDamage()),
            true,
            ingredients);
        assertEquals(
            1,
            result.getAsJsonArray("materials")
                .size());
        assertEquals(
            "10",
            row(result, excluded).get("missingAmount")
                .getAsString());
        assertEquals(
            2050,
            result.get("materialTypes")
                .getAsInt());
        assertEquals(
            2050,
            result.get("missingTypes")
                .getAsInt());
        assertEquals(
            1,
            result.get("matchedMaterialTypes")
                .getAsInt());
        assertFalse(
            result.get("truncated")
                .getAsBoolean());
        assertFalse(
            result.get("missingTruncated")
                .getAsBoolean());
        assertTrue(
            initial.get("missingTruncated")
                .getAsBoolean());
    }

    private static JsonObject materials(boolean simulation, MECraftingInventory storage, IAEStack<?>... ingredients) {
        return materials(simulation, storage, "", false, ingredients);
    }

    @SuppressWarnings("unchecked")
    private static JsonObject materials(boolean simulation, MECraftingInventory storage, String query,
        boolean missingOnly, IAEStack<?>... ingredients) {
        ICraftingJob<?> job = (ICraftingJob<?>) Proxy.newProxyInstance(
            ICraftingJob.class.getClassLoader(),
            new Class<?>[] { ICraftingJob.class },
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "isSimulation":
                        return simulation;
                    case "getStorageAtBeginning":
                        return storage;
                    case "populatePlan":
                        IItemList<IAEStack<?>> list = (IItemList<IAEStack<?>>) args[0];
                        Arrays.stream(ingredients)
                            .forEach(stack -> list.add(stack.copy()));
                        return null;
                    default:
                        throw new AssertionError(method.getName());
                }
            });
        JsonObject result = new JsonObject();
        AeWebOrders.populateMaterials(result, job, query, missingOnly);
        return result;
    }

    private static JsonObject row(JsonObject result, IAEItemStack ingredient) {
        String key = WebCatalog.key(ingredient.getItemStack());
        for (com.google.gson.JsonElement element : result.getAsJsonArray("materials")) {
            JsonObject row = element.getAsJsonObject();
            if (key.equals(
                row.get("key")
                    .getAsString()))
                return row;
        }
        throw new AssertionError("Missing ingredient " + key);
    }
}
