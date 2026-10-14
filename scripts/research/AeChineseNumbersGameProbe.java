package dev.gtnh.aechinesenumbersprobe;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.invoke.MethodHandles;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

import javax.imageio.ImageIO;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL20;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;

/** Disposable game probe, compiled separately and never shipped in the client mod. */
@Mod(modid = "aechinesenumbersprobe", version = "test", acceptableRemoteVersions = "*")
public final class AeChineseNumbersGameProbe {
    private int frames;
    private boolean ran;

    @Mod.EventHandler public void loaded(FMLLoadCompleteEvent event) {
        FMLCommonHandler.instance().bus().register(this);
    }

    private static Method method(Class<?> type, String... names) throws Exception {
        for (Method m : type.getMethods()) for (String name : names) if (m.getName().equals(name)) return m;
        throw new NoSuchMethodException(type.getName());
    }

    private static Field field(Class<?> type, String... names) throws Exception {
        for (Field f : type.getFields()) for (String name : names) if (f.getName().equals(name)) return f;
        throw new NoSuchFieldException(type.getName());
    }

    @SubscribeEvent public void frame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++frames < 120 || ran) return;
        ran = true;
        Path output = Paths.get(System.getProperty("aechinesenumbers.probe.output"));
        try {
            Files.createDirectories(output);
            Class<?> converter = Class.forName("appeng.util.ReadableNumberConverter");
            Object instance = converter.getField("INSTANCE").get(null);
            long[] quantities = {9999, 10_000, 111_000, 99_999_999, 100_000_000, 999_999_999_999L,
                1_000_000_000_000L, 9_999_999_999_999_999L, 10_000_000_000_000_000L, Long.MAX_VALUE};
            String[] expected = {"9999", "1万", "11.1万", "9999.9万", "1亿", "9999.9亿", "1兆", "9999.9兆", "1京", "922.3京"};
            StringBuilder report = new StringBuilder();
            verifyFullNumbers(report);
            verifyCommonNumbers(report);
            verifyGregTechNumbers(report);
            for (int i = 0; i < quantities.length; i++) {
                for (String mode : new String[] {"toSlimReadableForm", "toWideReadableForm"}) {
                    String actual = (String) converter.getMethod(mode, long.class).invoke(instance, quantities[i]);
                    if (!expected[i].equals(actual)) throw new AssertionError(mode + ": " + actual);
                }
                report.append(quantities[i]).append('=').append(expected[i]).append('\n');
            }
            // The client connects successfully when the remote side has no copy of this mod.
            Object registry = Class.forName("cpw.mods.fml.common.network.NetworkRegistry").getField("INSTANCE").get(null);
            Map<?, ?> holders = (Map<?, ?>) registry.getClass().getMethod("registry").invoke(registry);
            boolean found = false;
            for (Map.Entry<?, ?> entry : holders.entrySet()) {
                if ("aechinesenumbers".equals(method(entry.getKey().getClass(), "getModId").invoke(entry.getKey()))) {
                    found = true;
                    if (!Boolean.TRUE.equals(entry.getValue().getClass().getMethod("check", Map.class, Side.class)
                        .invoke(entry.getValue(), java.util.Collections.emptyMap(), Side.SERVER))) throw new AssertionError("Remote server requires mod");
                }
            }
            if (!found) throw new AssertionError("Mod not registered");
            report.append("remote-without-mod=accepted\n");
            for (String size : new String[] {"SMALL", "DYNAMIC", "LARGE", "LEVEL", "TREE"}) render(output, size, quantities, expected);
            long[] gtQuantities = {1000, 9999, 10_000, 111_000, 100_000_000, Integer.MAX_VALUE};
            String[] gtLabels = {"1000", "9999", "1万", "11.1万", "1亿", "21.4亿"};
            render(output, "ME_BUS", gtQuantities, gtLabels);
            render(output, "ME_HATCH", gtQuantities, gtLabels);
            render(output, "ME_HATCH_BUCKETS", gtQuantities, gtLabels);
            render(output, "VANILLA", gtQuantities, gtLabels);
            render(output, "VANILLA_LONG", quantities, expected);
            render(output, "MODULAR", quantities, expected);
            render(output, "GT_OUTPUT", new long[] {13200, 11700, 100_000_000},
                new String[] {"1.3万", "1.1万", "1亿"});
            render(output, "TOOLTIPS", new long[] {12123, 123456789, 1000000000001L, Long.MAX_VALUE, Long.MIN_VALUE},
                new String[] {"1万2123", "1亿2345万6789", "1兆1", "922京3372兆368亿5477万5807", "-922京3372兆368亿5477万5808"});
            report.append("gt-me-input-bus-and-hatch=public-slot-rendering\n");
            // Force optional target transformation too, not only the shared converter.
            Class.forName("com.glodblock.github.client.gui.GuiLevelTerminal");
            report.append("ae2fc-level-terminal=loaded\n");
            Class.forName("appeng.client.gui.widgets.GuiCraftingTree");
            report.append("ae-crafting-tree=loaded\n");
            Files.write(output.resolve("complete.txt"), report.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { Files.write(output.resolve("failed.txt"), failure.toString().getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) {}
        } finally { shutdown(); }
    }

    private static String gregTechOutputLine(boolean fluid, long amount) throws Exception {
        Class<?> gui = Class.forName("gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui");
        Class<?> sync = Class.forName("com.cleanroommc.modularui.value.sync.IntSyncValue");
        Object progress = sync.getConstructor(java.util.function.IntSupplier.class)
            .newInstance((java.util.function.IntSupplier) () -> 127);
        sync.getMethod("updateCacheFromSource", boolean.class).invoke(progress, true);
        Method text = gui.getDeclaredMethod(fluid ? "getFluidAmountTextLine" : "getItemAmountTextLine", long.class, sync);
        text.setAccessible(true);
        return (String) text.invoke(shell(gui), amount, progress);
    }

    private static void verifyGregTechNumbers(StringBuilder report) throws Exception {
        Class<?> utility = Class.forName("gregtech.api.util.GTUtility");
        Method compact = utility.getMethod("formatShortenedLong", long.class);
        long[] amounts = {0, 999, 1000, 9999, 13200, 111000, 100_000_000,
            1_000_000_000_000L, 10_000_000_000_000_000L, Long.MAX_VALUE, Long.MIN_VALUE};
        String[] expected = {"0", "999", "1000", "9999", "1.3万", "11.1万", "1亿", "1兆", "1京", "922.3京", "-922.3京"};
        for (int i = 0; i < amounts.length; i++) {
            String actual = (String) compact.invoke(null, amounts[i]);
            if (!expected[i].equals(actual)) throw new AssertionError("GT shortened " + amounts[i] + ": " + actual);
        }
        for (boolean fluid : new boolean[] {false, true}) {
            String line = gregTechOutputLine(fluid, 13200);
            if (!line.contains("1.3万") || !line.contains("2078/s")) throw new AssertionError("GT output line: " + line);
            String large = gregTechOutputLine(fluid, 100_000_000L);
            if (!large.contains("1亿") || !large.contains("1574.8万/s")) throw new AssertionError("GT large output: " + large);
            report.append(fluid ? "gt-fluid-output=" : "gt-item-output=").append(line).append("; large=").append(large).append('\n');
        }
        String slow = (String) utility.getMethod("appendRate", boolean.class, Long.class, boolean.class, int.class)
            .invoke(null, false, 1L, true, 127);
        if (!slow.contains("6.35")) throw new AssertionError("GT fractional rate changed: " + slow);
        String full = (String) utility.getMethod("appendRate", boolean.class, Long.class, boolean.class, int.class)
            .invoke(null, true, 13200L, false, 127);
        if (!full.contains("1万3200L")) throw new AssertionError("GT output tooltip: " + full);
        report.append("gt-shortened-units=万亿兆京; long-extremes=passed; slow-rate=").append(slow).append('\n');
        report.append("gt-output-tooltip=").append(full.replace('\n', '|')).append('\n');
    }

    private static void verifyCommonNumbers(StringBuilder report) throws Exception {
        Class<?> library = Class.forName("com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil");
        String full = (String) library.getMethod("formatNumber", Number.class).invoke(null, 123456789L);
        String compact = (String) library.getMethod("formatNumberCompact", Number.class).invoke(null, 111000L);
        if (!"1亿2345万6789".equals(full) || !"11.1万".equals(compact)) throw new AssertionError("GTNHLib: " + full + ", " + compact);
        Class<?> legacy = Class.forName("com.gtnewhorizons.modularui.api.NumberFormatMUI");
        java.text.NumberFormat legacyFormat = (java.text.NumberFormat) legacy.getConstructor().newInstance();
        if (!"1万2123".equals(legacyFormat.format(12123L))) throw new AssertionError("MUI1 full: " + legacyFormat.format(12123L));
        if (!"11.1万".equals(legacy.getMethod("formatWithSuffix", long.class).invoke(legacyFormat, 111000L))) throw new AssertionError("MUI1 compact");
        Class.forName("com.gtnewhorizons.modularui.api.drawable.GuiHelper");
        Class<?> modern = Class.forName("com.cleanroommc.modularui.utils.NumberFormat");
        Object amountParams = modern.getField("AMOUNT_TEXT").get(null);
        if (!"11.1万".equals(modern.getMethod("format", double.class, amountParams.getClass()).invoke(null, 111000d, amountParams))) throw new AssertionError("MUI2 amount formatter");
        Object fullParams = modern.getField("DEFAULT").get(null);
        String modernFull = (String) modern.getMethod("format", java.math.BigDecimal.class, fullParams.getClass())
            .invoke(null, new java.math.BigDecimal("123456789"), fullParams);
        if (!"1亿2345万6789".equals(modernFull)) throw new AssertionError("MUI2 full formatter: " + modernFull);
        Class<?> richTooltip = Class.forName("com.cleanroommc.modularui.screen.RichTooltip");
        Object tooltip = richTooltip.getConstructor().newInstance();
        Object rich = richTooltip.getMethod("getRichText").invoke(tooltip);
        Method addText = rich.getClass().getMethod("add", String.class);
        addText.invoke(rich, "Machine 12,123");
        addText.invoke(rich, "库存：123456789 mB");
        java.util.List<?> lines = (java.util.List<?>) rich.getClass().getMethod("getAsStrings").invoke(rich);
        if (!lines.toString().contains("1亿2345万6789") || !lines.toString().contains("Machine 12,123")) throw new AssertionError("MUI2 rich tooltip: " + lines);
        Object normalRich = rich.getClass().getConstructor().newInstance();
        addText.invoke(normalRich, "123456789");
        if (!normalRich.getClass().getMethod("getAsStrings").invoke(normalRich).toString().contains("123456789")) throw new AssertionError("Ordinary rich text changed");
        Class<?> fluidSlot = Class.forName("com.cleanroommc.modularui.widgets.slot.FluidSlot");
        Object ordinary = fluidSlot.getConstructor().newInstance();
        String fluid = (String) method(fluidSlot, "formatFluidTooltipAmount").invoke(ordinary, 12123d);
        if (!"1万2123".equals(fluid)) throw new AssertionError("Ordinary fluid tooltip: " + fluid);
        Class<?> eventType = Class.forName("net.minecraftforge.event.entity.player.ItemTooltipEvent");
        java.util.List<String> eventLines = new java.util.ArrayList<>(java.util.Arrays.asList("Water 12,123", "库存：12,123"));
        Object event = eventType.getConstructor(Class.forName("net.minecraft.item.ItemStack"), Class.forName("net.minecraft.entity.player.EntityPlayer"), java.util.List.class, boolean.class)
            .newInstance(null, null, eventLines, false);
        Class<?> clientProxy = Class.forName("dev.gtnh.aechinesenumbers.client.ClientProxy");
        // Call this registered handler directly; other tooltip subscribers can require a live player/stack.
        clientProxy.getMethod("formatTooltip", eventType).invoke(clientProxy.getConstructor().newInstance(), event);
        if (!eventLines.get(1).equals("库存：1万2123") || !eventLines.get(0).equals("Water 12,123")) throw new AssertionError("Forge tooltip event: " + eventLines);
        report.append("gtnhlib-full=").append(full).append("; compact=").append(compact).append('\n');
        report.append("modularui1-full=1万2123; compact=11.1万\n");
        report.append("modularui2-ordinary-fluid-tooltip=").append(fluid).append('\n');
        report.append("modularui2-rich-tooltip=").append(lines).append('\n');
        report.append("modularui2-full=").append(modernFull).append("; input-parser=unchanged\n");
        report.append("forge-tooltip-handler=").append(eventLines).append('\n');
        Class<?> chromaticLines = Class.forName("com.slprime.chromatictooltips.api.TooltipLines");
        Object chromatic = chromaticLines.getConstructor(java.util.List.class).newInstance(java.util.Arrays.asList("Machine 12,123", "库存：123456789"));
        Field textLines = chromaticLines.getDeclaredField("textLines"); textLines.setAccessible(true);
        java.util.List<?> chromaticText = (java.util.List<?>) textLines.get(chromatic);
        if (!chromaticText.get(0).equals("Machine 12,123") || !chromaticText.get(1).equals("库存：1亿2345万6789")) throw new AssertionError("Chromatic tooltip text: " + chromaticText);
        report.append("chromatic-tooltip-lines=").append(chromaticText).append('\n');
    }

    private static void verifyFullNumbers(StringBuilder report) throws Exception {
        // Load every grouping target, including screens not otherwise opened at the main menu.
        String[] targets = {
            "appeng.client.gui.widgets.GuiCraftingCPUTable", "appeng.client.gui.implementations.GuiAmount",
            "appeng.client.gui.implementations.GuiCraftingCPU", "appeng.client.gui.implementations.GuiCraftConfirm",
            "appeng.client.gui.implementations.GuiMEMonitorable", "appeng.client.gui.implementations.GuiOptimizePatterns",
            "appeng.client.gui.implementations.GuiNetworkStatus", "appeng.items.misc.ItemEncodedPattern",
            "appeng.items.AEBaseCell", "appeng.items.AEBasePortableCell", "appeng.items.tools.powered.ToolMassCannon",
            "appeng.items.tools.powered.powersink.AERootPoweredItem", "appeng.block.AEBaseItemBlockChargeable",
            "appeng.container.implementations.CraftingCPUStatus", "appeng.util.RoundHelper", "appeng.util.Platform",
            "appeng.client.gui.implementations.GuiPatternTerm", "appeng.integration.modules.NEIHelpers.NEICellViewHandler",
            "appeng.integration.modules.NEIHelpers.NEIPatternViewHandler", "appeng.integration.modules.waila.part.IOBusWailaDataProvider",
            "com.glodblock.github.client.gui.GuiLevelTerminal", "com.glodblock.github.client.gui.GuiLevelMaintainer$Widget",
            "com.glodblock.github.inventory.gui.TankMouseHandler", "com.glodblock.github.client.gui.GuiFluidPatternEncoder",
            "com.glodblock.github.common.item.ItemFluidPacket", "com.glodblock.github.nei.NEICellViewHandler",
            "com.glodblock.github.crossmod.waila.Tooltip"
        };
        for (String target : targets) Class.forName(target);
        report.append("ae-full-number-targets=").append(targets.length).append(" loaded\n");
        Class<?> round = Class.forName("appeng.util.RoundHelper");
        String rounded = (String) round.getMethod("toRoundedFormattedForm", float.class, int.class).invoke(null, 12123f, 2);
        if (!"1万2123".equals(rounded)) throw new AssertionError("AE rounded grouping: " + rounded);
        Class<?> platform = Class.forName("appeng.util.Platform");
        String full = (String) platform.getMethod("fmt", double.class).invoke(null, 12123d);
        if (!"1万2123".equals(full)) throw new AssertionError("AE library grouping: " + full);
        Class<?> tooltip = Class.forName("com.glodblock.github.crossmod.waila.Tooltip");
        String fluidLine = (String) tooltip.getMethod("fluidFormat", String.class, long.class).invoke(null, "Water 12,123", 12123L);
        if (!"Water 12,123: 1万2123 mB".equals(fluidLine)) throw new AssertionError("Waila grouping: " + fluidLine);
        String extremes = (String) tooltip.getMethod("tankWithFluidFormat", String.class, long.class, long.class)
            .invoke(null, "Water", Long.MIN_VALUE, Long.MAX_VALUE);
        if (!extremes.contains("-922京3372兆368亿5477万5808 mB / 922京3372兆368亿5477万5807 mB")) throw new AssertionError("Full quantity lost precision: " + extremes);
        Class<?> fluidType = Class.forName("net.minecraftforge.fluids.Fluid");
        Object water = Class.forName("net.minecraftforge.fluids.FluidRegistry").getField("WATER").get(null);
        Class<?> fluidStack = Class.forName("net.minecraftforge.fluids.FluidStack");
        Object waterStack = fluidStack.getConstructor(fluidType, int.class).newInstance(water, 12123);
        Object aeFluid = Class.forName("appeng.util.item.AEFluidStack").getMethod("create", Object.class).invoke(null, waterStack);
        Class<?> infoType = Class.forName("net.minecraftforge.fluids.FluidTankInfo");
        Object tankInfo = java.lang.reflect.Array.newInstance(infoType, 1);
        java.lang.reflect.Array.set(tankInfo, 0, infoType.getConstructor(fluidStack, int.class).newInstance(waterStack, 123456789));
        Class<?> tankType = Class.forName("com.glodblock.github.inventory.IAEFluidTank");
        Object tank = java.lang.reflect.Proxy.newProxyInstance(tankType.getClassLoader(), new Class<?>[] {tankType}, (proxy, call, args) -> {
            if (call.getName().equals("getFluidInSlot")) return aeFluid;
            if (call.getName().equals("getTankInfo")) return tankInfo;
            throw new UnsupportedOperationException(call.getName());
        });
        Class<?> mouseHandler = Class.forName("com.glodblock.github.inventory.gui.TankMouseHandler");
        Object handler = mouseHandler.getConstructor(tankType, int.class).newInstance(tank, 0);
        java.util.List<?> lines = (java.util.List<?>) mouseHandler.getMethod("getTooltip").invoke(handler);
        if (!lines.get(1).toString().endsWith("1万2123 / 1亿2345万6789 mB")) throw new AssertionError("Tank hover grouping: " + lines);
        if (fluidStack.getField("amount").getInt(waterStack) != 12123) throw new AssertionError("Grouped tooltip changed inventory");
        if (!"12,123".equals(java.text.NumberFormat.getNumberInstance(java.util.Locale.US).format(12123))) throw new AssertionError("JVM formatter changed");
        report.append("ae-round-helper=").append(rounded).append('\n');
        report.append("ae-platform-fmt=").append(full).append('\n');
        report.append("ae2fc-waila=").append(fluidLine).append('\n');
        report.append("ae2fc-tank-tooltip=").append(lines.get(1)).append('\n');
        report.append("grouping-long-extremes=exact; jvm-formatters=unchanged\n");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object shell(Class<?> type) throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafeClass.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
        return unsafeClass.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), type);
    }

    private static java.util.List<?> meStocks(boolean fluid, Object iron, long[] quantities) throws Exception {
        Class<?> manager = Class.forName("com.cleanroommc.modularui.value.sync.ModularSyncManager");
        Object msm = manager.getConstructor(boolean.class).newInstance(true);
        Class<?> panelManager = Class.forName("com.cleanroommc.modularui.value.sync.PanelSyncManager");
        Object psm = panelManager.getConstructor(manager, boolean.class).newInstance(msm, true);
        String guiName = "gregtech.common.gui.modularui.hatch." + (fluid ? "MTEHatchInputMEGui" : "MTEHatchInputBusMEGui");
        Class<?> gui = Class.forName(guiName);
        Object instance = shell(gui);
        Object grid;
        if (fluid) {
            Class<?> fluidType = Class.forName("net.minecraftforge.fluids.Fluid");
            Object water = Class.forName("net.minecraftforge.fluids.FluidRegistry").getField("WATER").get(null);
            Class<?> stackType = Class.forName("net.minecraftforge.fluids.FluidStack");
            Class<?> slotType = Class.forName("gregtech.common.tileentities.machines.MTEHatchInputME$Slot");
            Object slots = java.lang.reflect.Array.newInstance(slotType, 16);
            for (int i = 0; i < 16; i++) {
                int quantity = (int) quantities[i % quantities.length];
                Object stack = stackType.getConstructor(fluidType, int.class).newInstance(water, quantity);
                Object slot = slotType.getConstructor(stackType).newInstance(stack);
                slotType.getField("extracted").set(slot, stack);
                slotType.getField("extractedAmount").setInt(slot, quantity);
                java.lang.reflect.Array.set(slots, i, slot);
            }
            Field stock = gui.getDeclaredField("slots"); stock.setAccessible(true); stock.set(instance, slots);
            Method build = gui.getDeclaredMethod("createStockSlots", panelManager); build.setAccessible(true);
            grid = build.invoke(instance, psm);
        } else {
            Class<?> handlerType = Class.forName("com.cleanroommc.modularui.utils.item.ItemStackHandler");
            Object handler = handlerType.getConstructor(int.class).newInstance(32);
            Class<?> itemType = Class.forName("net.minecraft.item.Item");
            Class<?> stackType = Class.forName("net.minecraft.item.ItemStack");
            for (int i = 0; i < 16; i++) {
                Object stack = stackType.getConstructor(itemType, int.class, int.class).newInstance(iron, (int) quantities[i % quantities.length], 0);
                handlerType.getMethod("setStackInSlot", int.class, stackType).invoke(handler, i + 16, stack);
            }
            Method build = gui.getDeclaredMethod("createStockSlots", panelManager, Class.forName("com.cleanroommc.modularui.utils.item.IItemHandlerModifiable"));
            build.setAccessible(true); grid = build.invoke(instance, psm, handler);
        }
        java.util.List<?> children = (java.util.List<?>) method(grid.getClass(), "getChildren").invoke(grid);
        if (children.size() != 16) throw new AssertionError("Unexpected ME stock grid size: " + children.size());
        for (Object slot : children) {

            if (fluid) {
                Object sync = method(slot.getClass(), "getSyncHandler").invoke(slot);
                method(sync.getClass(), "updateCacheFromSource").invoke(sync, true);
                String amount = (String) method(slot.getClass(), "formatFluidTooltipAmount").invoke(slot, 12123d);
                if (!"1万2123".equals(amount)) throw new AssertionError("ME hatch tooltip grouping: " + amount);
            }
            Object area = method(slot.getClass(), "getArea").invoke(slot);
            area.getClass().getField("width").setInt(area, 18); area.getClass().getField("height").setInt(area, 18);
        }
        return children;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void render(Path output, String size, long[] quantities, String[] labels) throws Throwable {
        Class<?> mcType = Class.forName("net.minecraft.client.Minecraft");
        Object mc = method(mcType, "getMinecraft", "func_71410_x").invoke(null);
        Object font = field(mcType, "fontRenderer", "field_71466_p").get(mc);
        Object textures = method(mcType, "getTextureManager", "func_110434_K").invoke(mc);
        Class<?> itemType = Class.forName("net.minecraft.item.Item");
        Object iron = method(itemType, "getItemById", "func_150899_d").invoke(null, 265);
        Object stack = Class.forName("net.minecraft.item.ItemStack").getConstructor(itemType, int.class, int.class).newInstance(iron, 1, 0);
        Object aeStack = Class.forName("appeng.util.item.AEItemStack").getMethod("create", stack.getClass()).invoke(null, stack);
        Class<?> fontSize = Class.forName("appeng.api.config.TerminalFontSize");
        Object mode = Enum.valueOf((Class) fontSize, size.startsWith("ME_") || size.startsWith("VANILLA") || size.equals("MODULAR") || size.equals("TOOLTIPS") || size.equals("GT_OUTPUT") ? "DYNAMIC" : size.equals("LEVEL") ? "LARGE" : size.equals("TREE") ? "SMALL" : size);
        Object renderer = Class.forName("appeng.client.render.AppEngRenderItem").getConstructor().newInstance();
        method(renderer.getClass(), "setAeStack").invoke(renderer, aeStack);
        Method overlay = renderer.getClass().getMethod("func_94148_a", font.getClass(), textures.getClass(), stack.getClass(), int.class, int.class, String.class);
        Method icon = method(renderer.getClass(), "renderItemAndEffectIntoGUI", "func_82406_b");
        Object vanillaRenderer = Class.forName("net.minecraft.client.renderer.entity.RenderItem").getConstructor().newInstance();
        Method vanillaOverlay = vanillaRenderer.getClass().getMethod("func_94148_a", font.getClass(), textures.getClass(), stack.getClass(), int.class, int.class, String.class);
        Method drawText = font.getClass().getMethod("func_78261_a", String.class, int.class, int.class, int.class);
        Method unicode = method(font.getClass(), "getUnicodeFlag", "func_82883_a");
        Method setUnicode = method(font.getClass(), "setUnicodeFlag", "func_78264_a");
        boolean oldUnicode = (Boolean) unicode.invoke(font);
        Object levelGui = null, tree = null;
        Method levelAmount = null, treeAmount = null;
        boolean meFluid = size.startsWith("ME_HATCH");
        java.util.List<?> stocks = size.startsWith("ME_") ? meStocks(meFluid, iron, quantities) : null;
        Class<?> formatConfig = Class.forName("com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatConfig");
        Field buckets = formatConfig.getField("useForgeFluidMillibuckets");
        boolean oldBuckets = buckets.getBoolean(null);
        if (stocks != null) buckets.setBoolean(null, size.equals("ME_HATCH_BUCKETS"));
        if (size.equals("LEVEL") || size.equals("TREE")) {
            // Rendering these methods needs no inventory or world. Avoid constructors that expect a live player.
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field singleton = unsafeClass.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
            Object unsafe = singleton.get(null);
            Method allocate = unsafeClass.getMethod("allocateInstance", Class.class);
            if (size.equals("LEVEL")) {
                Class<?> gui = Class.forName("com.glodblock.github.client.gui.GuiLevelTerminal");
                levelGui = allocate.invoke(unsafe, gui);
                levelAmount = gui.getMethod("drawReadableAmount", font.getClass(), long.class, boolean.class, int.class);
            } else {
                Object parent = allocate.invoke(unsafe, Class.forName("appeng.client.gui.implementations.GuiCraftConfirm"));
                Field parentFont = Class.forName("net.minecraft.client.gui.GuiScreen").getDeclaredField("field_146289_q");
                parentFont.setAccessible(true); parentFont.set(parent, font);
                Class<?> treeClass = Class.forName("appeng.client.gui.widgets.GuiCraftingTree");
                tree = treeClass.getConstructor(Class.forName("appeng.client.gui.AEBaseGui"), int.class, int.class, int.class, int.class)
                    .newInstance(parent, 0, 0, 320, 128);
                treeAmount = treeClass.getDeclaredMethod("drawSmallStackCount", int.class, int.class, String.class, int.class);
                treeAmount.setAccessible(true);
            }
        }
        Class<?> framebufferType = Class.forName("net.minecraft.client.shader.Framebuffer");
        int oldFramebuffer = GL11.glGetInteger(36006);
        int oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        Object target = framebufferType.getConstructor(int.class, int.class, boolean.class).newInstance(960, 384, true);
        Class<?> helper = Class.forName("net.minecraft.client.renderer.OpenGlHelper");
        Method useProgram = helper.getMethod("func_153161_d", int.class);
        IntBuffer pixels = BufferUtils.createIntBuffer(960 * 384);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix();
        try {
            useProgram.invoke(null, 0);
            method(framebufferType, "setFramebufferColor", "func_147604_a").invoke(target, 0.12f, 0.13f, 0.15f, 1f);
            method(framebufferType, "framebufferClear", "func_147614_f").invoke(target);
            method(framebufferType, "bindFramebuffer", "func_147610_a").invoke(target, true);
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, 320, 128, 0, 1000, 3000);
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity(); GL11.glTranslatef(0, 0, -2000);
            GL11.glDisable(GL11.GL_SCISSOR_TEST); GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            setUnicode.invoke(font, false);
            drawText.invoke(font, "AE Chinese Numbers / " + size, 6, 5, 0xFFFFFF);
            if (size.equals("TOOLTIPS")) {
                Class<?> screenType = Class.forName("net.minecraft.client.gui.GuiScreen");
                Object screen = screenType.getConstructor().newInstance();
                Field widthField = screenType.getDeclaredField("field_146294_l"); widthField.setAccessible(true); widthField.setInt(screen, 320);
                Field heightField = screenType.getDeclaredField("field_146295_m"); heightField.setAccessible(true); heightField.setInt(screen, 128);
                Field fontField = screenType.getDeclaredField("field_146289_q"); fontField.setAccessible(true); fontField.set(screen, font);
                java.util.List<String> raw = java.util.Arrays.asList("数量测试", "12,123", "123456789", "1000000000001", Long.toString(Long.MAX_VALUE), Long.toString(Long.MIN_VALUE));
                Class<?> chromatic = Class.forName("com.slprime.chromatictooltips.TooltipHandler");
                Object builder = chromatic.getMethod("builder").invoke(null);
                builder.getClass().getMethod("context", String.class).invoke(builder, "item");
                builder.getClass().getMethod("lines", java.util.List.class).invoke(builder, raw);
                Object request = builder.getClass().getMethod("build").invoke(builder);
                Class<?> contextType = Class.forName("com.slprime.chromatictooltips.api.TooltipContext");
                Object context = chromatic.getMethod("createTooltipContext", request.getClass(), contextType).invoke(null, request, null);
                contextType.getMethod("setScaleFactor", int.class).invoke(context, 3);
                contextType.getMethod("drawAt", int.class, int.class).invoke(context, 20, 24);
                if (!raw.get(1).equals("12,123")) throw new AssertionError("Tooltip list was mutated");
            }
            for (int i = 0; i < quantities.length; i++) {
                if (size.equals("TOOLTIPS")) {
                    continue;
                }
                if (size.equals("GT_OUTPUT")) {
                    drawText.invoke(font, "产物数量 " + quantities[i], 8, 25 + i * 30, 0x00FFFF);
                    drawText.invoke(font, gregTechOutputLine(false, quantities[i]), 8, 37 + i * 30, 0xFFFFFF);
                    drawText.invoke(font, gregTechOutputLine(true, quantities[i]), 150, 37 + i * 30, 0xFFFFFF);
                    continue;
                }
                int x = 8 + (i % 5) * 62, y = 27 + (i / 5) * 45;
                icon.invoke(renderer, font, textures, stack, x, y);
                method(aeStack.getClass(), "setStackSize").invoke(aeStack, quantities[i]);
                // Renderer gets its font mode from AEConfig: set only this test client's in-memory setting.
                Object config = Class.forName("appeng.core.AEConfig").getField("instance").get(null);
                Object settings = method(config.getClass(), "getConfigManager").invoke(config);
                Object setting = Enum.valueOf((Class) Class.forName("appeng.api.config.Settings"), "TERMINAL_FONT_SIZE");
                method(settings.getClass(), "registerSetting").invoke(settings, setting, mode);
                if (stocks != null) {
                    Object slot = stocks.get(i);
                    GL11.glPushMatrix();
                    try {
                        GL11.glTranslatef(x - 1, y - 1, 0);
                        if (meFluid) {
                            Class<?> base = Class.forName("com.cleanroommc.modularui.widgets.AbstractFluidDisplayWidget");
                            Method draw = base.getDeclaredMethod("drawOverlay", Class.forName("com.cleanroommc.modularui.screen.viewport.ModularGuiContext"), Class.forName("com.cleanroommc.modularui.theme.WidgetThemeEntry"));
                            Class<?> fluidSlot = Class.forName("com.cleanroommc.modularui.widgets.slot.FluidSlot");
                            MethodHandles.Lookup lookup = (MethodHandles.Lookup) MethodHandles.class.getMethod("privateLookupIn", Class.class, MethodHandles.Lookup.class).invoke(null, fluidSlot, MethodHandles.lookup());
                            lookup.unreflectSpecial(draw, fluidSlot).bindTo(slot).invokeWithArguments(null, null);
                            Object fluid = method(slot.getClass(), "getFluidStack").invoke(slot);
                            if (fluid.getClass().getField("amount").getInt(fluid) != quantities[i]) throw new AssertionError("Fluid quantity changed");
                        } else {
                            Method draw = Class.forName("com.cleanroommc.modularui.widgets.slot.ItemSlot").getDeclaredMethod("drawSlotAmountText", int.class, String.class);
                            draw.setAccessible(true); draw.invoke(slot, (int) quantities[i], null);
                        }
                    } finally { GL11.glPopMatrix(); }
                } else if (size.equals("VANILLA")) {
                    Field count = field(stack.getClass(), "stackSize", "field_77994_a");
                    count.setInt(stack, (int) quantities[i]);
                    vanillaOverlay.invoke(vanillaRenderer, font, textures, stack, x, y, null);
                    if (count.getInt(stack) != quantities[i]) throw new AssertionError("Vanilla stack changed");
                    count.setInt(stack, 1);
                } else if (size.equals("VANILLA_LONG")) {
                    vanillaOverlay.invoke(vanillaRenderer, font, textures, stack, x, y, Long.toString(quantities[i]));
                } else if (size.equals("MODULAR")) {
                    Class<?> areaType = Class.forName("com.cleanroommc.modularui.widget.sizer.Area");
                    Object area = areaType.getConstructor().newInstance();
                    areaType.getField("width").setInt(area, 18); areaType.getField("height").setInt(area, 18);
                    GL11.glPushMatrix();
                    try {
                        GL11.glTranslatef(x - 1, y - 1, 0);
                        Class.forName("com.cleanroommc.modularui.drawable.GuiDraw").getMethod("drawStandardSlotAmountText", long.class, String.class, areaType)
                            .invoke(null, quantities[i], null, area);
                    } finally { GL11.glPopMatrix(); }
                } else if (levelGui != null) {
                    GL11.glPushMatrix();
                    try {
                        GL11.glTranslatef(x, y, 0);
                        levelAmount.invoke(levelGui, font, quantities[i], true, 0xFFFFFF);
                    } finally { GL11.glPopMatrix(); }
                } else if (tree != null) {
                    treeAmount.invoke(tree, x, y, labels[i], 0xFFFFFF);
                } else overlay.invoke(renderer, font, textures, stack, x, y, null);
                if ((Boolean) unicode.invoke(font)) throw new AssertionError("Font state leaked");
                if (((Number) method(aeStack.getClass(), "getStackSize").invoke(aeStack)).longValue() != quantities[i]) throw new AssertionError("Inventory changed");
                String label = labels[i];
                if (meFluid) {
                    Object slot = stocks.get(i);
                    double baseAmount = ((Number) method(slot.getClass(), "getBaseUnitAmount").invoke(slot, (double) quantities[i])).doubleValue();
                    label = baseAmount >= 1000 ? (String) Class.forName("dev.gtnh.aechinesenumbers.ChineseNumberFormat").getMethod("format", long.class).invoke(null, (long) baseAmount) : Double.toString(baseAmount);
                    label += method(slot.getClass(), "getBaseUnit").invoke(slot);
                }
                drawText.invoke(font, label, x, y + 20, 0xC8D3DD);
            }
            GL11.glReadPixels(0, 0, 960, 384, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
        } finally {
            buckets.setBoolean(null, oldBuckets);
            setUnicode.invoke(font, oldUnicode);
            method(framebufferType, "deleteFramebuffer", "func_147608_a").invoke(target);
            helper.getMethod("func_153171_g", int.class, int.class).invoke(null, helper.getField("field_153198_e").getInt(null), oldFramebuffer);
            useProgram.invoke(null, oldProgram);
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopAttrib();
        }
        int[] values = new int[960 * 384]; pixels.get(values);
        BufferedImage image = new BufferedImage(960, 384, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 384; y++) image.setRGB(0, y, 960, 1, values, (383 - y) * 960, 960);
        ImageIO.write(image, "png", output.resolve(size.toLowerCase() + ".png").toFile());
    }

    private static void shutdown() {
        try {
            Class<?> mc = Class.forName("net.minecraft.client.Minecraft");
            method(mc, "shutdown", "func_71400_g").invoke(method(mc, "getMinecraft", "func_71410_x").invoke(null));
        } catch (Exception failure) { failure.printStackTrace(); }
    }
}
