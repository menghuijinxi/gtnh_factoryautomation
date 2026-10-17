package dev.gtnh.factoryautomation.ae.web;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.google.gson.JsonObject;

import appeng.api.AEApi;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEStack;
import appeng.items.misc.ItemEncodedUltimatePattern;
import dev.gtnh.factoryautomation.ae.pattern.PatternAmounts;
import dev.gtnh.factoryautomation.ae.pattern.PatternRecipe;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebJson;

/** Exact scaling of the server's decoded pattern, including native fluid and addon resource stacks. */
final class AeWebPatternAmounts {

    private AeWebPatternAmounts() {}

    static ItemStack resize(ItemStack original, ICraftingPatternDetails details, JsonObject input) {
        if (details == null || details.isCraftable()) throw new WebFailure(400, "pattern_amount_processing_only");
        IAEStack<?>[] outputs = details.getAEOutputs();
        long numerator, denominator;
        switch (WebJson.text(input, "operation", "")) {
            case "double":
                numerator = 2;
                denominator = 1;
                break;
            case "halve":
                numerator = 1;
                denominator = 2;
                break;
            case "set":
                int index = WebJson.integer(input, "output", -1, 0, outputs.length - 1);
                if (index < 0 || outputs[index] == null || outputs[index].getStackSize() <= 0)
                    throw new WebFailure(400, "invalid_pattern_amount");
                numerator = AeWebAutoPattern.outputAmount(WebJson.text(input, "count", ""));
                denominator = outputs[index].getStackSize();
                break;
            default:
                throw new WebFailure(400, "invalid_request");
        }
        if (java.util.Arrays.stream(outputs)
            .noneMatch(stack -> stack != null && stack.getStackSize() > 0))
            throw new WebFailure(400, "invalid_pattern_amount");
        NBTTagList inputs = scaled(details.getAEInputs(), numerator, denominator);
        NBTTagList result = scaled(outputs, numerator, denominator);
        // Ultimate patterns are AE's native representation for all resource types and long quantities.
        ItemStack resized = original.getItem() instanceof ItemEncodedUltimatePattern ? original.copy()
            : AEApi.instance()
                .definitions()
                .items()
                .encodedUltimatePattern()
                .maybeStack(1)
                .orNull();
        if (resized == null || original.getTagCompound() == null) throw new WebFailure(409, "invalid_pattern");
        NBTTagCompound tag = (NBTTagCompound) original.getTagCompound()
            .copy();
        tag.setTag("in", inputs);
        tag.setTag("out", result);
        resized.setTagCompound(tag);
        return resized;
    }

    private static NBTTagList scaled(IAEStack<?>[] stacks, long numerator, long denominator) {
        NBTTagList tags = new NBTTagList();
        try {
            for (IAEStack<?> stack : PatternAmounts.scale(stacks, numerator, denominator))
                tags.appendTag(stack == null ? new NBTTagCompound() : stack.toNBTGeneric());
        } catch (PatternRecipe.Failure failure) {
            throw new WebFailure(400, failure.code);
        }
        return tags;
    }
}
