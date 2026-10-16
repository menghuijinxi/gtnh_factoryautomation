package dev.gtnh.portprobe.api.web;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.gtnh.webaccount.PresentationData;

/**
 * Shared item identities and default descriptions for client-provided presentation. ItemStack access stays on the tick
 * thread.
 */
public final class WebCatalog {

    private static final Map<String, ItemStack> stacks = new LinkedHashMap<>();
    private static final List<String> presentationKeys = new ArrayList<>();
    private static final List<String> fluidPresentationKeys = new ArrayList<>();
    private static final Map<String, net.minecraftforge.fluids.FluidStack> fluids = new LinkedHashMap<>();
    private static final Map<String, JsonObject> categories = new LinkedHashMap<>();
    private static final Map<String, Resource> resources = new LinkedHashMap<>();
    private static final java.util.Set<String> publicVariants = new java.util.HashSet<>();
    private static final Map<String, JsonObject> defaultDescriptions = new java.util.LinkedHashMap<>(64, .75F, true);
    private static final int MAX_ITEMS = 100000;

    private WebCatalog() {}

    private static final class Resource {

        final NBTTagCompound identity;
        final JsonObject defaults;
        final ItemStack recipeItem;

        Resource(NBTTagCompound identity, JsonObject defaults, ItemStack recipeItem) {
            this.identity = (NBTTagCompound) identity.copy();
            this.defaults = copy(defaults);
            this.recipeItem = recipeItem == null ? null : recipeItem.copy();
        }
    }

    /** Optional integrations supply native identities; the standalone HTTP mod does not link their APIs. */
    public static JsonObject describeResource(NBTTagCompound identity, JsonObject properties, ItemStack recipeItem,
        long count) {
        String id = PresentationData.hash(("ae-resource:" + canonical(identity)).getBytes(StandardCharsets.UTF_8));
        if (!resources.containsKey(id)) {
            if (resources.size() >= MAX_ITEMS) throw new WebFailure(429, "item_limit");
            JsonObject row = copy(properties);
            row.addProperty("key", id);
            row.addProperty("presentationKey", id);
            row.addProperty("variant", WebJson.bool(row, "tagged", false) ? id.substring(0, 12) : "");
            row.addProperty("icon", "");
            row.add("description", new JsonArray());
            resources.put(id, new Resource(identity, row, recipeItem));
            presentationKeys.add(id);
        }
        JsonObject row = copy(resources.get(id).defaults);
        row.addProperty("count", Long.toString(count));
        return WebPresentation.decorate(id, row);
    }

    public static boolean isResource(String key) {
        return resources.containsKey(key);
    }

    public static NBTTagCompound resourceIdentity(String key) {
        Resource resource = resources.get(key);
        return resource == null ? null : (NBTTagCompound) resource.identity.copy();
    }

    /** Native NEI representations are for recipe lookup only, never substitutes for storage or crafting. */
    public static ItemStack recipeStack(String key) {
        Resource resource = resources.get(key);
        return resource == null ? stack(key) : resource.recipeItem == null ? null : resource.recipeItem.copy();
    }

    public static JsonObject describe(net.minecraftforge.fluids.FluidStack stack, long count) {
        String id = key(stack);
        JsonObject row = defaultFluid(id, stack);
        row.addProperty("count", Long.toString(count));
        return WebPresentation.decorate(id, row);
    }

    public static String key(net.minecraftforge.fluids.FluidStack stack) {
        if (stack == null || stack.getFluid() == null) throw new WebFailure(400, "invalid_fluid");
        String id = PresentationData.hash(
            ("fluid:" + stack.getFluid()
                .getName() + ":" + canonical(stack.tag)).getBytes(StandardCharsets.UTF_8));
        if (!fluids.containsKey(id)) {
            if (fluids.size() >= MAX_ITEMS) throw new WebFailure(429, "item_limit");
            fluids.put(id, stack.copy());
            presentationKeys.add(id);
            fluidPresentationKeys.add(id);
        }
        return id;
    }

    public static String key(ItemStack item) {
        if (item == null || item.getItem() == null) throw new WebFailure(400, "invalid_item");
        String registered = String.valueOf(Item.itemRegistry.getNameForObject(item.getItem()));
        String value = registered + ":" + item.getItemDamage() + ":" + canonical(item.getTagCompound());
        String key = PresentationData.hash(value.getBytes(StandardCharsets.UTF_8));
        if (!stacks.containsKey(key)) {
            if (stacks.size() >= MAX_ITEMS) throw new WebFailure(429, "item_limit");
            ItemStack copy = item.copy();
            copy.stackSize = 1;
            stacks.put(key, copy);
            presentationKeys.add(key);
        }
        return key;
    }

    private static String canonical(NBTBase tag) {
        if (tag == null) return "null";
        if (tag instanceof NBTTagCompound) {
            NBTTagCompound compound = (NBTTagCompound) tag;
            StringBuilder value = new StringBuilder("{");
            TreeSet<String> names = new TreeSet<>();
            for (Object name : compound.func_150296_c()) names.add((String) name);
            for (String name : names) {
                String child = canonical(compound.getTag(name));
                value.append(name.length())
                    .append(':')
                    .append(name)
                    .append('=')
                    .append(child.length())
                    .append(':')
                    .append(child)
                    .append(';');
            }
            return value.append('}')
                .toString();
        }
        if (tag instanceof NBTTagList) {
            NBTTagList list = (NBTTagList) tag;
            StringBuilder value = new StringBuilder("[");
            Object contents = field(list, "tagList", "field_74747_a");
            if (!(contents instanceof List)) throw new IllegalStateException("nbt_list_unavailable");
            for (Object entry : (List<?>) contents) {
                String child = canonical((NBTBase) entry);
                value.append(child.length())
                    .append(':')
                    .append(child)
                    .append(';');
            }
            return value.append(']')
                .toString();
        }
        String scalar = tag.toString();
        return tag.getId() + ":" + scalar.length() + ":" + scalar;
    }

    public static ItemStack stack(String key) {
        ItemStack value = stacks.get(key);
        if (value == null) throw new WebFailure(404, "item_not_found");
        return value.copy();
    }

    /** Recipe registry variants are public; player-created NBT variants stay outside the common picker. */
    public static void publish(ItemStack stack) {
        publicVariants.add(key(stack));
    }

    public static void publish(net.minecraftforge.fluids.FluidStack stack) {
        publicVariants.add(key(stack));
    }

    /** Accept native fluid identities and older registry-based AE keys; return detached stacks only. */
    public static net.minecraftforge.fluids.FluidStack fluid(String key) {
        net.minecraftforge.fluids.FluidStack value = fluids.get(key);
        if (value == null && key.startsWith("fluid:")) value = fluids.get(key.substring(6));
        if (value != null) return value.copy();
        return key.startsWith("fluid:") ? net.minecraftforge.fluids.FluidRegistry.getFluidStack(key.substring(6), 1)
            : null;
    }

    public static JsonObject describe(ItemStack stack, long count) {
        String id = key(stack);
        JsonObject item = defaultItem(id, stack);
        item.addProperty("count", Long.toString(count));
        return WebPresentation.decorate(id, item);
    }

    public static JsonObject describe(String key) {
        if (resources.containsKey(key)) {
            JsonObject row = copy(resources.get(key).defaults);
            row.addProperty("count", "1");
            return WebPresentation.decorate(key, row);
        }
        net.minecraftforge.fluids.FluidStack fluid = fluid(key);
        if (fluid != null) return describe(fluid, 1);
        return describe(stack(key), 1);
    }

    /** Recipe categories have their own identity; their title is not a particular machine item name. */
    public static JsonObject recipeCategory(String translationKey, String defaultName) {
        String id = PresentationData.hash(("recipe-category:" + translationKey).getBytes(StandardCharsets.UTF_8));
        if (!categories.containsKey(id)) {
            if (categories.size() >= MAX_ITEMS) throw new WebFailure(429, "item_limit");
            JsonObject row = new JsonObject();
            row.addProperty("presentationKey", id);
            row.addProperty("recipeCategory", translationKey);
            row.addProperty("registry", translationKey);
            row.addProperty("name", defaultName);
            row.addProperty("icon", "");
            row.add("description", new JsonArray());
            categories.put(id, row);
            presentationKeys.add(id);
        }
        return WebPresentation.decorate(id, copy(categories.get(id)));
    }

    public static boolean isRecipeCategory(String key) {
        return categories.containsKey(key);
    }

    private static JsonObject defaultItem(String id, ItemStack stack) {
        JsonObject cached = defaultDescriptions.get(id);
        if (cached != null) return copy(cached);
        String registry = String.valueOf(Item.itemRegistry.getNameForObject(stack.getItem()));
        String name;
        try {
            name = stack.getDisplayName();
        } catch (RuntimeException | LinkageError unavailable) {
            name = registry;
        }
        JsonObject item = new JsonObject();
        item.addProperty("key", id);
        item.addProperty("presentationKey", id);
        item.addProperty("name", name == null || name.isEmpty() ? registry : name.replaceAll("§.", ""));
        item.addProperty("registry", registry);
        item.addProperty("meta", stack.getItemDamage());
        item.addProperty("mod", registry.contains(":") ? registry.substring(0, registry.indexOf(':')) : "minecraft");
        item.addProperty("tagged", stack.hasTagCompound());
        item.addProperty("variant", stack.hasTagCompound() ? id.substring(0, 12) : "");
        item.addProperty("icon", "");
        item.add("description", new JsonArray());
        item.addProperty(
            "search",
            item.get("name")
                .getAsString() + " "
                + registry
                + " "
                + stack.getItemDamage());
        rememberDefault(id, item);
        return item;
    }

    private static JsonObject defaultFluid(String id, net.minecraftforge.fluids.FluidStack stack) {
        JsonObject cached = defaultDescriptions.get(id);
        if (cached != null) return copy(cached);
        String registry = stack.getFluid()
            .getName(), name;
        try {
            name = stack.getLocalizedName();
        } catch (RuntimeException | LinkageError unavailable) {
            name = registry;
        }
        JsonObject row = new JsonObject();
        row.addProperty("key", "fluid:" + (stack.tag == null ? registry : id));
        row.addProperty("presentationKey", id);
        row.addProperty("registry", registry);
        row.addProperty("name", name == null || name.isEmpty() ? registry : name.replaceAll("§.", ""));
        row.addProperty("fluid", true);
        row.addProperty("tagged", stack.tag != null);
        row.addProperty("variant", stack.tag == null ? "" : id.substring(0, 12));
        row.addProperty("icon", "");
        row.add("description", new JsonArray());
        row.addProperty(
            "search",
            row.get("name")
                .getAsString() + " "
                + registry);
        rememberDefault(id, row);
        return row;
    }

    private static void rememberDefault(String id, JsonObject value) {
        if (defaultDescriptions.size() >= 20000) defaultDescriptions.remove(
            defaultDescriptions.keySet()
                .iterator()
                .next());
        defaultDescriptions.put(id, copy(value));
    }

    private static JsonObject copy(JsonObject value) {
        JsonObject result = new JsonObject();
        for (Map.Entry<String, com.google.gson.JsonElement> field : value.entrySet())
            result.add(field.getKey(), field.getValue());
        return result;
    }

    public static JsonObject presentationDefault(String key) {
        if (resources.containsKey(key)) return copy(resources.get(key).defaults);
        if (categories.containsKey(key)) return copy(categories.get(key));
        if (fluids.containsKey(key)) return defaultFluid(key, fluids.get(key));
        return defaultItem(key, stack(key));
    }

    public static boolean presentationPublic(String key) {
        if (resources.containsKey(key)) return !WebJson.bool(resources.get(key).defaults, "tagged", false);
        if (categories.containsKey(key)) return true;
        if (fluids.containsKey(key)) return fluids.get(key).tag == null || publicVariants.contains(key);
        ItemStack stack = stacks.get(key);
        return stack != null && (!stack.hasTagCompound() || publicVariants.contains(key));
    }

    /** Descriptors carry registry names, never transient numeric item IDs. Called only on the tick thread. */
    public static JsonObject presentationTask(String key) {
        JsonObject task = new JsonObject();
        if (resources.containsKey(key)) {
            task.addProperty("aeResource", true);
            addNbt(task, resources.get(key).identity);
            return task;
        }
        if (categories.containsKey(key)) {
            task.add(
                "recipeCategory",
                categories.get(key)
                    .get("recipeCategory"));
            task.add(
                "defaultName",
                categories.get(key)
                    .get("name"));
            return task;
        }
        net.minecraft.nbt.NBTTagCompound tag;
        if (fluids.containsKey(key)) {
            net.minecraftforge.fluids.FluidStack fluid = fluids.get(key);
            task.addProperty(
                "fluid",
                fluid.getFluid()
                    .getName());
            tag = fluid.tag;
        } else {
            ItemStack item = stack(key);
            task.addProperty("registry", String.valueOf(Item.itemRegistry.getNameForObject(item.getItem())));
            task.addProperty("meta", item.getItemDamage());
            tag = item.getTagCompound();
        }
        addNbt(task, tag);
        return task;
    }

    private static void addNbt(JsonObject task, NBTTagCompound tag) {
        if (tag != null) try {
            task.addProperty(
                "nbt",
                java.util.Base64.getEncoder()
                    .encodeToString(net.minecraft.nbt.CompressedStreamTools.compress(tag)));
        } catch (java.io.IOException invalid) {
            throw new WebFailure(400, "invalid_item");
        }
    }

    /** Append-only while a world is running; text sync can cover the catalog without visiting every web page. */
    public static int presentationCount() {
        return presentationKeys.size();
    }

    public static String presentationKeyAt(int index) {
        return presentationKeys.get(index);
    }

    public static int fluidPresentationCount() {
        return fluidPresentationKeys.size();
    }

    public static String fluidPresentationKeyAt(int index) {
        return fluidPresentationKeys.get(index);
    }

    public static boolean isFluid(String key) {
        return fluids.containsKey(key);
    }

    public static boolean matches(JsonObject item, String query) {
        return query.trim()
            .isEmpty() || WebSearch.matches(searchText(item), query);
    }

    /** Uses the viewer's cached native tooltip; never calls client tooltip code on the server. */
    public static String searchText(JsonObject item) {
        StringBuilder text = new StringBuilder();
        for (String field : new String[] { "name", "registry", "mod", "meta", "search" }) {
            com.google.gson.JsonElement value = item.get(field);
            if (value != null && value.isJsonPrimitive()) text.append('\n')
                .append(value.getAsString());
        }
        com.google.gson.JsonElement description = item.get("description");
        if (description != null && description.isJsonArray())
            for (com.google.gson.JsonElement line : description.getAsJsonArray())
                if (line.isJsonPrimitive()) text.append('\n')
                    .append(line.getAsString());
        return text.toString();
    }

    public static JsonObject search(JsonObject parameters) {
        String query = WebJson.text(parameters, "q", "");
        int page = WebJson.integer(parameters, "page", 0, 0, 100000);
        int limit = WebJson.integer(parameters, "limit", 60, 1, 100);
        SearchPage search = new SearchPage(query, page, limit);
        for (ItemStack stack : new ArrayList<>(stacks.values())) {
            if (stack.hasTagCompound() && !publicVariants.contains(key(stack))) continue;
            search.add(describe(stack, 1));
        }
        // Recipe browsing includes fluids explicitly; item-only pattern pickers keep their existing contents.
        if ("all".equals(WebJson.text(parameters, "type", "item")))
            for (net.minecraftforge.fluids.FluidStack stack : new ArrayList<>(fluids.values())) {
                if (stack.tag != null && !publicVariants.contains(key(stack))) continue;
                search.add(describe(stack, 1));
            }
        if ("all".equals(WebJson.text(parameters, "type", "item"))) for (String key : resources.keySet()) {
            if (!presentationPublic(key)) continue;
            search.add(describe(key));
        }
        return search.result();
    }

    /** Retain only the requested page prefix of each rank, rather than sorting every catalog description. */
    private static final class SearchPage {

        final String query;
        final String normalized;
        final int page, limit, end;
        final List<JsonObject> exact = new ArrayList<>(), other = new ArrayList<>();
        int total, exactCount;

        SearchPage(String query, int page, int limit) {
            this.query = query;
            normalized = WebSearch.normalize(query);
            this.page = page;
            this.limit = limit;
            end = (page + 1) * limit;
        }

        void add(JsonObject row) {
            if (!matches(row, query)) return;
            total++;
            boolean precise = !normalized.isEmpty() && (normalized.equals(
                WebSearch.normalize(
                    row.get("name")
                        .getAsString()))
                || row.has("registry") && normalized.equals(
                    WebSearch.normalize(
                        row.get("registry")
                            .getAsString())));
            if (precise) exactCount++;
            List<JsonObject> target = precise ? exact : other;
            if (target.size() < end) target.add(row);
        }

        JsonObject result() {
            JsonArray result = new JsonArray();
            for (int index = page * limit; index < Math.min(total, end); index++)
                result.add(index < exactCount ? exact.get(index) : other.get(index - exactCount));
            JsonObject output = new JsonObject();
            output.add("items", result);
            output.addProperty("total", total);
            output.addProperty("page", page);
            output.addProperty("limit", limit);
            return output;
        }
    }

    public static Object field(Object value, String... names) {
        if (value == null) return null;
        for (Class<?> type = value.getClass(); type != null; type = type.getSuperclass()) {
            Object found = field(value, type, names);
            if (found != null) return found;
        }
        return null;
    }

    /** Read known base fields without resolving every field type on a third-party subclass. */
    public static Object field(Object value, Class<?> declaringClass, String... names) {
        if (value == null) return null;
        for (String name : names) {
            try {
                java.lang.reflect.Field field = declaringClass.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(value);
            } catch (ReflectiveOperationException | LinkageError | SecurityException missing) {
                // getDeclaredField resolves all declared field types, including unavailable client models.
            }
        }
        return null;
    }

    public static void clear() {
        stacks.clear();
        presentationKeys.clear();
        fluidPresentationKeys.clear();
        fluids.clear();
        categories.clear();
        resources.clear();
        publicVariants.clear();
        defaultDescriptions.clear();
    }
}
