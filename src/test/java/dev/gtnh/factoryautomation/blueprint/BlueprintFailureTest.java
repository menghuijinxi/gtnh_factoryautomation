package dev.gtnh.factoryautomation.blueprint;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.StatCollector;
import net.minecraft.util.StringTranslate;

import org.junit.Test;

import dev.gtnh.factoryautomation.toolbag.ToolBagTestItems;
import dev.gtnh.factoryautomation.upgrade.BlockPos;

public class BlueprintFailureTest {

    @Test
    public void chineseObjectNameAndReasonSurviveChatAndSummarySerialization() throws Exception {
        Field localized = StatCollector.class.getDeclaredField("localizedName");
        localized.setAccessible(true);
        Field table = StringTranslate.class.getDeclaredField("languageList");
        table.setAccessible(true);
        Map<String, String> language = (Map<String, String>) table.get(localized.get(null));
        Map<String, String> previous = new HashMap<>(language);
        try {
            StringTranslate.inject(getClass().getResourceAsStream("/assets/factoryautomation/lang/zh_CN.lang"));
            ItemStack part = ToolBagTestItems.ordinary(1)
                .setStackDisplayName("ME 流体 P2P 通道");
            BlueprintFailure failure = BlueprintFailure.unsupported("part")
                .subject(part, this);
            NBTTagCompound summary = BlueprintSummary.error(7, failure);
            summary.setString("position", new BlockPos(-17, 88, 25).toString());
            assertEquals(7, summary.getInteger("window"));
            assertEquals("factoryautomation.blueprint.unsupported", summary.getString("status"));
            assertEquals("ME 流体 P2P 通道", BlueprintSummary.failureSubject(summary));
            assertTrue(
                BlueprintSummary.errorText(summary)
                    .contains("-17, 88, 25"));
            assertTrue(
                BlueprintSummary.errorText(summary)
                    .contains("标准配置复制接口"));
            List<IChatComponent> lines = BlueprintSummary.chatMessages(failure);
            assertEquals(2, lines.size());
            assertTrue(
                lines.get(0)
                    .getUnformattedText()
                    .contains("ME 流体 P2P 通道"));
            assertTrue(
                lines.get(1)
                    .getUnformattedText()
                    .contains("标准配置复制接口"));
        } finally {
            language.clear();
            language.putAll(previous);
        }
    }

    @Test
    public void diagnosticItemKeepsNameAndVariantWithoutCopyingStoredContents() {
        ItemStack item = ToolBagTestItems.ordinary(64)
            .setStackDisplayName("特殊输入总成");
        item.setItemDamage(17);
        item.getTagCompound()
            .setString("inventory", "stored machine contents");
        BlueprintFailure failure = BlueprintFailure.unsupported("tile")
            .subject(item, this);
        NBTTagCompound first = failure.details();
        ItemStack diagnostic = ItemStack.loadItemStackFromNBT(first.getCompoundTag("item"));
        assertEquals(1, diagnostic.stackSize);
        assertEquals(17, diagnostic.getItemDamage());
        assertEquals("特殊输入总成", diagnostic.getDisplayName());
        assertFalse(
            diagnostic.getTagCompound()
                .hasKey("inventory"));
        assertEquals(
            "stored machine contents",
            item.getTagCompound()
                .getString("inventory"));
        first.setString("reason", "changed");
        assertEquals(
            "factoryautomation.blueprint.reason.tile",
            failure.details()
                .getString("reason"));
    }

    @Test
    public void inventoryFailureRetainsActualSlotCountAndLimit() {
        BlueprintFailure failure = BlueprintFailure.unsupported("inventory", "patterns", 4096, 1024);
        NBTTagCompound details = BlueprintSummary.error(-1, failure)
            .getCompoundTag("failure");
        assertEquals(
            "patterns",
            details.getTagList("arguments", 8)
                .getStringTagAt(0));
        assertEquals(
            "4096",
            details.getTagList("arguments", 8)
                .getStringTagAt(1));
        assertEquals(
            "1024",
            details.getTagList("arguments", 8)
                .getStringTagAt(2));
    }

    @Test
    public void legacyPositionAndUnexpectedFailuresKeepTheirOriginalFallbackBehavior() {
        NBTTagCompound legacy = BlueprintSummary.error(4, BlueprintState.error("permission", new BlockPos(1, 2, 3)));
        assertEquals("factoryautomation.blueprint.permission", legacy.getString("status"));
        assertEquals("1, 2, 3", legacy.getString("position"));
        assertFalse(legacy.hasKey("failure"));
        assertEquals(
            2,
            BlueprintSummary.chatMessages(BlueprintState.error("permission", new BlockPos(1, 2, 3)))
                .size());
        NBTTagCompound invalid = BlueprintSummary.error(-1, new IllegalStateException("third-party failure"));
        assertEquals("factoryautomation.blueprint.invalid", invalid.getString("status"));
        assertFalse(invalid.hasKey("position"));
    }
}
