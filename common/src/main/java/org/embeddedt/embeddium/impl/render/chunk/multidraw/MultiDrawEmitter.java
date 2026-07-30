package org.embeddedt.embeddium.impl.render.chunk.multidraw;

import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlTessellation;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.chunk.data.SectionRenderDataUnsafe;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;

public interface MultiDrawEmitter {
    int MAX_COMMAND_COUNT = (ModelQuadFacing.COUNT * RenderRegion.REGION_SIZE) + 1;

    default void addDrawCommands(long pMeshData, int facingMask, boolean sorted) {
        if (sorted) {
            for (int facing = 0; facing < ModelQuadFacing.COUNT; facing++) {
                if ((facingMask & (1 << facing)) != 0) {
                    this.addDrawCommand(
                            SectionRenderDataUnsafe.getVertexOffset(pMeshData, facing),
                            SectionRenderDataUnsafe.getElementCount(pMeshData, facing),
                            SectionRenderDataUnsafe.getIndexOffset(pMeshData, facing)
                    );
                }
            }

            return;
        }

        int vertexOffset = 0;
        int elementCount = 0;

        for (int facing = 0; facing < ModelQuadFacing.COUNT; facing++) {
            int currentElementCount = SectionRenderDataUnsafe.getElementCount(pMeshData, facing);

            if (currentElementCount == 0) {
                continue;
            }

            if ((facingMask & (1 << facing)) == 0) {
                if (elementCount != 0) {
                    this.addDrawCommand(vertexOffset, elementCount, 0);
                    elementCount = 0;
                }

                continue;
            }

            if (elementCount == 0) {
                vertexOffset = SectionRenderDataUnsafe.getVertexOffset(pMeshData, facing);
            }

            elementCount += currentElementCount;
        }

        if (elementCount != 0) {
            this.addDrawCommand(vertexOffset, elementCount, 0);
        }
    }

    void addDrawCommand(int vertexOffset, int elementCount, int indexOffset);
    void executeBatch(CommandList commandList, GlTessellation tessellation, GlPrimitiveType primitiveType);
    boolean isEmpty();
    int getIndexBufferSize();
    void clear();
    void delete();
}
