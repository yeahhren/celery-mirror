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

    public void markOpaque(int x, int y, int z) {
        this.blocks.set(SectionVisibilityBuilder.getIndex(x & 15, y & 15, z & 15));
    }

    public int @Nullable [] build() {
        return boxesFrom(this.blocks);
    }

    static int @Nullable [] boxesFrom(BitSet blocks) {
        if (blocks.isEmpty()) {
            return null;
        }

        return OccluderBoxes.from(Arrays.copyOf(blocks.toLongArray(), BoxFinder.INTERIOR_CACHE_WORDS));
    }
}
