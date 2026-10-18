package dev.gtnh.portprobe.api.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.FurnaceRecipes;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.ShapedRecipes;
import net.minecraft.item.crafting.ShapelessRecipes;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Shared service-side recipe registry. Optional machine adapters can register without an AE dependency. */
public final class WebRecipes {

    public interface Entry {

        ItemStack output();

        default FluidStack fluidOutput() {
            return null;
        }

        default Object[] itemInputs() {
            return new Object[0];
        }

        default FluidStack[] fluidInputs() {
            return new FluidStack[0];
        }

        JsonObject describe();

        /** The registered recipe, never ingredients supplied by an HTTP client. */
        default Object nativeRecipe() {
            return null;
        }

        default String recipeMap() {
            return "";
        }

        default JsonObject machinePresentation() {
            return null;
        }

        default String machine() {
            return describe().get("machine")
                .getAsString();
        }
    }

    private static final List<Supplier<Iterator<Entry>>> sources = new ArrayList<>();
    private static final Map<Item, List<Entry>> outputs = new HashMap<>();
    private static final Map<Fluid, List<Entry>> fluidOutputs = new HashMap<>();
    private static final Map<Item, List<Entry>> itemUses = new HashMap<>();
    private static final Map<Fluid, List<Entry>> fluidUses = new HashMap<>();
    private static final Map<Object, java.util.Set<String>> indexedUses = new java.util.IdentityHashMap<>();
    private static final Map<String, Entry> recipes = new HashMap<>();
    private static final Map<Entry, String> recipeIds = new java.util.IdentityHashMap<>();
    private static String generation;
    private static Iterator<Entry> current;
    private static int sourceIndex;
    private static boolean building;
    private static int count;
    private static int failures;

    private WebRecipes() {}

    /** Run the ordinary server recipe registry without client NEI code or consuming inventory. */
    public static ItemStack craftingOutput(ItemStack[] slots, net.minecraft.world.World world) {
        if (slots.length > 9) throw new WebFailure(400, "invalid_recipe_grid");
        net.minecraft.inventory.InventoryCrafting grid = new net.minecraft.inventory.InventoryCrafting(
            new net.minecraft.inventory.Container() {

                @Override
                public boolean canInteractWith(net.minecraft.entity.player.EntityPlayer player) {
                    return false;
                }
            },
            3,
            3);
        for (int i = 0; i < slots.length; i++)
            grid.setInventorySlotContents(i, slots[i] == null ? null : slots[i].copy());
        ItemStack output = CraftingManager.getInstance()
            .findMatchingRecipe(grid, world);
        return output == null ? null : output.copy();
    }

    public static void register(Supplier<Iterator<Entry>> source) {
        sources.add(source);
    }

    public static void start() {
        outputs.clear();
        fluidOutputs.clear();
        recipes.clear();
        recipeIds.clear();
        itemUses.clear();
        fluidUses.clear();
        indexedUses.clear();
        generation = java.util.UUID.randomUUID()
            .toString();
        sourceIndex = 0;
        count = 0;
        failures = 0;
        current = null;
        building = true;
    }

    public static void tick() {
        if (!building) return;
        long deadline = System.nanoTime() + 2000000;
        for (int n = 0; n < 300 && System.nanoTime() < deadline; n++) {
            Entry entry;
            try {
                if (current == null || !current.hasNext()) {
                    if (sourceIndex >= sources.size()) {
                        building = false;
                        return;
                    }
                    current = sources.get(sourceIndex++)
                        .get();
                    continue;
                }
                entry = current.next();
            } catch (RuntimeException | LinkageError unavailable) {
                current = null;
                indexFailure(unavailable);
                continue;
            }
            try {
                ItemStack item = entry.output();
                FluidStack fluid = entry.fluidOutput();
                if (item == null && (fluid == null || fluid.getFluid() == null)) continue;
                if (item != null) {
                    if (!CatalogTools.assembled(item)) WebCatalog.publish(item);
                } else WebCatalog.publish(fluid);
                entry.machinePresentation();
                if (item != null) outputs.computeIfAbsent(item.getItem(), ignored -> new ArrayList<>())
                    .add(entry);
                else fluidOutputs.computeIfAbsent(fluid.getFluid(), ignored -> new ArrayList<>())
                    .add(entry);
                String id = generation + ":" + count;
                recipes.put(id, entry);
                recipeIds.put(entry, id);
                count++;
                indexUses(entry);
            } catch (RuntimeException | LinkageError unavailable) {
                indexFailure(unavailable);
            }
        }
    }

    private static void indexUses(Entry entry) {
        Object nativeRecipe = entry.nativeRecipe();
        if (!indexedUses
            .computeIfAbsent(nativeRecipe == null ? entry : nativeRecipe, ignored -> new java.util.HashSet<>())
            .add(entry.recipeMap())) return;
        java.util.Set<Item> items = new java.util.HashSet<>();
        for (Object slot : entry.itemInputs())
            for (Object choice : slot instanceof List ? (List<?>) slot : java.util.Collections.singletonList(slot)) {
                if (!(choice instanceof ItemStack stack) || stack.getItem() == null) continue;
                if (items.add(stack.getItem())) itemUses.computeIfAbsent(stack.getItem(), ignored -> new ArrayList<>())
                    .add(entry);
                if (stack.getItemDamage() != 32767 && !CatalogTools.assembled(stack)) WebCatalog.publish(stack);
            }
        java.util.Set<Fluid> fluids = new java.util.HashSet<>();
        for (FluidStack stack : entry.fluidInputs()) {
            if (stack == null || stack.getFluid() == null) continue;
            if (fluids.add(stack.getFluid())) fluidUses.computeIfAbsent(stack.getFluid(), ignored -> new ArrayList<>())
                .add(entry);
            WebCatalog.publish(stack);
        }
    }

    private static void indexFailure(Throwable failure) {
        if (++failures <= 8) dev.gtnh.portprobe.ProbeSettings.LOG.warn(
            "Skipping unavailable web recipe source/entry (source {}, warning {} of 8)",
            sourceIndex,
            failures,
            failure);
    }

    public static JsonObject query(JsonObject parameters) {
        String key = WebJson.text(parameters, "item", "");
        FluidStack selectedFluid = WebCatalog.fluid(key);
        ItemStack selected = selectedFluid == null ? WebCatalog.recipeStack(key) : null;
        String query = WebJson.text(parameters, "q", "")
            .trim();
        String outputQuery = WebJson.text(parameters, "output", "")
            .trim();
        String inputQuery = WebJson.text(parameters, "input", "")
            .trim();
        boolean uses = "uses".equals(WebJson.text(parameters, "mode", "recipes"));
        int page = WebJson.integer(parameters, "page", 0, 0, 100000), total = 0;
        JsonArray rows = new JsonArray();
        List<Entry> candidates = selectedFluid != null
            ? (uses ? fluidUses : fluidOutputs)
                .getOrDefault(selectedFluid.getFluid(), java.util.Collections.emptyList())
            : selected == null ? java.util.Collections.emptyList()
                : (uses ? itemUses : outputs).getOrDefault(selected.getItem(), java.util.Collections.emptyList());
        for (Entry entry : candidates) {
            if (uses) {
                if (!uses(entry, selected, selectedFluid)) continue;
            } else if (selectedFluid != null) {
                if (!selectedFluid.isFluidEqual(entry.fluidOutput())) continue;
            } else {
                ItemStack output = entry.output();
                if (output.getItemDamage() != selected.getItemDamage() && output.getItemDamage() != 32767) continue;
                if (output.hasTagCompound() && !ItemStack.areItemStackTagsEqual(output, selected)) continue;
            }
            JsonObject machine = entry.machinePresentation();
            if (!query.isEmpty() && !WebSearch.matches(entry.machine(), query)
                && (machine == null || !WebCatalog.matches(machine, query))) continue;
            JsonObject description = null;
            if (!outputQuery.isEmpty() || !inputQuery.isEmpty()) {
                description = entry.describe();
                if (!outputQuery.isEmpty() && !matchesResources(description.getAsJsonArray("outputs"), outputQuery)
                    && !matchesResources(description.getAsJsonArray("fluidOutputs"), outputQuery)) continue;
                if (!inputQuery.isEmpty() && !matchesResources(description.getAsJsonArray("inputs"), inputQuery)
                    && !matchesResources(description.getAsJsonArray("fluidInputs"), inputQuery)) continue;
            }
            if (total++ >= page * 12 && rows.size() < 12) {
                JsonObject row = description == null ? entry.describe() : description;
                row.addProperty("id", recipeIds.get(entry));
                row.addProperty(
                    "autoPattern",
                    entry.nativeRecipe() != null && (entry.output() != null || entry.fluidOutput() != null));
                if (machine != null) {
                    row.add("machineDisplay", machine);
                    row.add("machine", machine.get("name"));
                }
                rows.add(row);
            }
        }
        JsonObject result = new JsonObject();
        result.add("recipes", rows);
        result.addProperty("total", total);
        result.addProperty("indexing", building);
        result.addProperty("indexed", count);
        return result;
    }

    private static boolean matchesResources(JsonArray rows, String query) {
        if (rows == null) return false;
        for (com.google.gson.JsonElement value : rows) {
            if (!value.isJsonObject()) continue;
            JsonObject row = value.getAsJsonObject();
            if (row.has("choices")) {
                if (matchesResources(row.getAsJsonArray("choices"), query)) return true;
            } else if (WebCatalog.matches(row, query)) return true;
        }
        return false;
    }

    private static boolean uses(Entry entry, ItemStack item, FluidStack fluid) {
        if (fluid != null) {
            for (FluidStack input : entry.fluidInputs()) if (input != null && fluid.isFluidEqual(input)) return true;
        } else for (Object slot : entry.itemInputs())
            for (Object choice : slot instanceof List ? (List<?>) slot : java.util.Collections.singletonList(slot)) {
                if (choice instanceof ItemStack input && input.getItem() == item.getItem()
                    && (input.getItemDamage() == 32767 || input.getItemDamage() == item.getItemDamage())
                    && (!input.hasTagCompound() || ItemStack.areItemStackTagsEqual(input, item))) return true;
            }
        return false;
    }

    public static Entry require(String id) {
        Entry entry = recipes.get(id);
        if (entry == null) throw new WebFailure(409, "recipe_expired");
        return entry;
    }

    public static JsonArray ingredients(Object[] values) {
        JsonArray slots = new JsonArray();
        for (Object value : values) {
            JsonObject slot = new JsonObject();
            JsonArray choices = new JsonArray();
            if (value instanceof ItemStack) {
                ItemStack ingredient = (ItemStack) value;
                JsonObject row = WebCatalog.describe(ingredient, Math.max(1, ingredient.stackSize));
                row.addProperty("consumed", ingredient.stackSize != 0);
                choices.add(row);
            } else if (value instanceof List) for (Object option : (List<?>) value) {
                if (option instanceof ItemStack)
                    choices.add(WebCatalog.describe((ItemStack) option, ((ItemStack) option).stackSize));
                if (choices.size() >= 32) break;
            }
            slot.add("choices", choices);
            slots.add(slot);
        }
        return slots;
    }

    public static void vanilla() {
        register(() -> {
            List<Entry> entries = new ArrayList<>();
            for (Object value : CraftingManager.getInstance()
                .getRecipeList()) {
                if (!(value instanceof IRecipe)) continue;
                final IRecipe recipe = (IRecipe) value;
                if (!(recipe instanceof ShapedRecipes) && !(recipe instanceof ShapelessRecipes)
                    && !(recipe instanceof ShapedOreRecipe)
                    && !(recipe instanceof ShapelessOreRecipe)) continue;
                entries.add(new Entry() {

                    @Override
                    public Object nativeRecipe() {
                        return recipe;
                    }

                    @Override
                    public ItemStack output() {
                        return recipe.getRecipeOutput();
                    }

                    @Override
                    public Object[] itemInputs() {
                        if (recipe instanceof ShapedRecipes) return ((ShapedRecipes) recipe).recipeItems;
                        if (recipe instanceof ShapelessRecipes)
                            return ((ShapelessRecipes) recipe).recipeItems.toArray();
                        if (recipe instanceof ShapedOreRecipe) return ((ShapedOreRecipe) recipe).getInput();
                        return ((ShapelessOreRecipe) recipe).getInput()
                            .toArray();
                    }

                    @Override
                    public JsonObject describe() {
                        Object[] input;
                        int width = 0;
                        if (recipe instanceof ShapedRecipes) {
                            input = ((ShapedRecipes) recipe).recipeItems;
                            width = ((ShapedRecipes) recipe).recipeWidth;
                        } else if (recipe instanceof ShapelessRecipes)
                            input = ((ShapelessRecipes) recipe).recipeItems.toArray();
                        else if (recipe instanceof ShapedOreRecipe) {
                            input = ((ShapedOreRecipe) recipe).getInput();
                            Object w = WebCatalog.field(recipe, "width");
                            width = w instanceof Integer ? (Integer) w : 3;
                        } else input = ((ShapelessOreRecipe) recipe).getInput()
                            .toArray();
                        JsonObject row = new JsonObject();
                        row.addProperty("machine", width == 0 ? "工作台（无序）" : "工作台");
                        row.addProperty("kind", "crafting");
                        row.addProperty("width", width);
                        row.add("inputs", ingredients(input));
                        JsonArray out = new JsonArray();
                        out.add(WebCatalog.describe(output(), output().stackSize));
                        row.add("outputs", out);
                        return row;
                    }
                });
            }
            for (Object value : FurnaceRecipes.smelting()
                .getSmeltingList()
                .entrySet()) {
                final Map.Entry<?, ?> smelting = (Map.Entry<?, ?>) value;
                entries.add(new Entry() {

                    @Override
                    public ItemStack output() {
                        return (ItemStack) smelting.getValue();
                    }

                    @Override
                    public Object[] itemInputs() {
                        return new Object[] { smelting.getKey() };
                    }

                    @Override
                    public JsonObject describe() {
                        JsonObject row = new JsonObject();
                        row.addProperty("machine", "熔炉");
                        row.addProperty("kind", "smelting");
                        row.add("inputs", ingredients(new Object[] { smelting.getKey() }));
                        JsonArray out = new JsonArray();
                        out.add(WebCatalog.describe(output(), output().stackSize));
                        row.add("outputs", out);
                        return row;
                    }
                });
            }
            return entries.iterator();
        });
    }

    public static void clear() {
        outputs.clear();
        fluidOutputs.clear();
        recipes.clear();
        recipeIds.clear();
        itemUses.clear();
        fluidUses.clear();
        indexedUses.clear();
        current = null;
        building = false;
    }
}
