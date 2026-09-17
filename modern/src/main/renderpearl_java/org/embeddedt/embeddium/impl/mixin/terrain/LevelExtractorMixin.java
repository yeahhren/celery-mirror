package org.embeddedt.embeddium.impl.mixin.terrain;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.CeleritasWorldRenderer;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderFogComponent;
import org.embeddedt.embeddium.impl.render.terrain.SimpleWorldRenderer;
import org.embeddedt.embeddium.impl.render.viewport.ViewportProvider;
import org.embeddedt.embeddium.impl.world.WorldRendererExtended;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private LevelRenderer levelRenderer;

    @Shadow
    private @Nullable ClientLevel level;

    @Unique
    private int celeritas$frame;

    @Unique
    private CeleritasWorldRenderer celeritas$renderer() {
        return ((WorldRendererExtended) this.levelRenderer).sodium$getWorldRenderer();
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void onWorldChanged(@Nullable ClientLevel world, CallbackInfo ci) {
        RenderDevice.enterManagedCode();

        try {
            this.celeritas$renderer().setWorld(world);
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    @Redirect(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SectionOcclusionGraph;consumeFrustumUpdate()Z"))
    private boolean onFrustumUpdate(SectionOcclusionGraph graph) {
        if (graph.consumeFrustumUpdate()) {
            this.celeritas$renderer().scheduleTerrainUpdate();
        }
        // Celeritas culls terrain itself, so vanilla's visible section list stays empty
        return false;
    }

    @Redirect(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;applyFrustum(Lnet/minecraft/client/renderer/culling/Frustum;)V"))
    private void skipVanillaFrustumCulling(LevelExtractor extractor, Frustum frustum) {
    }

    /**
     * Runs Celeritas' terrain culling before entities and block entities are extracted, since both rely on its result.
     */
    @Inject(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractVisibleEntities(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/renderer/state/level/LevelRenderState;)V"))
    private void cullTerrain(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        var viewport = ((ViewportProvider) camera.getCullFrustum()).sodium$createViewport();

        Vec3 pos = camera.position();
        float fogDistance = ChunkShaderFogComponent.FOG_SERVICE.getFogCutoff();

        var cameraState = new SimpleWorldRenderer.CameraState(
                pos.x, pos.y, pos.z,
                camera.xRot(), camera.yRot(), fogDistance
        );

        RenderDevice.enterManagedCode();

        try {
            this.celeritas$renderer().setupTerrain(viewport, cameraState, this.celeritas$frame++, this.minecraft.player.isSpectator(), false);
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    @Inject(method = "extractVisibleBlockEntities(Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/state/level/LevelRenderState;Lnet/minecraft/client/renderer/culling/Frustum;)V", at = @At("RETURN"))
    private void extractCeleritasBlockEntities(Camera camera, float partialTick, LevelRenderState renderState, @Nullable Frustum frustum, CallbackInfo ci) {
        var cameraPos = camera.position();
        this.celeritas$renderer().renderBlockEntities(new CeleritasWorldRenderer.BlockEntityRenderContext(
                new PoseStack(),
                renderState,
                cameraPos.x,
                cameraPos.y,
                cameraPos.z,
                this.level.destructionProgress(),
                partialTick,
                null
        ));
    }

    /**
     * @reason Redirect chunk updates to our renderer
     * @author JellySquid
     */
    @Overwrite
    public void setBlocksDirty(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        this.celeritas$renderer().scheduleRebuildForBlockArea(minX, minY, minZ, maxX, maxY, maxZ, false);
    }

    /**
     * @reason Redirect chunk updates to our renderer
     * @author JellySquid
     */
    @Overwrite
    public void setSectionRangeDirty(int minSectionX, int minSectionY, int minSectionZ, int maxSectionX, int maxSectionY, int maxSectionZ) {
        this.celeritas$renderer().scheduleRebuildForChunks(minSectionX, minSectionY, minSectionZ, maxSectionX, maxSectionY, maxSectionZ, false);
    }

    /**
     * @reason Redirect chunk updates to our renderer
     * @author JellySquid
     */
    @Overwrite
    private void setBlockDirty(BlockPos pos, boolean important) {
        this.celeritas$renderer().scheduleRebuildForBlockArea(pos.getX() - 1, pos.getY() - 1, pos.getZ() - 1, pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1, important);
    }

    /**
     * @reason Redirect chunk updates to our renderer
     * @author JellySquid
     */
    @Overwrite
    private void setSectionDirty(int x, int y, int z, boolean important) {
        this.celeritas$renderer().scheduleRebuildForChunk(x, y, z, important);
    }
}
