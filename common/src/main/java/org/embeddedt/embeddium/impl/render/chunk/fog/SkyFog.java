package org.embeddedt.embeddium.impl.render.chunk.fog;

import org.embeddedt.embeddium.impl.gl.shader.ShaderBindingContext;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloat;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformInt;
import org.embeddedt.embeddium.impl.render.ShaderModBridge;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderComponent;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderEnvironment;
import org.taumc.celeritas.lwjgl.GL11;
import org.taumc.celeritas.lwjgl.GL13;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public final class SkyFog {
    // The capture leaves the sky texture bound here for the rest of the frame, so nothing else may use this unit.
    public static final int TEXTURE_UNIT = 14;

    private static final Map<ChunkShaderComponent.Factory<?>, Variant> VARIANTS = new IdentityHashMap<>();

    private static int texture, width, height;
    private static boolean captured;

    private SkyFog() {
    }

    public static boolean isEnabled(FogService fogService) {
        return fogService.useSkyFog() && !ShaderModBridge.areShadersEnabled();
    }

    public static boolean isCaptured() {
        return captured;
    }

    public static void invalidate() {
        captured = false;
    }

    public static void capture(int width, int height) {
        if (texture == 0) {
            texture = LWJGL.glGenTextures();
        }

        int previous = LWJGL.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        LWJGL.glActiveTexture(GL13.GL_TEXTURE0 + TEXTURE_UNIT);
        LWJGL.glBindTexture(GL11.GL_TEXTURE_2D, texture);

        if (SkyFog.width != width || SkyFog.height != height) {
            SkyFog.width = width;
            SkyFog.height = height;
            LWJGL.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, null);
            // texelFetch ignores filtering, but the default mipmapped min filter would leave the texture incomplete
            LWJGL.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            LWJGL.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        }

        LWJGL.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        LWJGL.glActiveTexture(previous);
        captured = true;
    }

    public static ChunkShaderComponent.Factory<?> select(ChunkShaderComponent.Factory<?> fog) {
        if (!captured) {
            return fog;
        }

        Collection<String> defines = fog.getDefines();

        if (!defines.contains("USE_FOG_SMOOTH") && !defines.contains("USE_FOG_POSTMODERN")) {
            return fog;
        }

        return VARIANTS.computeIfAbsent(fog, Variant::new);
    }

    public static void delete() {
        if (texture != 0) {
            LWJGL.glDeleteTextures(texture);
            texture = 0;
            width = 0;
            height = 0;
        }

        captured = false;
    }

    private static final class Variant implements ChunkShaderComponent.Factory<ChunkShaderComponent> {
        private final ChunkShaderComponent.Factory<?> fog;
        private final List<String> defines;

        private Variant(ChunkShaderComponent.Factory<?> fog) {
            this.fog = fog;
            this.defines = new ArrayList<>(fog.getDefines());
            this.defines.add("USE_SKY_FOG");
        }

        @Override
        public ChunkShaderComponent create(ShaderBindingContext context, ChunkShaderEnvironment environment) {
            ChunkShaderComponent fog = this.fog.create(context, environment);
            FogService fogService = environment.fogService();
            GlUniformInt sampler = context.bindUniformIfPresent("u_SkyTex", GlUniformInt::new);
            GlUniformFloat edgeStart = context.bindUniformIfPresent("u_SkyFogEdgeStart", GlUniformFloat::new);
            GlUniformFloat edgeEnd = context.bindUniformIfPresent("u_SkyFogEdgeEnd", GlUniformFloat::new);

            return () -> {
                fog.setup();

                if (sampler != null) {
                    sampler.setInt(TEXTURE_UNIT);
                }

                if (edgeStart != null) {
                    edgeStart.setFloat(fogService.getSkyFogEdgeStart());
                }

                if (edgeEnd != null) {
                    edgeEnd.setFloat(fogService.getSkyFogEdgeEnd());
                }
            };
        }

        @Override
        public Collection<String> getDefines() {
            return this.defines;
        }
    }
}
