package dev.gtnh.factoryautomation.ae.web;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.parts.IPatternTerminal;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEStack;
import appeng.api.util.IInterfaceViewable;
import appeng.helpers.PatternEncodingHelper;
import appeng.parts.reporting.PartPatternTerminal;
import appeng.parts.reporting.PartPatternTerminalEx;
import appeng.util.item.AEItemStack;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebJson;
import dev.gtnh.portprobe.api.web.WebSearch;
import dev.gtnh.portprobe.api.web.WebUser;

final class AeWebPatterns {

    private static final Map<IInterfaceViewable, String> ids = new java.util.WeakHashMap<>();

    static void clear() {
        ids.clear();
    }

    private static Map<String, IInterfaceViewable> providers(TileWebInterface tile) throws Exception {
        Map<String, IInterfaceViewable> out = new LinkedHashMap<>();
        for (Class<? extends IInterfaceViewable> type : AEApi.instance()
            .registries()
            .interfaceTerminal()
            .getSupportedClasses())
            for (IGridNode node : tile.getProxy()
                .getGrid()
                .getMachines(type)) {
                    if (!node.isActive() || !(node.getMachine() instanceof IInterfaceViewable)) continue;
                    IInterfaceViewable provider = (IInterfaceViewable) node.getMachine();
                    if (!provider.shouldDisplay() || provider.getPatterns() == null
                        || provider.getTileEntity() == null
                        || provider.getTileEntity()
                            .isInvalid())
                        continue;
                    out.put(
                        ids.computeIfAbsent(
                            provider,
                            p -> UUID.randomUUID()
                                .toString()),
                        provider);
                    if (out.size() >= 512) return out;
                }
        return out;
    }

    private static IInterfaceViewable provider(TileWebInterface tile, JsonObject input) throws Exception {
        IInterfaceViewable provider = providers(tile).get(WebJson.text(input, "interface", ""));
        if (provider == null) throw new WebFailure(409, "interface_unavailable");
        return provider;
    }

    static JsonObject interfaces(TileWebInterface tile, JsonObject parameters) throws Exception {
        String query = WebJson.text(parameters, "q", "");
        int offset = WebJson.integer(parameters, "offset", 0, 0, 512);
        int limit = WebJson.integer(parameters, "limit", 40, 1, 80);
        JsonArray rows = new JsonArray();
        int total = 0;
        for (Map.Entry<String, IInterfaceViewable> entry : providers(tile).entrySet()) {
            IInterfaceViewable provider = entry.getValue();
            // Empty searches can page before decoding every pattern in the network.
            if (query.isEmpty() && (total < offset || rows.size() >= limit)) {
                total++;
                continue;
            }
            IInventory inventory = provider.getPatterns();
            JsonObject row = new JsonObject();
            row.addProperty("id", entry.getKey());
            ItemStack display = provider.getDisplayRep();
            JsonObject representation = display == null ? null : WebCatalog.describe(display, 1);
            String raw = provider.getRawName();
            String name = raw;
            if (representation != null && raw.equals(display.getUnlocalizedName())) name = representation.get("name")
                .getAsString();
            net.minecraft.util.IChatComponent suffixText = provider.getNameSuffix();
            String suffix = suffixText == null ? "" : suffixText.getUnformattedText();
            if (!suffix.isEmpty()) name += " " + suffix;
            row.addProperty("name", name);
            if (representation != null) row.add("display", representation);
            row.addProperty("rows", provider.rows());
            row.addProperty("rowSize", provider.rowSize());
            row.addProperty("priority", provider.getPriority());
            row.addProperty(
                "location",
                provider.getLocation().x + ", " + provider.getLocation().y + ", " + provider.getLocation().z);
            boolean matches = WebSearch.matches(name, query)
                || representation != null && WebCatalog.matches(representation, query);
            JsonArray slots = new JsonArray();
            int count = Math.min(256, Math.min(provider.numSlots(), inventory.getSizeInventory()));
            for (int i = 0; i < count; i++) {
                JsonObject slot = new JsonObject();
                slot.addProperty("slot", i);
                ItemStack stack = inventory.getStackInSlot(i);
                if (stack != null) {
                    slot.add("item", WebCatalog.describe(stack, stack.stackSize));
                    ICraftingPatternDetails details = details(stack, tile);
                    if (details != null) {
                        JsonArray outputs = array(details.getCondensedAEOutputs());
                        slot.add("outputs", outputs);
                        for (JsonElement item : outputs)
                            if (item.isJsonObject() && WebCatalog.matches(item.getAsJsonObject(), query))
                                matches = true;
                    }
                }
                slots.add(slot);
            }
            if (!matches) continue;
            row.add("slots", slots);
            if (total >= offset && rows.size() < limit) rows.add(row);
            total++;
        }
        JsonObject result = new JsonObject();
        result.add("interfaces", rows);
        result.addProperty("total", total);
        return result;
    }

    static ICraftingPatternDetails details(ItemStack stack, TileWebInterface tile) {
        if (stack == null || !(stack.getItem() instanceof ICraftingPatternItem)) return null;
        try {
            return ((ICraftingPatternItem) stack.getItem()).getPatternForItem(stack, tile.getWorldObj());
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static JsonArray array(IAEStack<?>[] stacks) {
        JsonArray list = new JsonArray();
        for (IAEStack<?> stack : stacks) list
            .add(stack == null ? com.google.gson.JsonNull.INSTANCE : AeWebServer.describe(stack, stack.getStackSize()));
        return list;
    }

    static JsonObject pattern(TileWebInterface tile, JsonObject parameters) throws Exception {
        JsonObject result = new JsonObject();
        appeng.api.storage.data.IAEItemStack blank = IPatternTerminal.createBlankPattern();
        appeng.api.storage.data.IAEItemStack available = tile.getProxy()
            .getStorage()
            .getItemInventory()
            .getStorageList()
            .findPrecise(blank);
        result.add(
            "blankPattern",
            WebCatalog.describe(blank.getItemStack(), available == null ? 0 : available.getStackSize()));
        result.addProperty(
            "normalInputs",
            PartPatternTerminal.patternInputsWidth * PartPatternTerminal.patternInputsHeigh);
        result.addProperty("normalOutputs", PartPatternTerminal.patternOutputsHeigh);
        result.addProperty(
            "expandedInputs",
            PartPatternTerminalEx.exPatternInputsWidth * PartPatternTerminalEx.exPatternInputsHeigh
                * PartPatternTerminalEx.exPatternInputsPages);
        result.addProperty(
            "expandedOutputs",
            PartPatternTerminalEx.exPatternOutputsHeigh * PartPatternTerminalEx.exPatternOutputPages);
        result.addProperty("expandedPages", PartPatternTerminalEx.exPatternInputsPages);
        if (WebJson.text(parameters, "interface", "")
            .isEmpty()) return result;
        IInterfaceViewable provider = provider(tile, parameters);
        int slot = WebJson.integer(
            parameters,
            "slot",
            0,
            0,
            Math.min(
                provider.numSlots(),
                provider.getPatterns()
                    .getSizeInventory())
                - 1);
        ItemStack stack = provider.getPatterns()
            .getStackInSlot(slot);
        result.addProperty("interface", WebJson.text(parameters, "interface", ""));
        result.addProperty("slot", slot);
        result.addProperty("expectedKey", stack == null ? "" : WebCatalog.key(stack));
        ICraftingPatternDetails details = details(stack, tile);
        if (stack != null && details == null) result.addProperty("invalid", true);
        if (details != null) {
            result.add("inputs", array(details.getAEInputs()));
            result.add("outputs", array(details.getAEOutputs()));
            result.addProperty("crafting", details.isCraftable());
            result.addProperty("substitute", details.canSubstitute());
            result.addProperty("beSubstitute", details.canBeSubstitute());
        }
        return result;
    }

    static JsonObject encode(WebUser user, TileWebInterface tile, JsonObject input) throws Exception {
        if (!AeWebServer.allowed(tile, user, SecurityPermissions.INJECT)) throw new WebFailure(403, "forbidden");
        IInterfaceViewable provider = provider(tile, input);
        IInventory destination = provider.getPatterns();
        int slot = WebJson
            .integer(input, "slot", 0, 0, Math.min(provider.numSlots(), destination.getSizeInventory()) - 1);
        ItemStack old = destination.getStackInSlot(slot);
        String expected = WebJson.text(input, "expectedKey", "");
        if (!expected.equals(old == null ? "" : WebCatalog.key(old))) throw new WebFailure(409, "slot_changed");
        if (old != null && (!IPatternTerminal.isEncodedPattern(old) || old.stackSize != 1
            || !WebJson.bool(input, "overwrite", false))) throw new WebFailure(409, "overwrite_required");
        boolean expanded = WebJson.bool(input, "expanded", false),
            crafting = WebJson.bool(input, "crafting", !expanded);
        if (expanded && crafting) throw new WebFailure(400, "invalid_pattern");
        PartPatternTerminal terminal = AeWebDraftTerminal.create(expanded, new ItemStack(WebContent.block));
        if (expanded) ((PartPatternTerminalEx) terminal).setInverted(WebJson.bool(input, "inverted", false));
        terminal.setCraftingRecipe(crafting);
        terminal.setSubstitution(WebJson.bool(input, "substitute", false));
        terminal.setCanBeSubstitution(WebJson.bool(input, "beSubstitute", true));
        fill(terminal, StorageName.CRAFTING_INPUT, input.getAsJsonArray("inputs"), crafting);
        fill(terminal, StorageName.CRAFTING_OUTPUT, input.getAsJsonArray("outputs"), false);
        terminal.getInventoryByName("pattern")
            .setInventorySlotContents(1, old == null ? null : old.copy());
        // Native encoding validates the workbench recipe and handles containers and blank-pattern energy costs.
        if (!PatternEncodingHelper.encode(
            terminal,
            tile.getProxy()
                .getEnergy(),
            tile.getProxy()
                .getStorage()
                .getItemInventory(),
            AeWebServer.source(user, tile),
            user.name,
            tile.getWorldObj())) throw new WebFailure(409, "invalid_or_missing_pattern");
        ItemStack encoded = terminal.getInventoryByName("pattern")
            .getStackInSlot(1);
        try {
            destination.setInventorySlotContents(slot, encoded);
            destination.markDirty();
            provider.getTileEntity()
                .markDirty();
        } catch (RuntimeException failed) {
            if (old == null) tile.getProxy()
                .getStorage()
                .getItemInventory()
                .injectItems(
                    IPatternTerminal.createBlankPattern(),
                    appeng.api.config.Actionable.MODULATE,
                    AeWebServer.source(user, tile));
            throw new WebFailure(409, "interface_write_failed");
        }
        JsonObject result = new JsonObject();
        result.addProperty("ok", true);
        result.add("pattern", WebCatalog.describe(encoded, 1));
        return result;
    }

    static JsonObject resize(WebUser user, TileWebInterface tile, JsonObject input) throws Exception {
        if (!AeWebServer.allowed(tile, user, SecurityPermissions.INJECT)) throw new WebFailure(403, "forbidden");
        IInterfaceViewable provider = provider(tile, input);
        int slot = WebJson.integer(
            input,
            "slot",
            -1,
            0,
            Math.min(
                provider.numSlots(),
                provider.getPatterns()
                    .getSizeInventory())
                - 1);
        if (slot < 0) throw new WebFailure(400, "invalid_request");
        ItemStack resized = resize(provider, slot, WebJson.text(input, "expectedKey", ""), input, tile.getWorldObj());
        JsonObject result = new JsonObject();
        result.addProperty("ok", true);
        result.add("pattern", WebCatalog.describe(resized, 1));
        return result;
    }

    static ItemStack resize(IInterfaceViewable provider, int slot, String expected, JsonObject input,
        net.minecraft.world.World world) {
        IInventory inventory = provider.getPatterns();
        ItemStack old = inventory.getStackInSlot(slot);
        if (old == null || !expected.equals(WebCatalog.key(old))) throw new WebFailure(409, "slot_changed");
        if (old.stackSize != 1 || !IPatternTerminal.isEncodedPattern(old)) throw new WebFailure(400, "invalid_pattern");
        // Some native decoders annotate invalid patterns; decode a copy so failed edits leave the slot intact.
        ICraftingPatternDetails details = ((ICraftingPatternItem) old.getItem()).getPatternForItem(old.copy(), world);
        ItemStack resized = AeWebPatternAmounts.resize(old, details, input);
        if (!(resized.getItem() instanceof ICraftingPatternItem item) || item.getPatternForItem(resized, world) == null
            || !inventory.isItemValidForSlot(slot, resized)) throw new WebFailure(409, "invalid_pattern");
        if (!ItemStack.areItemStacksEqual(old, inventory.getStackInSlot(slot)))
            throw new WebFailure(409, "slot_changed");
        try {
            inventory.setInventorySlotContents(slot, resized);
            if (!ItemStack.areItemStacksEqual(resized, inventory.getStackInSlot(slot)))
                throw new WebFailure(409, "interface_write_failed");
            inventory.markDirty();
            provider.getTileEntity()
                .markDirty();
        } catch (RuntimeException failure) {
            try {
                ItemStack current = inventory.getStackInSlot(slot);
                if (current == null || ItemStack.areItemStacksEqual(resized, current)) {
                    inventory.setInventorySlotContents(slot, old);
                    inventory.markDirty();
                }
            } catch (RuntimeException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw new WebFailure(409, "interface_write_failed");
        }
        return resized;
    }

    static JsonObject preview(TileWebInterface tile, JsonObject input) {
        JsonArray values = input.getAsJsonArray("inputs");
        if (values == null || values.size() > 9) throw new WebFailure(400, "invalid_pattern");
        ItemStack[] slots = new ItemStack[9];
        for (int i = 0; i < values.size(); i++) if (!values.get(i)
            .isJsonNull()) {
                JsonObject row = values.get(i)
                    .getAsJsonObject();
                WebJson.integer(row, "count", 1, 1, 1);
                String key = WebJson.text(row, "key", "");
                if (WebCatalog.isResource(key)) throw new WebFailure(400, "unsupported_resource_pattern");
                slots[i] = WebCatalog.stack(key);
            }
        ItemStack output = dev.gtnh.portprobe.api.web.WebRecipes.craftingOutput(slots, tile.getWorldObj());
        JsonObject result = new JsonObject();
        result.addProperty("valid", output != null);
        if (output != null) result.add("output", WebCatalog.describe(output, output.stackSize));
        return result;
    }

    private static void fill(PartPatternTerminal terminal, StorageName name, JsonArray values, boolean crafting) {
        appeng.tile.inventory.IAEStackInventory inventory = terminal.getAEInventoryByName(name);
        if (values == null || values.size() > inventory.getSizeInventory())
            throw new WebFailure(400, "invalid_pattern");
        int limit = inventory.getSizeInventory();
        if (terminal instanceof PartPatternTerminalEx) {
            boolean inverted = ((PartPatternTerminalEx) terminal).isInverted();
            if ((name == StorageName.CRAFTING_INPUT && inverted) || (name == StorageName.CRAFTING_OUTPUT && !inverted))
                limit = 8;
        }
        for (int i = 0; i < values.size(); i++) {
            JsonElement element = values.get(i);
            if (element.isJsonNull()) continue;
            if (i >= limit) throw new WebFailure(400, "invalid_pattern");
            JsonObject row = element.getAsJsonObject();
            if (WebCatalog.isResource(WebJson.text(row, "key", "")))
                throw new WebFailure(400, "unsupported_resource_pattern");
            if (WebJson.text(row, "key", "")
                .startsWith("fluid:")) throw new WebFailure(400, "unsupported_fluid_pattern");
            int amount = WebJson.integer(row, "count", 1, 1, crafting ? 1 : Integer.MAX_VALUE);
            inventory.putAEStackInSlot(
                i,
                AEItemStack.create(WebCatalog.stack(WebJson.text(row, "key", "")))
                    .setStackSize(amount));
        }
    }
}
