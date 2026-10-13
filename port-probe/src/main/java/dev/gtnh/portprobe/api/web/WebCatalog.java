package dev.gtnh.portprobe.api.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Shared item identities, descriptions and pluggable icons. All ItemStack access is on the tick thread. */
public final class WebCatalog {

    public interface IconResolver {

        WebResources.Sprite resolve(ItemStack stack);
    }

    public interface NameResolver {

        String resolve(ItemStack stack);
    }

    public interface FluidNameResolver {

        String resolve(net.minecraftforge.fluids.FluidStack stack);
    }

    private static final List<IconResolver> resolvers = new ArrayList<>();
    private static final List<NameResolver> nameResolvers = new ArrayList<>();
    private static final List<FluidNameResolver> fluidNameResolvers = new ArrayList<>();
    private static final Map<String, ItemStack> stacks = new LinkedHashMap<>();
    private static final List<String> presentationKeys = new ArrayList<>();
    private static final Map<String, net.minecraftforge.fluids.FluidStack> fluids = new LinkedHashMap<>();
    private static final Map<String, WebResources.Sprite> sprites = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<String> publicVariants = new java.util.HashSet<>();
    private static final Map<String, JsonObject> descriptions = new LinkedHashMap<>();
    private static final Map<String, JsonObject> nativeDescriptions = new java.util.LinkedHashMap<>(64, .75F, true);
    private static String descriptionRevision = "";
    private static final int MAX_ITEMS = 100000;

    private WebCatalog() {}

    public static void registerIcons(IconResolver resolver) {
        resolvers.add(resolver);
    }

    public static void registerNames(NameResolver resolver) {
        nameResolvers.add(resolver);
    }

    public static void registerFluidNames(FluidNameResolver resolver) {
        fluidNameResolvers.add(resolver);
    }

    public static JsonObject describe(net.minecraftforge.fluids.FluidStack stack, long count) {
        if (stack == null || stack.getFluid() == null) throw new WebFailure(400, "invalid_fluid");
        net.minecraftforge.fluids.Fluid fluid = stack.getFluid();
        String id;
        try {
            id = WebResources.hex(
                MessageDigest.getInstance("SHA-256")
                    .digest(
                        ("fluid:" + fluid.getName() + ":" + canonical(stack.tag)).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        if (WebPresentation.available()) {
            if (!fluids.containsKey(id)) {
                if (fluids.size() >= MAX_ITEMS) throw new WebFailure(429, "item_limit");
                fluids.put(id, stack.copy());
                presentationKeys.add(id);
            }
            JsonObject row = nativeFluid(id, stack);
            row.addProperty("count", Long.toString(count));
            return WebPresentation.decorate(id, row);
        }
        String revision = WebResources.revision();
        if (!descriptionRevision.equals(revision)) {
            descriptions.clear();
            descriptionRevision = revision;
        }
        JsonObject cached = descriptions.get(id);
        if (cached != null) {
            JsonObject copy = new JsonObject();
            for (Map.Entry<String, com.google.gson.JsonElement> entry : cached.entrySet())
                copy.add(entry.getKey(), entry.getValue());
            copy.addProperty("count", Long.toString(count));
            return copy;
        }
        String name = WebResources.name(fluid.getUnlocalizedName(stack), stack.getLocalizedName());
        for (FluidNameResolver resolver : fluidNameResolvers) try {
            String translated = resolver.resolve(stack);
            if (translated != null && !translated.isEmpty()) {
                name = translated;
                break;
            }
        } catch (RuntimeException | LinkageError unsupported) {}
        if (sprites.size() >= MAX_ITEMS && !sprites.containsKey(id)) throw new WebFailure(429, "item_limit");
        WebResources.Sprite sprite = FluidWeb.sprite(stack);
        sprites
            .put(id, sprite == null ? new WebResources.Sprite(null, null, null, fluid.getColor(stack), false) : sprite);
        JsonObject row = new JsonObject();
        row.addProperty("key", "fluid:" + fluid.getName());
        row.addProperty("registry", fluid.getName());
        row.addProperty("name", name.replaceAll("§.", ""));
        row.addProperty("fluid", true);
        row.addProperty("count", Long.toString(count));
        row.addProperty("color", fluid.getColor(stack) & 0xffffff);
        row.addProperty("icon", "/api/v1/icons/" + id + "?v=" + WebResources.revision());
        row.addProperty("search", name + " " + fluid.getName());
        if (descriptions.size() >= 20000) descriptions.remove(
            descriptions.keySet()
                .iterator()
                .next());
        JsonObject template = new JsonObject();
        for (Map.Entry<String, com.google.gson.JsonElement> entry : row.entrySet())
            template.add(entry.getKey(), entry.getValue());
        descriptions.put(id, template);
        return row;
    }

    public static String key(ItemStack item) {
        if (item == null || item.getItem() == null) throw new WebFailure(400, "invalid_item");
        String registered = String.valueOf(Item.itemRegistry.getNameForObject(item.getItem()));
        String value = registered + ":" + item.getItemDamage() + ":" + canonical(item.getTagCompound());
        try {
            String key = WebResources.hex(
                MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
            if (!stacks.containsKey(key)) {
                if (stacks.size() >= MAX_ITEMS) throw new WebFailure(429, "item_limit");
                ItemStack copy = item.copy();
                copy.stackSize = 1;
                stacks.put(key, copy);
                presentationKeys.add(key);
            }
            return key;
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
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

    public static JsonObject describe(ItemStack stack, long count) {
        String id = key(stack);
        if (WebPresentation.available()) {
            JsonObject item = nativeItem(id, stack);
            item.addProperty("count", Long.toString(count));
            return WebPresentation.decorate(id, item);
        }
        String revision = WebResources.revision();
        if (!descriptionRevision.equals(revision)) {
            descriptions.clear();
            descriptionRevision = revision;
        }
        JsonObject cached = descriptions.get(id);
        if (cached != null) {
            JsonObject copy = new JsonObject();
            for (Map.Entry<String, com.google.gson.JsonElement> entry : cached.entrySet())
                copy.add(entry.getKey(), entry.getValue());
            copy.addProperty("count", Long.toString(count));
            return copy;
        }
        JsonObject item = new JsonObject();
        String registry = String.valueOf(Item.itemRegistry.getNameForObject(stack.getItem()));
        net.minecraftforge.fluids.FluidStack representedFluid = FluidWeb.fromItem(stack);
        JsonObject fluidDescription = representedFluid == null ? null : describe(representedFluid, count);
        String name;
        try {
            name = WebResources.name(stack.getUnlocalizedName(), stack.getDisplayName());
            if (!stack.hasDisplayName()) for (NameResolver resolver : nameResolvers) {
                try {
                    String translated = resolver.resolve(stack);
                    if (translated != null && !translated.isEmpty()) {
                        name = translated;
                        break;
                    }
                } catch (RuntimeException | LinkageError unavailable) { /* Keep the ordinary name. */ }
            }
            if (stack.hasDisplayName()) name = stack.getDisplayName();
        } catch (RuntimeException | LinkageError badName) {
            name = registry;
        }
        if (fluidDescription != null && !stack.hasDisplayName()) name = fluidDescription.get("name")
            .getAsString();
        name = name.replaceAll("§.", "");
        item.addProperty("key", id);
        item.addProperty("name", name);
        item.addProperty("registry", registry);
        item.addProperty("meta", stack.getItemDamage());
        item.addProperty("count", Long.toString(count));
        item.addProperty("mod", registry.contains(":") ? registry.substring(0, registry.indexOf(':')) : "minecraft");
        item.addProperty("tagged", stack.hasTagCompound());
        item.addProperty("variant", stack.hasTagCompound() ? id.substring(0, 12) : "");
        item.addProperty("icon", "/api/v1/icons/" + id + "?v=" + WebResources.revision());
        item.addProperty("search", name + " " + registry + " " + stack.getItemDamage());
        WebResources.Sprite sprite = icon(stack);
        if (representedFluid != null) {
            sprite = FluidWeb.sprite(representedFluid);
            item.addProperty("fluid", true);
        }
        sprites.put(id, sprite == null ? new WebResources.Sprite(null, null, null, 0xffffff, false) : sprite);
        JsonObject template = new JsonObject();
        for (Map.Entry<String, com.google.gson.JsonElement> entry : item.entrySet())
            template.add(entry.getKey(), entry.getValue());
        if (descriptions.size() >= 20000) descriptions.remove(
            descriptions.keySet()
                .iterator()
                .next());
        descriptions.put(id, template);
        return item;
    }

    public static JsonObject describe(String key) {
        return describe(stack(key), 1);
    }

    private static JsonObject nativeItem(String id, ItemStack stack) {
        JsonObject cached = nativeDescriptions.get(id);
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
        rememberNative(id, item);
        return item;
    }

    private static JsonObject nativeFluid(String id, net.minecraftforge.fluids.FluidStack stack) {
        JsonObject cached = nativeDescriptions.get(id);
        if (cached != null) return copy(cached);
        String registry = stack.getFluid()
            .getName(), name;
        try {
            name = stack.getLocalizedName();
        } catch (RuntimeException | LinkageError unavailable) {
            name = registry;
        }
        JsonObject row = new JsonObject();
        row.addProperty("key", "fluid:" + registry);
        row.addProperty("presentationKey", id);
        row.addProperty("registry", registry);
        row.addProperty("name", name == null || name.isEmpty() ? registry : name.replaceAll("§.", ""));
        row.addProperty("fluid", true);
        row.addProperty("icon", "");
        row.add("description", new JsonArray());
        row.addProperty(
            "search",
            row.get("name")
                .getAsString() + " "
                + registry);
        rememberNative(id, row);
        return row;
    }

    private static void rememberNative(String id, JsonObject value) {
        if (nativeDescriptions.size() >= 20000) nativeDescriptions.remove(
            nativeDescriptions.keySet()
                .iterator()
                .next());
        nativeDescriptions.put(id, copy(value));
    }

    private static JsonObject copy(JsonObject value) {
        JsonObject result = new JsonObject();
        for (Map.Entry<String, com.google.gson.JsonElement> field : value.entrySet())
            result.add(field.getKey(), field.getValue());
        return result;
    }

    public static JsonObject presentationDefault(String key) {
        if (fluids.containsKey(key)) return nativeFluid(key, fluids.get(key));
        return nativeItem(key, stack(key));
    }

    public static boolean presentationPublic(String key) {
        if (fluids.containsKey(key)) return fluids.get(key).tag == null;
        ItemStack stack = stacks.get(key);
        return stack != null && (!stack.hasTagCompound() || publicVariants.contains(key));
    }

    /** Descriptors carry registry names, never transient numeric item IDs. Called only on the tick thread. */
    public static JsonObject presentationTask(String key) {
        JsonObject task = new JsonObject();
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
        if (tag != null) try {
            task.addProperty(
                "nbt",
                java.util.Base64.getEncoder()
                    .encodeToString(net.minecraft.nbt.CompressedStreamTools.compress(tag)));
        } catch (java.io.IOException invalid) {
            throw new WebFailure(400, "invalid_item");
        }
        return task;
    }

    /** Append-only while a world is running; text sync can cover the catalog without visiting every web page. */
    public static int presentationCount() {
        return presentationKeys.size();
    }

    public static String presentationKeyAt(int index) {
        return presentationKeys.get(index);
    }

    public static WebResources.Sprite sprite(String key) {
        if (!sprites.containsKey(key)) throw new WebFailure(404, "item_not_found");
        return sprites.get(key);
    }

    public static boolean matches(JsonObject item, String query) {
        return WebSearch.matches(
            item.has("search") ? item.get("search")
                .getAsString()
                : item.get("name")
                    .getAsString(),
            query);
    }

    public static JsonObject search(JsonObject parameters) {
        String query = WebJson.text(parameters, "q", "");
        int page = WebJson.integer(parameters, "page", 0, 0, 100000);
        int limit = WebJson.integer(parameters, "limit", 60, 1, 100);
        JsonArray result = new JsonArray();
        int total = 0;
        for (ItemStack stack : new ArrayList<>(stacks.values())) {
            if (stack.hasTagCompound() && !publicVariants.contains(key(stack))) continue;
            JsonObject item = describe(stack, 1);
            if (matches(item, query)) {
                if (total >= page * limit && result.size() < limit) result.add(item);
                total++;
            }
        }
        JsonObject output = new JsonObject();
        output.add("items", result);
        output.addProperty("total", total);
        output.addProperty("page", page);
        output.addProperty("limit", limit);
        return output;
    }

    private static WebResources.Sprite icon(ItemStack stack) {
        for (IconResolver resolver : resolvers) {
            try {
                WebResources.Sprite sprite = resolver.resolve(stack);
                if (sprite != null && (WebResources.contains(sprite.base) || WebResources.contains(sprite.fallback)))
                    return sprite;
            } catch (RuntimeException | LinkageError unsupported) {
                // A third-party renderer may mention classes stripped from a dedicated server.
                // Keep the item usable and fall back to its ordinary texture or the placeholder.
            }
        }
        Object target = stack.getItem();
        boolean cube = target instanceof ItemBlock;
        if (cube) target = Block.getBlockFromItem(stack.getItem());
        Object texture = field(
            target,
            cube ? Block.class : Item.class,
            cube ? "textureName" : "iconString",
            cube ? "field_149768_d" : "field_111218_cA");
        String registry = String.valueOf(Item.itemRegistry.getNameForObject(stack.getItem()));
        String registeredDomain = registry.contains(":") ? registry.substring(0, registry.indexOf(':'))
            .toLowerCase(java.util.Locale.ROOT) : "minecraft";
        String name = texture instanceof String ? (String) texture : "";
        String domain = name.contains(":") ? name.substring(0, name.indexOf(':')) : registeredDomain;
        String path = name.contains(":") ? name.substring(name.indexOf(':') + 1) : name;
        String variant = stack.getUnlocalizedName()
            .replaceFirst("^(item|tile)\\.", "");
        if (variant.startsWith(domain + ".")) variant = variant.substring(domain.length() + 1);
        String directory = "assets/" + domain + "/textures/" + (cube ? "blocks/" : "items/");
        // Metadata variants such as Galacticraft's engine.tier1engine never set a base icon.
        for (String candidate : new String[] { variant, path, registry.substring(registry.indexOf(':') + 1) }) {
            if (!candidate.isEmpty() && WebResources.contains(directory + candidate + ".png"))
                return new WebResources.Sprite(directory + candidate + ".png", null, null, 0xffffff, cube);
        }
        return null;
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
        fluids.clear();
        sprites.clear();
        publicVariants.clear();
        descriptions.clear();
        nativeDescriptions.clear();
    }
}
