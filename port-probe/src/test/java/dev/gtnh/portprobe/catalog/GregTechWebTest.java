package dev.gtnh.portprobe.catalog;

import static org.junit.Assert.*;

import org.junit.Test;

import dev.gtnh.portprobe.api.web.WebCatalog;
import dev.gtnh.portprobe.api.web.WebResources;

public class GregTechWebTest {

    @Test
    public void generatedTextureRemovesOnlyLeadingItemPrefix() {
        assertEquals(
            "assets/gregtech/textures/items/gt.metaitem.01/645.png",
            GregTechWeb.generatedTexture("gt.metaitem.01", 645));
        assertEquals(
            "assets/gregtech/textures/items/gt.metaitem.01/645.png",
            GregTechWeb.generatedTexture("item.gt.metaitem.01", 645));
    }

    @Test
    public void bundledBaselineNamesIncludeGeneratedMaterialsAndComponentKeys() throws Exception {
        WebResources.close();
        try {
            long generation = ((Number) WebCatalog.field(WebResources.class, WebResources.class, "generation"))
                .longValue();
            java.lang.reflect.Method index = WebResources.class
                .getDeclaredMethod("indexSources", java.util.List.class, long.class);
            index.setAccessible(true);
            index.invoke(null, java.util.Collections.emptyList(), generation);
            assertEquals("石墨烯", WebResources.name("Material.graphene", "Graphene"));
            String prefix = WebResources.translate("gt.oreprefix.16x_material_wire", "missing");
            assertEquals("16x石墨烯导线", String.format(prefix, WebResources.name("Material.graphene", "Graphene")));
            assertEquals("机械臂（IV）", WebResources.name("gt.item.robot_arm.iv", "Robot Arm (IV)"));
        } finally {
            WebResources.close();
        }
    }
}
