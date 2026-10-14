package dev.gtnh.factoryautomation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import appeng.client.render.highlighter.BlockPosHighlighter;

/** Keep AE's interface-terminal renderer, but give diagnostics a fixed time to walk to nearby buses too. */
@Mixin(value = BlockPosHighlighter.class, remap = false)
public interface AccessorBlockPosHighlighter {

    @Accessor("expireHighlightTime")
    void factoryautomation$expiresAt(long time);
}
