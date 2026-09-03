package org.embeddedt.embeddium.impl.render.chunk.occlusion;

import grondag.bitraster.AbstractRasterizer;
import grondag.bitraster.BoxOccluder;
import grondag.bitraster.Constants;
import grondag.bitraster.Matrix4L;
import grondag.bitraster.PackedBox;
import grondag.bitraster.PerspectiveRasterizer;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.joml.Matrix4fc;

public final class RasterOccluder extends BoxOccluder {
    /** Sections this close are drawn but never tested, since they're almost always visible and most costly to test */
    public static final int NEAR_SQUARED_CHUNK_DIST = 3;

    private int backtrackCount;

    /** Work counters for benchmarks; only maintained when {@link AbstractRasterizer#STATS} is set. */
    public static long STAT_CENTER_HIT, STAT_AIR_TESTS, STAT_AIR_VISIBLE, STAT_NEAR;
    public static long STAT_TEST_NANOS, STAT_OCCLUDE_NANOS, STAT_SECTIONS, STAT_OCCLUDED_SECTIONS;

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
    public void prepareScene(int viewVersion, Viewport viewport, float searchDistance) {
        Matrix4fc vpMatrix = viewport.getVpMatrix();

        if (vpMatrix == null) {
            throw new IllegalStateException("viewport supplies no view matrix");
        }

        var transform = viewport.getTransform();

        this.backtrackCount = 0;

        chooseBufferSize(vpMatrix, searchDistance);
        invalidate();
        prepareScene(viewVersion, transform.x, transform.y, transform.z,
                Matrix4L::loadIdentity, m -> RasterMatrices.copy(vpMatrix, m));
    }

    /**
     * Sizes each axis of the buffer so that a block at the search distance spans at least one pixel along it,
     * which is what keeps a one-block gap between occluders from closing under pixel-centre sampling. The
     * projection scale of an axis is the length of the matching row of the view-projection matrix: for a
     * perspective matrix those rows are {@code (1/(aspect tan(fov/2)), 0, 0, 0)} and {@code (0, 1/tan(fov/2), 0, 0)},
     * and the camera rotation they are multiplied by preserves length. Bobbing folded into the matrix adds a
     * rotation and a translation, neither of which changes that. The axes differ by the aspect ratio, so a
     * widescreen view needs a wider buffer than it is tall.
     *
     * <p>An axis only grows when the current buffer falls short and only shrinks when the next size down
     * would still have a quarter margin, so field-of-view animation cannot thrash it.
     */
    private void chooseBufferSize(Matrix4fc vp, float searchDistance) {
        // orthographic or degenerate matrices have no perspective row; keep whatever we have
        float perspectiveRow = (float) Math.sqrt((vp.m03() * vp.m03()) + (vp.m13() * vp.m13()) + (vp.m23() * vp.m23()));

        if (!(perspectiveRow > 0.5f) || !(searchDistance > 0)) {
            return;
        }

        float scaleX = (float) Math.sqrt((vp.m00() * vp.m00()) + (vp.m10() * vp.m10()) + (vp.m20() * vp.m20()));
        float scaleY = (float) Math.sqrt((vp.m01() * vp.m01()) + (vp.m11() * vp.m11()) + (vp.m21() * vp.m21()));

        if (!(scaleX > 0) || !(scaleY > 0)) {
            return;
        }

        // pixels per block at distance d along an axis is size * scale / (2d); require at least one
        int widthBits = chooseAxisBits(bufferWidth(), (2.0f * searchDistance) / scaleX);
        int heightBits = chooseAxisBits(bufferHeight(), (2.0f * searchDistance) / scaleY);
        resizeBuffer(widthBits, heightBits);
    }

    private static int chooseAxisBits(int currentPixels, float requiredPixels) {
        int current = Integer.numberOfTrailingZeros(currentPixels) - 3;

        if (requiredPixels > currentPixels) {
            int bits = current;

            while (bits < Constants.MAX_SIZE_BITS && (8 << bits) < requiredPixels) {
                bits++;
            }

            return bits;
        }

        if (current > Constants.MIN_SIZE_BITS && requiredPixels * SHRINK_MARGIN <= (currentPixels >> 1)) {
            return current - 1;
        }

        return current;
    }

    /** The next size down must satisfy the requirement with this much to spare before we shrink to it. */
    private static final float SHRINK_MARGIN = 1.25f;

    /**
     * tests the tight bounds of what the section draws first. a section whose geometry is hidden
     * may still have unoccluded empty space, so a second test decides whether traversal continues.
     * must run before occlude(), or a section would occlude itself.
     */
    public SectionVisibility testSection(int originX, int originY, int originZ, int squaredChunkDist, int bounds) {
        if (!AbstractRasterizer.STATS) {
            return testSection0(originX, originY, originZ, squaredChunkDist, bounds);
        }

        long t0 = System.nanoTime();

        try {
            STAT_SECTIONS++;
            var result = testSection0(originX, originY, originZ, squaredChunkDist, bounds);

            if (squaredChunkDist <= NEAR_SQUARED_CHUNK_DIST) {
                STAT_NEAR++;
            } else if (bounds == PackedBox.FULL_BOX) {
                STAT_AIR_TESTS++;
                if (result == SectionVisibility.VISIBLE) STAT_AIR_VISIBLE++;
            }

            return result;
        } finally {
            STAT_TEST_NANOS += System.nanoTime() - t0;
        }
    }

    /** Draws the section's occluder boxes for the region prepared by the last {@link #testSection}. */
    public void occludeSection(int[] data) {
        if (!AbstractRasterizer.STATS) {
            occlude(data);
            return;
        }

        long t0 = System.nanoTime();
        STAT_OCCLUDED_SECTIONS++;
        occlude(data);
        STAT_OCCLUDE_NANOS += System.nanoTime() - t0;
    }

    private SectionVisibility testSection0(int originX, int originY, int originZ, int squaredChunkDist, int bounds) {
        prepareRegion(originX, originY, originZ,
                PackedBox.rangeFromSquareChunkDist(squaredChunkDist), squaredChunkDist);

        if (squaredChunkDist <= NEAR_SQUARED_CHUNK_DIST) {
            return SectionVisibility.VISIBLE;
        }

        if (isBoxCenterClear(bounds)) {
            if (AbstractRasterizer.STATS) STAT_CENTER_HIT++;
            return SectionVisibility.VISIBLE;
        }

        // tests are dilated by a pixel inside the rasterizer, so no world-space fuzz is needed
        if (isBoxVisible(bounds, 0)) {
            return SectionVisibility.VISIBLE;
        }

        if (squaredChunkDist < maxSquaredChunkDistance()) {
            this.backtrackCount++;
        }

        // only worth asking when the bounds were tighter than the section itself
        if (bounds != PackedBox.FULL_BOX && (isBoxCenterClear(PackedBox.FULL_BOX) || isBoxVisible(PackedBox.FULL_BOX, 0))) {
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
