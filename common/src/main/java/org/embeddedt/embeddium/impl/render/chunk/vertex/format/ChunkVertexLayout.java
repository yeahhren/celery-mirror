package org.embeddedt.embeddium.impl.render.chunk.vertex.format;

import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.ChunkPrimitiveType;

/**
 * Describes how the shader fetches a vertex type's data, and how much space one primitive takes in the geometry buffer.
 */
public sealed interface ChunkVertexLayout permits ChunkVertexLayout.Attributes, ChunkVertexLayout.Pulled {
    /**
     * {@return the number of bytes one primitive of the given type occupies in the geometry buffer}
     */
    int bytesPerPrimitive(ChunkPrimitiveType primitiveType);

    /**
     * {@return the attribute format of the given layout}
     * @throws UnsupportedOperationException if the layout is not fetched through vertex attributes
     */
    static GlVertexFormat requireAttributes(ChunkVertexLayout layout) {
        if (layout instanceof Attributes attributes) {
            return attributes.format();
        }

        throw new UnsupportedOperationException("Vertex pulling is not supported: " + layout);
    }

    /**
     * Vertices fetched through vertex attributes.
     */
    record Attributes(GlVertexFormat format) implements ChunkVertexLayout {
        @Override
        public int bytesPerPrimitive(ChunkPrimitiveType primitiveType) {
            return this.format.getStride() * primitiveType.getVerticesPerPrimitive();
        }
    }

    /**
     * One record per primitive, read by the vertex shader from a texture buffer using {@code gl_VertexID}. The layout
     * within the record is defined by the vertex type's GLSL decoder.
     */
    record Pulled(int verticesPerRecord, int bytesPerRecord) implements ChunkVertexLayout {
        public Pulled {
            if (bytesPerRecord % 4 != 0) {
                throw new IllegalArgumentException("Records are fetched as 32-bit words, but are " + bytesPerRecord + " bytes");
            }
        }

        @Override
        public int bytesPerPrimitive(ChunkPrimitiveType primitiveType) {
            if (primitiveType.getVerticesPerPrimitive() != this.verticesPerRecord) {
                throw new IllegalArgumentException("Layout holds " + this.verticesPerRecord + " vertices per record, but "
                        + primitiveType + " has " + primitiveType.getVerticesPerPrimitive());
            }

            return this.bytesPerRecord;
        }
    }
}
