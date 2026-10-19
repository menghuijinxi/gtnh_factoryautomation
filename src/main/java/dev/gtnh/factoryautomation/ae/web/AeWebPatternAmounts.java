package dev.gtnh.factoryautomation.ae.web;

import net.minecraft.item.ItemStack;

import com.google.gson.JsonObject;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEStack;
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
        try {
            return dev.gtnh.factoryautomation.ae.pattern.PatternEditing
                .scale(original, details, numerator, denominator);
        } catch (PatternRecipe.Failure failure) {
            throw new WebFailure(400, failure.code);
        }
    }
}
