package org.embeddedt.embeddium.impl.render.chunk.sorting;

import org.embeddedt.embeddium.impl.util.sorting.MergeSort;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;

public final class TranslucentSorter {
    /**
     * How far along the shared normal the imaginary camera used by {@link #sortNormalRelative} sits. Any value
     * comfortably beyond the section is equivalent, since only the ordering of the projections matters.
     */
    private static final int FAKE_STATIC_CAMERA_OFFSET = 1000;

    private TranslucentSorter() {
    }

    /**
     * Orders quads by their distance to the camera, farthest first.
     */
    public static int[] sortByDistance(float[] centers, int quadCount, float camX, float camY, float camZ) {
        float[] distances = new float[quadCount];

        for (int quadIdx = 0; quadIdx < quadCount; quadIdx++) {
            int centerIdx = quadIdx * 3;

            float qX = centers[centerIdx + 0] - camX;
            float qY = centers[centerIdx + 1] - camY;
            float qZ = centers[centerIdx + 2] - camZ;

            distances[quadIdx] = qX * qX + qY * qY + qZ * qZ;
        }

        return MergeSort.mergeSort(distances);
    }

    /**
     * Orders quads that all share the normal {@code (nx, ny, nz)}, up to a sign given by {@code flipped}. Because
     * such quads only ever occlude each other along that normal, the resulting order is correct from any camera
     * position, and can be computed once during meshing.
     * <p>
     * Distance is measured by projecting onto the shared normal from a camera placed far along it. Quads facing the
     * camera are ordered back to front and are drawn before the quads facing away, which are ordered front to back.
     */
    public static int[] sortNormalRelative(float[] centers, int quadCount, float nx, float ny, float nz, BitSet flipped) {
        float camX = centers[0] + nx * FAKE_STATIC_CAMERA_OFFSET;
        float camY = centers[1] + ny * FAKE_STATIC_CAMERA_OFFSET;
        float camZ = centers[2] + nz * FAKE_STATIC_CAMERA_OFFSET;

        float[] distances = new float[quadCount];

        for (int quadIdx = 0; quadIdx < quadCount; quadIdx++) {
            int centerIdx = quadIdx * 3;

            float qX = centers[centerIdx + 0] - camX;
            float qY = centers[centerIdx + 1] - camY;
            float qZ = centers[centerIdx + 2] - camZ;

            distances[quadIdx] = (nx * qX + ny * qY + nz * qZ) * (flipped.get(quadIdx) ? 1 : -1);
        }

        return MergeSort.mergeSort(distances);
    }

    public static int @Nullable [] order(SortState state, float camX, float camY, float camZ) {
        if (state instanceof SortState.Static staticState) {
            return staticState.order();
        }

        if (state instanceof SortState.Dynamic dynamic) {
            return sortByDistance(dynamic.centers(), dynamic.quadCount(), camX, camY, camZ);
        }

        return null;
    }
}
