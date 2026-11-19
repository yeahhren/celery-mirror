package org.embeddedt.embeddium.impl.render.immediate;

import org.embeddedt.embeddium.impl.gl.shader.*;
import org.embeddedt.embeddium.impl.gl.shader.uniform.*;
import org.embeddedt.embeddium.impl.gl.compat.FogHelper;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderComponent;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderEnvironment;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.joml.Matrix4f;

import java.util.IdentityHashMap;
import java.util.Map;

public class CloudShader implements AutoCloseable {
    private static final int ATTRIBUTE_POSITION = 0;
    private static final int ATTRIBUTE_COLOR = 1;
    private static final int FRAG_COLOR = 0;

    private static final ChunkShaderEnvironment ENVIRONMENT = new ChunkShaderEnvironment(FogHelper.INSTANCE);

    private final Map<ChunkShaderComponent.Factory<?>, GlProgram<CloudShaderInterface>> programs = new IdentityHashMap<>();

    private GlProgram<CloudShaderInterface> program;

    private static GlProgram<CloudShaderInterface> createShader(ChunkShaderComponent.Factory<?> fog) {
        ShaderConstants constants = ShaderConstants.builder().addAll(fog.getDefines()).build();

        GlShader vertShader = ShaderLoader.loadShader(ShaderType.VERTEX, "sodium:clouds/clouds.vsh", constants);

        GlShader fragShader = ShaderLoader.loadShader(ShaderType.FRAGMENT, "sodium:clouds/clouds.fsh", constants);

        try {
            return GlProgram.builder("celeritas:cloud_shader")
                    .attachShader(vertShader)
                    .attachShader(fragShader)
                    .bindAttribute("Position", ATTRIBUTE_POSITION)
                    .bindAttribute("Color", ATTRIBUTE_COLOR)
                    .bindFragmentData("fragColor", FRAG_COLOR)
                    .link(context -> new CloudShaderInterface(context, fog.create(context, ENVIRONMENT)));
        } finally {
            vertShader.delete();
            fragShader.delete();
        }
    }

    public void prepareForDraw(Matrix4f modelViewMatrix, Matrix4f projectionMatrix, float r, float g, float b, float a) {
        this.program = this.programs.computeIfAbsent(FogHelper.INSTANCE.getFogMode(), CloudShader::createShader);
        this.program.bind();
        FogHelper.INSTANCE.bindSkyTexture();

        this.program.getInterface().setupState(modelViewMatrix, projectionMatrix, r, g, b, a);
    }

    public void clear() {
        this.program.unbind();
    }

    @Override
    public void close() {
        this.programs.values().forEach(GlProgram::delete);
        this.programs.clear();
    }

    static class CloudShaderInterface {
        private final GlUniformMatrix4f uniformModelViewMatrix;
        private final GlUniformMatrix4f uniformProjectionMatrix;
        private final GlUniformFloat4v uniformMainColor;
        private final ChunkShaderComponent fog;

        public CloudShaderInterface(ShaderBindingContext context, ChunkShaderComponent fog) {
            this.uniformModelViewMatrix = context.bindUniform("ModelViewMat", GlUniformMatrix4f::new);
            this.uniformProjectionMatrix = context.bindUniform("ProjMat", GlUniformMatrix4f::new);
            this.uniformMainColor = context.bindUniform("ColorModulator", GlUniformFloat4v::new);
            this.fog = fog;
        }

        public void setupState(Matrix4f modelViewMatrix, Matrix4f projectionMatrix, float r, float g, float b, float a) {
            this.uniformModelViewMatrix.set(modelViewMatrix);
            this.uniformProjectionMatrix.set(projectionMatrix);
            this.uniformMainColor.set(new float[] { r, g, b, a });
            this.fog.setup();
        }
    }
}
