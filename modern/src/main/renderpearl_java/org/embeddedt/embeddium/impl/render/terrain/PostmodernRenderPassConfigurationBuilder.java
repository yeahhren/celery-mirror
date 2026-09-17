package org.embeddedt.embeddium.impl.render.terrain;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.opengl.GlRenderPipeline;
import com.mojang.renderpearl.backend.opengl.GlSampler;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.backend.opengl.GlTextureView;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Mth;
import org.embeddedt.embeddium.impl.blaze3d.CeleritasGlStateCache;
import org.embeddedt.embeddium.impl.mixin.core.FrontendRenderPassAccessor;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.QuadPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.parameters.AlphaCutoffParameter;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GL33C;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class PostmodernRenderPassConfigurationBuilder {
    /**
     * The vanilla render pass that terrain is currently being drawn into. Since 26.3, vanilla opens a single pass
     * for opaque terrain, features and classic translucency, and forbids opening another one while it is active,
     * so Celeritas draws inside it instead of creating its own.
     */
    private static @Nullable RenderPass currentVanillaRenderPass;

    public static void setCurrentVanillaRenderPass(@Nullable RenderPass renderPass) {
        currentVanillaRenderPass = renderPass;
    }

    private static Optional<Float> getAlphaCutoff(ChunkSectionLayer layer) {
        return Optional.ofNullable(layer.pipeline(false).getShaderDefines().values().get("ALPHA_CUTOUT")).map(Float::parseFloat);
    }

    private record VanillaTerrainConfig(RenderPipeline pipeline, boolean hasAlphaCutoff, boolean translucencySorted) {
        private static VanillaTerrainConfig fromLayer(ChunkSectionLayer layer) {
            boolean hasAlphaCutoff = getAlphaCutoff(layer).orElse(0f) > 0;
            return new VanillaTerrainConfig(layer.pipeline(false), hasAlphaCutoff, layer.translucent());
        }
    }

    public record PostmodernPipeline(String name, VanillaTerrainConfig config) implements TerrainRenderPass.PipelineState {
        public static GpuSampler terrainSampler;

        @Override
        public void setup() {
            if (currentVanillaRenderPass == null) {
                throw new IllegalStateException("Terrain pass " + name + " drawn outside of a vanilla render pass");
            }
            if (terrainSampler == null) {
                // TODO switch to linear if shader fetches from texture manually for RGSS
                terrainSampler = RenderSystem.getDevice().createSampler(
                        AddressMode.CLAMP_TO_EDGE,
                        AddressMode.CLAMP_TO_EDGE,
                        FilterMode.NEAREST, FilterMode.NEAREST,
                        1, OptionalDouble.empty());
            }
            if (RenderSystem.getCompiledPipeline(config.pipeline()) instanceof FrontendRenderPipeline frontendPipeline
                    && frontendPipeline.backendRenderPipeline() instanceof GlRenderPipeline glPipeline) {
                // Applies vanilla's depth, blend and cull state for this layer
                glPipeline.bind();
            } else {
                throw new IllegalStateException("Celeritas requires the OpenGL backend");
            }
            GlStateManager._activeTexture(GL32C.GL_TEXTURE0);
            bindAndApplyConfig(Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView(), 0, terrainSampler);
            GlStateManager._activeTexture(GL32C.GL_TEXTURE2);
            bindAndApplyConfig(Minecraft.getInstance().gameRenderer.lightmap(), 2, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            GlStateManager._activeTexture(GL32C.GL_TEXTURE0);
        }

        private static void bindAndApplyConfig(GpuTextureView view, int id, GpuSampler sampler) {
            if (view instanceof GlTextureView glView) {
                GlStateManager._bindTexture(glView.texture().glId());
            } else {
                throw new IllegalStateException("Unexpected texture view class: " + view.getClass().getName());
            }
            if (sampler instanceof GlSampler glSampler) {
                GL33C.glBindSampler(id, glSampler.getId());
            } else {
                throw new IllegalStateException();
            }
            int j = GL32C.GL_TEXTURE_2D;
            GlStateManager._texParameter(j, GL32C.GL_TEXTURE_BASE_LEVEL, view.baseMipLevel());
            GlStateManager._texParameter(j, GL32C.GL_TEXTURE_MAX_LEVEL, view.baseMipLevel() + view.mipLevels() - 1);
        }

        @Override
        public void clear() {
            GlStateManager._activeTexture(GL32C.GL_TEXTURE0);
            GlStateManager._bindTexture(0);
            GL33C.glBindSampler(0, 0);
            GlStateManager._activeTexture(GL32C.GL_TEXTURE2);
            GlStateManager._bindTexture(0);
            GL33C.glBindSampler(2, 0);
            GlStateManager._activeTexture(GL32C.GL_TEXTURE0);
            // The GL backend skips rebinding programs, vertex arrays, buffers and textures it thinks are still
            // bound, which is no longer true after our draws
            var renderPass = Objects.requireNonNull(currentVanillaRenderPass);
            ((CeleritasGlStateCache) ((FrontendRenderPassAccessor) renderPass).celeritas$getBackend()).celeritas$invalidateCachedGlState();
            ((CeleritasGlStateCache) ((FrontendCommandEncoder) RenderSystem.getDevice().createCommandEncoder()).backend()).celeritas$invalidateCachedGlState();
        }
    }

    public static RenderPassConfiguration<ChunkSectionLayer> createRenderPassConfiguration(ChunkVertexType vertexType) {
        Map<ChunkSectionLayer, Material> materialMap = new EnumMap<>(ChunkSectionLayer.class);
        Map<ChunkSectionLayer, Collection<TerrainRenderPass>> renderPasses = new EnumMap<>(ChunkSectionLayer.class);
        Map<VanillaTerrainConfig, TerrainRenderPass> vanillaPasses = new HashMap<>();
        AtomicInteger id = new AtomicInteger(1);
        for (ChunkSectionLayer layer : ChunkSectionLayer.values()) {
            var config = VanillaTerrainConfig.fromLayer(layer);
            var terrainPass = vanillaPasses.computeIfAbsent(config, c -> {
                var name = "generated_for_" + layer.label();
                var pass = TerrainRenderPass.builder()
                        .name(name)
                        .fragmentDiscard(c.hasAlphaCutoff())
                        .vertexType(vertexType)
                        .primitiveType(QuadPrimitiveType.TRIANGULATED)
                        .useReverseOrder(c.translucencySorted())
                        .pipelineState(new PostmodernPipeline(name, c))
                        .useTranslucencySorting(c.translucencySorted())
                        .build();
                renderPasses.computeIfAbsent(layer, $ -> new ArrayList<>()).add(pass);
                return pass;
            });
            var alphaCutoff = getAlphaCutoff(layer).map(a -> {
                if (Mth.equal(a, 0.01f)) {
                    return AlphaCutoffParameter.ONE_TENTH; // TODO figure out how to deal with 0.01
                } else {
                    return AlphaCutoffParameter.valueOf(a);
                }
            }).orElse(AlphaCutoffParameter.ZERO);
            materialMap.put(layer, new Material(terrainPass, alphaCutoff, true));
        }
        renderPasses.replaceAll((layer, list) -> List.copyOf(list));
        return new RenderPassConfiguration<>(materialMap, renderPasses,
                materialMap.get(ChunkSectionLayer.SOLID),
                materialMap.get(ChunkSectionLayer.CUTOUT),
                materialMap.get(ChunkSectionLayer.TRANSLUCENT));
    }
}
