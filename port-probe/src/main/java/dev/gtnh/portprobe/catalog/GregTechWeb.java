package dev.gtnh.portprobe.catalog;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebRecipes;
import dev.gtnh.portprobe.api.web.WebResources;
import gregtech.api.items.MetaGeneratedItem;
import gregtech.api.items.MetaGeneratedItemX32;
import gregtech.api.recipe.RecipeMap;

/** Optional GT adapter belongs to the shared server mod, not the AE block. */
public final class GregTechWeb {

    private GregTechWeb() {}

    public static void register() {
        WebCatalog.registerFluidNames(stack -> {
            gregtech.api.enums.Materials material = gregtech.api.enums.Materials.FLUID_MAP.get(stack.getFluid());
            if (material == null) return null;
            String name = WebResources.name(material.getLocalizedNameKey(), material.getDefaultLocalName());
            String registered = stack.getFluid()
                .getName();
            if (registered.startsWith("molten.")) return WebResources.translate("gt.oreprefix.molten_material", "熔融%s")
                .replace("%material", name)
                .replace("%s", name);
            if (registered.startsWith("plasma."))
                return WebResources.translate("gt.oreprefix.material_plasma", "%s等离子体")
                    .replace("%material", name)
                    .replace("%s", name);
            // Cracked/processed fluids retain distinct explicit translations.
            if (!registered.startsWith("fluid.")
                && !registered.equals(material.mName.toLowerCase(java.util.Locale.ROOT)))
                return WebResources.name(
                    stack.getFluid()
                        .getUnlocalizedName(stack),
                    null);
            return name;
        });
        WebCatalog.registerNames(stack -> {
            if (stack.getItem() instanceof gregtech.common.blocks.ItemMachines) {
                gregtech.api.interfaces.metatileentity.IMetaTileEntity meta = gregtech.common.blocks.ItemMachines
                    .getMetaTileEntity(stack);
                if (meta instanceof gregtech.api.interfaces.tileentity.ILocalizedMetaPipeEntity) {
                    gregtech.api.interfaces.tileentity.ILocalizedMetaPipeEntity pipe = (gregtech.api.interfaces.tileentity.ILocalizedMetaPipeEntity) meta;
                    return materialName(pipe.getPrefixKey(), pipe.getMaterial(), pipe.getMaterialKeyOverride());
                }
                if (meta != null) return WebResources.name(meta.getLocalNameKey(), meta.getLocalName());
            }
            if (!(stack.getItem() instanceof MetaGeneratedItem)) return null;
            gregtech.api.objects.ItemData data = gregtech.api.util.GTOreDictUnificator.getAssociation(stack);
            if (data != null && data.hasValidPrefixMaterialData()) return materialName(
                data.mPrefix.getOreprefixKey(data.mMaterial.mMaterial),
                data.mMaterial.mMaterial,
                null);
            java.util.function.Function<ItemStack, String> localization = ((MetaGeneratedItem) stack
                .getItem()).mNameLocalizationFunctions.get((short) stack.getItemDamage());
            if (localization != null) {
                // GT's registered localization lambdas capture a key and optional format arguments.
                String translatedKey = null;
                Object[] arguments = new Object[0];
                try {
                    for (java.lang.reflect.Field field : localization.getClass()
                        .getDeclaredFields()) {
                        field.setAccessible(true);
                        Object captured = field.get(localization);
                        if (captured instanceof String) {
                            String text = WebResources.translate((String) captured, null);
                            if (text != null) translatedKey = text;
                        } else if (captured instanceof Object[]) arguments = (Object[]) captured;
                    }
                    if (translatedKey != null) return String.format(java.util.Locale.ROOT, translatedKey, arguments);
                } catch (ReflectiveOperationException | RuntimeException
                    | LinkageError unavailable) { /* Fall back below. */ }
            }
            String key = stack.getUnlocalizedName();
            return WebResources.name(key, WebResources.translate("achievement." + key, stack.getDisplayName()));
        });
        WebCatalog.registerIcons(stack -> {
            net.minecraft.block.Block block = net.minecraft.block.Block.getBlockFromItem(stack.getItem());
            if (block instanceof gregtech.common.blocks.BlockCasings1 && stack.getItemDamage() < 10
                && stack.getItemDamage() >= 0) {
                return sprite(
                    gregtech.api.enums.Textures.BlockIcons.MACHINECASINGS_SIDE[stack.getItemDamage()],
                    null,
                    true);
            }
            if (block instanceof gregtech.common.blocks.BlockCasingsAbstract) {
                int texture = ((gregtech.common.blocks.BlockCasingsAbstract) block)
                    .getTextureIndex(stack.getItemDamage());
                WebResources.Sprite casing = texture(
                    gregtech.api.enums.Textures.BlockIcons.getCasingTextureForId(texture),
                    true,
                    0);
                if (casing != null) return casing;
            }
            if (stack.getItem() instanceof gregtech.common.blocks.ItemMachines) {
                gregtech.api.interfaces.metatileentity.IMetaTileEntity meta = gregtech.common.blocks.ItemMachines
                    .getMetaTileEntity(stack);
                if (meta == null) return null;
                if (meta instanceof gregtech.api.metatileentity.implementations.MTECable) {
                    return cableSprite((gregtech.api.metatileentity.implementations.MTECable) meta);
                }
                gregtech.api.interfaces.ITexture[][] sides = meta.getInventoryTextures();
                if (sides == null || sides.length == 0)
                    sides = new gregtech.api.interfaces.ITexture[][] { meta.getTexture(
                        meta.getBaseMetaTileEntity(),
                        net.minecraftforge.common.util.ForgeDirection.NORTH,
                        net.minecraftforge.common.util.ForgeDirection.NORTH,
                        -1,
                        false,
                        false) };
                if (sides[Math.min(2, sides.length - 1)] == null) return null;
                WebResources.Sprite base = null;
                String overlay = null;
                // Inventory textures come from the same descriptor API used by GT's item renderer.
                for (gregtech.api.interfaces.ITexture texture : sides[Math.min(2, sides.length - 1)]) {
                    WebResources.Sprite layer = texture(texture, true, 0);
                    if (layer == null || layer.base == null) continue;
                    if (base == null) base = layer;
                    else overlay = layer.base;
                }
                return base == null ? null
                    : new WebResources.Sprite(
                        base.base,
                        base.fallback,
                        overlay == null ? base.overlay : overlay,
                        base.color,
                        true);
            }
            if (!(stack.getItem() instanceof MetaGeneratedItem)) return null;
            MetaGeneratedItem item = (MetaGeneratedItem) stack.getItem();
            if (item instanceof MetaGeneratedItemX32) {
                MetaGeneratedItemX32 material = (MetaGeneratedItemX32) item;
                Object icon = material.getIconContainer(stack.getItemDamage());
                short[] rgb = material.getRGBa(stack);
                if (icon != null) {
                    return sprite(icon, rgb, false);
                }
            }
            if (stack.getItemDamage() < item.mOffset) return null;
            return new WebResources.Sprite(
                generatedTexture(item.getUnlocalizedName(), stack.getItemDamage() - item.mOffset),
                null,
                null,
                0xffffff,
                false);
        });
        WebRecipes.register(
            () -> RecipeMap.ALL_RECIPE_MAPS.values()
                .stream()
                .flatMap(
                    map -> map.getAllRecipes()
                        .stream()
                        .flatMap(
                            recipe -> java.util.Arrays.stream(recipe.mOutputs)
                                .filter(java.util.Objects::nonNull).<WebRecipes
                                    .Entry>map(output -> new WebRecipes.Entry() {

                                        @Override
                                        public ItemStack output() {
                                            return output;
                                        }

                                        @Override
                                        public String machine() {
                                            return WebResources.translate(map.unlocalizedName, map.unlocalizedName);
                                        }

                                        @Override
                                        public JsonObject describe() {
                                            JsonObject row = new JsonObject();
                                            row.addProperty(
                                                "machine",
                                                WebResources.translate(map.unlocalizedName, map.unlocalizedName));
                                            row.addProperty("kind", "machine");
                                            row.addProperty("durationTicks", recipe.mDuration);
                                            row.addProperty("eut", Integer.toString(recipe.mEUt));
                                            row.addProperty("special", recipe.mSpecialValue);
                                            row.add("inputs", WebRecipes.ingredients(recipe.mInputs));
                                            JsonArray out = new JsonArray();
                                            for (int i = 0; i < recipe.mOutputs.length; i++)
                                                if (recipe.mOutputs[i] != null) {
                                                    JsonObject item = WebCatalog
                                                        .describe(recipe.mOutputs[i], recipe.mOutputs[i].stackSize);
                                                    item.addProperty("chance", recipe.getOutputChance(i));
                                                    out.add(item);
                                                }
                                            row.add("outputs", out);
                                            row.add("fluidInputs", fluids(recipe.mFluidInputs));
                                            row.add("fluidOutputs", fluids(recipe.mFluidOutputs));
                                            return row;
                                        }
                                    })))
                .iterator());
    }

    static String generatedTexture(String unlocalized, int index) {
        return "assets/gregtech/textures/items/" + unlocalized.replaceFirst("^item\\.", "") + "/" + index + ".png";
    }

    private static String materialName(String prefix, gregtech.api.interfaces.IOreMaterial material, String override) {
        if (material == null && override == null) return null;
        String name = override != null ? WebResources.name(override, override)
            : WebResources.name(material.getLocalizedNameKey(), material.getDefaultLocalName());
        String format = WebResources.translate(prefix, null);
        if (format == null) return null;
        return format.replace("%material", name)
            .replace("%s", name);
    }

    public static WebResources.Sprite sprite(Object icon, short[] rgb, boolean cube) {
        if (icon == null) return null;
        String base = path(WebCatalog.field(icon, "iconResource"));
        if (base == null) return null;
        return new WebResources.Sprite(
            base,
            path(WebCatalog.field(icon, "iconFallbackResource")),
            path(WebCatalog.field(icon, "iconOverlayResource", "overlayResource")),
            rgb == null ? 0xffffff : ((rgb[0] & 255) << 16) | ((rgb[1] & 255) << 8) | (rgb[2] & 255),
            cube);
    }

    public static WebResources.Sprite cableSprite(gregtech.api.metatileentity.implementations.MTECable cable) {
        WebResources.Sprite wire = sprite(
            cable.mMaterial.mIconSet.mTextures[gregtech.api.enums.MaterialIconRegistry.IconType.WIRE.ordinal()],
            cable.mMaterial.mRGBa,
            true);
        if (wire == null) return null;
        if (!cable.mInsulated) return WebResources.Sprite.pipe(wire, null, 0xffffff, cable.mThickNess);
        short[] rgba = gregtech.api.enums.Dyes.CABLE_INSULATION.getRGBA();
        int color = (rgba[0] & 255) << 16 | (rgba[1] & 255) << 8 | rgba[2] & 255;
        String full = "assets/gregtech/textures/blocks/iconsets/INSULATION_FULL.png";
        WebResources.Sprite end = new WebResources.Sprite(
            wire.base,
            wire.fallback,
            "assets/gregtech/textures/blocks/iconsets/INSULATION_" + insulation(cable.mThickNess) + ".png",
            wire.color,
            true,
            color,
            1);
        return WebResources.Sprite.pipe(end, full, color, cable.mThickNess);
    }

    static String insulation(float thickness) {
        if (thickness < .124F) return "FULL";
        if (thickness < .374F) return "TINY";
        if (thickness < .499F) return "SMALL";
        if (thickness < .624F) return "MEDIUM";
        if (thickness < .749F) return "MEDIUM_PLUS";
        if (thickness < .874F) return "LARGE";
        return "HUGE";
    }

    private static WebResources.Sprite texture(Object texture, boolean cube, int depth) {
        if (texture == null || depth > 8) return null;
        Object nested = WebCatalog.field(texture, "mTextures");
        if (nested instanceof Object[]) {
            Object[] children = (Object[]) nested;
            // Sided textures store bottom/top/side descriptors; layered textures are sequential.
            if (texture.getClass()
                .getSimpleName()
                .equals("GTSidedTextureRender"))
                return children.length > 2 ? texture(children[2], cube, depth + 1) : null;
            WebResources.Sprite base = null;
            for (Object child : children) {
                WebResources.Sprite layer = texture(child, cube, depth + 1);
                if (layer != null) base = base == null ? layer
                    : new WebResources.Sprite(base.base, base.fallback, layer.base, base.color, cube, layer.color, 1);
            }
            return base;
        }
        Object rgba = WebCatalog.field(texture, "mRGBa");
        return sprite(
            WebCatalog.field(texture, "mIconContainer"),
            rgba instanceof short[] ? (short[]) rgba : null,
            cube);
    }

    private static String path(Object value) {
        if (!(value instanceof ResourceLocation)) return null;
        ResourceLocation resource = (ResourceLocation) value;
        return "assets/" + resource.getResourceDomain() + "/" + resource.getResourcePath();
    }

    private static JsonArray fluids(FluidStack[] stacks) {
        JsonArray out = new JsonArray();
        for (FluidStack stack : stacks) if (stack != null && stack.getFluid() != null) {
            JsonObject row = WebCatalog.describe(stack, stack.amount);
            row.addProperty("amount", Integer.toString(stack.amount));
            row.addProperty(
                "color",
                stack.getFluid()
                    .getColor(stack) & 0xffffff);
            out.add(row);
        }
        return out;
    }
}
