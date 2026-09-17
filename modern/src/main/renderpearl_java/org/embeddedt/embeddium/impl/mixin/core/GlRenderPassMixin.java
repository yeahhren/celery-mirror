package org.embeddedt.embeddium.impl.mixin.core;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import it.unimi.dsi.fastutil.booleans.BooleanList;
import org.embeddedt.embeddium.impl.blaze3d.CeleritasGlStateCache;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = { "com/mojang/renderpearl/backend/opengl/GlRenderPass" })
public abstract class GlRenderPassMixin implements CeleritasGlStateCache {
    @Shadow
    protected boolean vertexBufferDirty;
    @Shadow
    protected @Nullable GpuBuffer indexBuffer;
    @Shadow
    protected boolean indexBufferDirty;
    @Shadow
    protected boolean scissorStateDirty;
    @Shadow
    @Final
    protected BooleanList dirtyUniforms;
    @Shadow
    protected boolean anyUniformDirty;
    @Shadow
    protected @Nullable GpuBufferSlice pushConstants;
    @Shadow
    protected boolean pushConstantsDirty;

    @Override
    public void celeritas$invalidateCachedGlState() {
        this.vertexBufferDirty = true;
        this.indexBufferDirty = this.indexBuffer != null;
        this.scissorStateDirty = true;
        for (int i = 0; i < this.dirtyUniforms.size(); i++) {
            this.dirtyUniforms.set(i, true);
        }
        this.anyUniformDirty = true;
        this.pushConstantsDirty = this.pushConstants != null;
    }
}
