package org.embeddedt.embeddium.impl.mixin.terrain;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ChunkLoadingRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.CeleritasWorldRenderer;
import org.embeddedt.embeddium.impl.render.terrain.PostmodernRenderPassConfigurationBuilder;
import org.embeddedt.embeddium.impl.world.WorldRendererExtended;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Map;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin implements WorldRendererExtended {
    @Shadow
    @Final
    LevelRenderState levelRenderState;

    @Unique
    private CeleritasWorldRenderer celeritas$renderer;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void initializeRenderer(CallbackInfo ci) {
        this.celeritas$renderer = new CeleritasWorldRenderer(Minecraft.getInstance());
    }

    @Redirect(method = "invalidateCompiledGeometry", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;getEffectiveRenderDistance()I"))
    private int nullifyBuiltChunkStorage(Options options) {
        // Do not allow any resources to be allocated
        return 0;
    }

    @Inject(method = "invalidateCompiledGeometry", at = @At("RETURN"))
    private void onReload(CallbackInfo ci) {
        RenderDevice.enterManagedCode();

        try {
            this.celeritas$renderer.reload();
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    /**
     * @author embeddedt
     * @reason Celeritas does its own occlusion culling during extraction, and vanilla's graph has no sections
     */
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SectionOcclusionGraph;update(Lnet/minecraft/client/renderer/state/level/CameraRenderState;ILnet/minecraft/client/renderer/state/level/ChunkLoadingRenderState;)V"))
    private void skipVanillaOcclusionUpdate(SectionOcclusionGraph graph, CameraRenderState camera, int fov, ChunkLoadingRenderState chunkLoadingRenderState) {
    }

    @Unique
    private ChunkSectionsToRender celeritas$prepareEmptyChunkRenders(Matrix4fc modelViewMatrix) {
        GpuTextureView blockAtlas = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
        celeritas$renderer.setCurrentChunkRenderPose(new Matrix4f(modelViewMatrix));
        GpuBufferSlice terrainTransformUbo = RenderSystem.getDynamicUniforms().writeTerrainTransform(modelViewMatrix, blockAtlas.getWidth(0), blockAtlas.getHeight(0));
        Map<ChunkSectionLayer, List<RenderPass.Draw<GpuBufferSlice[]>>> draws = new java.util.EnumMap<>(ChunkSectionLayer.class);
        for (ChunkSectionLayer layer : ChunkSectionLayer.values()) {
            draws.put(layer, List.of());
        }
        return new ChunkSectionsToRender.DrawSeparate(terrainTransformUbo, draws, 0, new GpuBufferSlice[0]);
    }

    /**
     * @author embeddedt
     * @reason Celeritas renders the chunks itself, so we return a blank list here.
     */
    @Overwrite
    public ChunkSectionsToRender prepareChunkRenders(Matrix4fc modelViewMatrix, boolean respectTranslucentOrder) {
        return celeritas$prepareEmptyChunkRenders(modelViewMatrix);
    }

    /**
     * @author embeddedt
     * @reason Celeritas renders the chunks itself, so we return a blank list here.
     */
    @Overwrite
    public ChunkSectionsToRender prepareChunkRendersIndirect(Matrix4fc modelViewMatrix, boolean respectTranslucentOrder) {
        return celeritas$prepareEmptyChunkRenders(modelViewMatrix);
    }

    @Redirect(method = { "executeSolid", "executeClassicTransparency" }, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;renderGroup(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/textures/GpuSampler;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Z)V"))
    private void renderChunksWithCeleritas(ChunkSectionsToRender sectionsToRender, ChunkSectionLayerGroup group, RenderPass renderPass, GpuSampler sampler, GpuTextureView atlas, boolean renderWireframeTerrain) {
        RenderDevice.enterManagedCode();
        PostmodernRenderPassConfigurationBuilder.setCurrentVanillaRenderPass(renderPass);
        var cameraPos = this.levelRenderState.cameraRenderState.pos;
        try {
            for (ChunkSectionLayer layer : group.layers()) {
                celeritas$renderer.drawChunkLayer(layer, cameraPos.x, cameraPos.y, cameraPos.z);
            }
        } finally {
            PostmodernRenderPassConfigurationBuilder.setCurrentVanillaRenderPass(null);
            RenderDevice.exitManagedCode();
        }
    }

    @Override
    public CeleritasWorldRenderer sodium$getWorldRenderer() {
        return celeritas$renderer;
    }

    /**
     * @author embeddedt
     * @reason Use Celeritas' section state; chunk fade-in is not supported
     */
    @Overwrite
    public boolean isSectionCompiledAndVisible(BlockPos pos, long chunkFadeDuration) {
        return this.celeritas$renderer.isSectionReady(
                SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getY()),
                SectionPos.blockToSectionCoord(pos.getZ())
        );
    }
}
