package org.embeddedt.embeddium.impl.render.chunk.occlusion;

import org.embeddedt.embeddium.impl.render.chunk.occlusion.geometry.BoxFinder;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.geometry.OccluderBoxes;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.BitSet;

// Separate from SectionVisibilityBuilder so a platform whose game already computes the visibility encoding
// can keep using that and supply opacity here instead of paying for a second flood fill it doesn't need
public final class OccluderBoxBuilder {
    private final BitSet blocks = new BitSet(SectionVisibilityBuilder.TOTAL_BLOCKS);
    private final RenderableBounds bounds = new RenderableBounds();

    public void markOpaque(int x, int y, int z) {
        this.blocks.set(SectionVisibilityBuilder.getIndex(x & 15, y & 15, z & 15));
    }

    public void markRenderable(int x, int y, int z) {
        this.bounds.mark(x & 15, y & 15, z & 15);
    }

    public int @Nullable [] build() {
        return dataFrom(this.blocks, this.bounds);
    }

    public static int bounds(int[] data) {
        return data[0];
    }

    static int @Nullable [] dataFrom(BitSet blocks, RenderableBounds bounds) {
        if (blocks.isEmpty() && bounds.isEmpty()) {
            return null;
        }

        int[] boxes = blocks.isEmpty() ? null
                : OccluderBoxes.from(Arrays.copyOf(blocks.toLongArray(), BoxFinder.INTERIOR_CACHE_WORDS));

        int count = boxes == null ? 0 : boxes.length;
        int[] data = new int[count + 1];
        data[0] = bounds.packed();

        if (boxes != null) {
            System.arraycopy(boxes, 0, data, 1, count);
        }

        return data;
    }
}
