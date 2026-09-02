package org.embeddedt.embeddium.impl.render.chunk.occlusion;

import grondag.bitraster.Matrix4L;
import org.joml.Matrix4fc;

/** Bridges JOML matrices into bitraster's fixed-point ones. */
public final class RasterMatrices {
    private RasterMatrices() {
    }

    /**
     * {@link Matrix4L} indexes {@code a<row><col>} while JOML indexes {@code m<col><row>}, so this
     * transposes. Feeding it straight through instead still produces plausible-looking output.
     */
    public static void copy(Matrix4fc src, Matrix4L dst) {
        dst.set(
                src.m00(), src.m10(), src.m20(), src.m30(),
                src.m01(), src.m11(), src.m21(), src.m31(),
                src.m02(), src.m12(), src.m22(), src.m32(),
                src.m03(), src.m13(), src.m23(), src.m33());
    }
}
