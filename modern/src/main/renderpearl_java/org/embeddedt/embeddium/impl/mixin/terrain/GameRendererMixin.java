package org.embeddedt.embeddium.impl.mixin.terrain;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.GameRenderer;
import org.embeddedt.embeddium.impl.render.CeleritasWorldRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setProjectionMatrix(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lcom/mojang/blaze3d/ProjectionType;)V", ordinal = 0))
    private void celeritas$captureProjectionMatrix(CallbackInfo ci, @Local(ordinal = 0) Matrix4f projectionMatrix) {
        CeleritasWorldRenderer.instance().setCurrentChunkRenderProjection(projectionMatrix);
    }

    /**
     * Improved transparency renders translucent terrain through a multi-stage order-independent transparency
     * pipeline that Celeritas' chunk shaders do not implement, so it is disabled while Celeritas renders terrain.
     */
    @Inject(method = "useImprovedTransparency", at = @At("HEAD"), cancellable = true)
    private void celeritas$disableImprovedTransparency(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}
