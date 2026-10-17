package dev.gtnh.factoryautomation.ae.web;

import net.minecraft.world.WorldServer;

import com.google.gson.JsonObject;

import dev.gtnh.factoryautomation.ae.pattern.AutoPatternService;
import dev.gtnh.factoryautomation.ae.pattern.PatternRecipe;
import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebFailure;
import dev.gtnh.portprobe.api.web.WebJson;
import dev.gtnh.portprobe.api.web.WebPlayers;
import dev.gtnh.portprobe.api.web.WebRecipes;
import dev.gtnh.portprobe.api.web.WebUser;

/** HTTP adapter only; matching, native encoding and transactional installation are reusable game services. */
final class AeWebAutoPattern {

    private AeWebAutoPattern() {}

    static JsonObject install(WebUser user, TileWebInterface tile, JsonObject input) throws Exception {
        WebRecipes.Entry entry = WebRecipes.require(WebJson.text(input, "recipe", ""));
        try {
            PatternRecipe recipe = PatternRecipe
                .of(entry.nativeRecipe(), entry.recipeMap(), entry.output(), entry.fluidOutput());
            if (input.has("multiplier")) recipe.withMultiplier(multiplier(WebJson.text(input, "multiplier", "")));
            AutoPatternService.Result installed = AutoPatternService.install(
                tile.getProxy()
                    .getGrid(),
                WebPlayers.player(user, (WorldServer) tile.getWorldObj()),
                AeWebServer.source(user, tile),
                recipe);
            JsonObject result = new JsonObject();
            result.addProperty("ok", true);
            result.addProperty("existing", installed.existing);
            result.addProperty("arcane", installed.arcane);
            result.addProperty("slot", installed.slot);
            result.addProperty("capacityCards", installed.capacityCards);
            result.addProperty(
                "machine",
                installed.machine.xCoord + ", " + installed.machine.yCoord + ", " + installed.machine.zCoord);
            result.addProperty(
                "location",
                installed.destination.xCoord + ", "
                    + installed.destination.yCoord
                    + ", "
                    + installed.destination.zCoord);
            result.addProperty("dimension", installed.destination.getWorldObj().provider.dimensionId);
            result.add("pattern", WebCatalog.describe(installed.pattern, 1));
            return result;
        } catch (PatternRecipe.Failure failure) {
            throw new WebFailure(409, failure.code);
        }
    }

    static long multiplier(String value) {
        return positiveLong(value, "invalid_pattern_multiplier");
    }

    static long outputAmount(String amount) {
        return positiveLong(amount, "invalid_pattern_amount");
    }

    private static long positiveLong(String amount, String invalid) {
        if (!amount.matches("[1-9][0-9]{0,18}")) throw new WebFailure(400, invalid);
        try {
            return Long.parseLong(amount);
        } catch (NumberFormatException failure) {
            throw new WebFailure(400, "pattern_amount_overflow");
        }
    }
}
