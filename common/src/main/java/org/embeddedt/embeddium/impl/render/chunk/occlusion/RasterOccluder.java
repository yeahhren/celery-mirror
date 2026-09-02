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

    private int backtrackCount;

    public enum SectionVisibility {
        /** nothing of the section is visible, and nothing behind it can be reached through it */
        HIDDEN,
        /** the section draws nothing visible, but the space it occupies is not fully covered, so
         *  traversal must continue through it or geometry behind it would be lost */
        TRAVERSABLE,
        /** the section is visible and can be used to occlude other sections */
        VISIBLE
    }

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

        this.backtrackCount = 0;

        invalidate();
        prepareScene(viewVersion, transform.x, transform.y, transform.z,
                Matrix4L::loadIdentity, m -> RasterMatrices.copy(vpMatrix, m));
    }

    /**
     * tests the tight bounds of what the section draws first. a section whose geometry is hidden
     * may still have unoccluded empty space, so a second test decides whether traversal continues.
     * must run before occlude(), or a section would occlude itself.
     */
    public SectionVisibility testSection(int originX, int originY, int originZ, int squaredChunkDist, int bounds) {
        prepareRegion(originX, originY, originZ,
                PackedBox.rangeFromSquareChunkDist(squaredChunkDist), squaredChunkDist);

        if (squaredChunkDist <= NEAR_SQUARED_CHUNK_DIST) {
            return SectionVisibility.VISIBLE;
        }

        int fuzz = squaredChunkDist >= FUZZ_SQUARED_CHUNK_DIST ? 1 : 0;

        if (isBoxVisible(bounds, fuzz)) {
            return SectionVisibility.VISIBLE;
        }

        if (squaredChunkDist < maxSquaredChunkDistance()) {
            this.backtrackCount++;
        }

        // only worth asking when the bounds were tighter than the section itself
        if (bounds != PackedBox.FULL_BOX && isBoxVisible(PackedBox.FULL_BOX, fuzz)) {
            return SectionVisibility.TRAVERSABLE;
        }

        return SectionVisibility.HIDDEN;
    }

    // the buffer holds coverage only, with no depth, so it's correct only if sections are drawn
    // front to back. our bfs visits in hop-count order, which approximates that but does not
    // guarantee it, so this reports how often the approximation was wrong.
    public int backtrackCount() {
        return this.backtrackCount;
    }
}
