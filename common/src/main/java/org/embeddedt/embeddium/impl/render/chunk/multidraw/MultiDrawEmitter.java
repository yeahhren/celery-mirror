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
                this.addDrawCommand(
                        SectionRenderDataUnsafe.getVertexOffset(pMeshData, facing),
                        SectionRenderDataUnsafe.getElementCount(pMeshData, facing),
                        SectionRenderDataUnsafe.getIndexOffset(pMeshData, facing),
                        (facingMask >> facing) & 1
                );
            }

            return;
        }

        int vertexOffset = 0;
        int elementCount = 0;
        int runActive = 0;

        // the slice mask contains every non-empty facing, so removing visible bits leaves culled non-empty facings
        int culledMask = SectionRenderDataUnsafe.getSliceMask(pMeshData) & ~facingMask;

        for (int facing = 0; facing < ModelQuadFacing.COUNT; facing++) {
            // each bit represents one directional mesh group - extract this group's visibility as 0 or 1
            int visible = (facingMask >> facing) & 1;
            // we should finish only when an active run reaches a culled non-empty facing
            int finishRun = runActive & ((culledMask >> facing) & 1);

            this.addDrawCommand(vertexOffset, elementCount, 0, finishRun);

            // (finishRun - 1) is -1 when continuing and 0 when finishing, preserving or clearing the count
            elementCount &= finishRun - 1;

            // finishRun can only be set for an active run, so xor closes that run
            runActive ^= finishRun;

            int currentVertexOffset = SectionRenderDataUnsafe.getVertexOffset(pMeshData, facing);
            int currentElementCount = SectionRenderDataUnsafe.getElementCount(pMeshData, facing);

            // start a run only when this facing is visible and no run remains active
            int startRun = visible & (runActive ^ 1);

            // negating startRun expands 0/1 to a zero/all-ones mask, selecting the old or current offset
            vertexOffset ^= (vertexOffset ^ currentVertexOffset) & -startRun;

            // multiplying by visible conditionally includes this facing's elements
            elementCount += currentElementCount * visible;

            // a visible facing opens or continues the run
            runActive |= visible;
        }

        this.addDrawCommand(vertexOffset, elementCount, 0, runActive);
    }

    void addDrawCommand(int vertexOffset, int elementCount, int indexOffset, int commandCount);
    void executeBatch(CommandList commandList, GlTessellation tessellation, GlPrimitiveType primitiveType);
    boolean isEmpty();
    int getIndexBufferSize();
    void clear();
    void delete();
}
