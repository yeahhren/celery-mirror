package org.embeddedt.embeddium.impl.mixin.core;

import com.mojang.renderpearl.backend.opengl.GlRenderPipeline;
import org.embeddedt.embeddium.impl.blaze3d.CeleritasGlStateCache;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = { "com/mojang/renderpearl/backend/opengl/GlCommandEncoder" })
public abstract class GlCommandEncoderMixin implements CeleritasGlStateCache {
    @Shadow
    private @Nullable GlRenderPipeline lastPipeline;

    @Override
    public void celeritas$invalidateCachedGlState() {
        // Forces the next draw to rebind its pipeline's program and fixed-function state
        this.lastPipeline = null;
    }
}
