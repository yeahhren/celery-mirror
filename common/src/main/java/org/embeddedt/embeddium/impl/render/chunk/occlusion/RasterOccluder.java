package org.embeddedt.embeddium.impl.render.chunk.occlusion;

import grondag.bitraster.BoxOccluder;
import grondag.bitraster.Matrix4L;
import grondag.bitraster.PackedBox;
import grondag.bitraster.PerspectiveRasterizer;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.joml.Matrix4fc;

public final class RasterOccluder extends BoxOccluder {
    /** Sections this close are drawn but never tested, since they're almost always visible and most costly to test */
    public static final int NEAR_SQUARED_CHUNK_DIST = 3;

    /** Beyond 7 chunks, expand tests by a block to absorb rasterization error. From canvas's trial and error. */
    private static final int FUZZ_SQUARED_CHUNK_DIST = 7 * 7;

    private int maxDrawnSquaredDist;
    private int backtrackCount;

    public RasterOccluder() {
        super(new PerspectiveRasterizer());
    }

    @Override
    public boolean isBoxVisible(int packedBox, int fuzz) {
        return isBoxVisibleFromPerspective(packedBox, fuzz);
    }

    @Override
    public void occludeBox(int packedBox) {
        occludeFromPerspective(packedBox);
    }

    /**
     * Clears the buffer for a new search. The matrix already carries rotation and projection but no
     * camera translation, so it is supplied as the projection with an identity model matrix;
     * {@link #prepareRegion} applies the camera-relative offset per section.
     */
    public void prepareScene(int viewVersion, Viewport viewport) {
        Matrix4fc vpMatrix = viewport.getVpMatrix();

        if (vpMatrix == null) {
            throw new IllegalStateException("viewport supplies no view matrix");
        }

        var transform = viewport.getTransform();

        this.maxDrawnSquaredDist = 0;
        this.backtrackCount = 0;

        invalidate();
        prepareScene(viewVersion, transform.x, transform.y, transform.z,
                Matrix4L::loadIdentity, m -> RasterMatrices.copy(vpMatrix, m));
    }

    /**
     * {@return whether any part of the section is unoccluded}
     *
     * <p>Must be called before {@link #drawOccluders}, or a section would occlude itself.
     */
    public boolean isSectionVisible(int originX, int originY, int originZ, int squaredChunkDist) {
        prepareRegion(originX, originY, originZ,
                PackedBox.rangeFromSquareChunkDist(squaredChunkDist), squaredChunkDist);

        if (squaredChunkDist <= NEAR_SQUARED_CHUNK_DIST) {
            return true;
        }

        boolean visible = isBoxVisible(PackedBox.FULL_BOX,
                squaredChunkDist >= FUZZ_SQUARED_CHUNK_DIST ? 1 : 0);

        if (!visible && squaredChunkDist < this.maxDrawnSquaredDist) {
            this.backtrackCount++;
        }

        return visible;
    }

    public void drawOccluders(int[] boxes, int squaredChunkDist) {
        int range = PackedBox.rangeFromSquareChunkDist(squaredChunkDist);

        for (int box : boxes) {
            if (range > PackedBox.range(box)) {
                break;
            }

            occludeBox(box);
        }

        if (squaredChunkDist > this.maxDrawnSquaredDist) {
            this.maxDrawnSquaredDist = squaredChunkDist;
        }
    }

    // the buffer holds coverage only, with no depth, so it's correct only if sections are drawn
    // front to back. our bfs visits in hop-count order, which approximates that but does not
    // guarantee it, so this reports how often the approximation was wrong.
    public int backtrackCount() {
        return this.backtrackCount;
    }
}
