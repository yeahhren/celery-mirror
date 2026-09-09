package org.embeddedt.embeddium.impl.render.chunk.sorting;

public record QuadSet(int count, float[] centers, float[] bounds, float[] normals, float[] dots, byte[] facings) {
    static final float EPSILON = 1e-4f;

    public QuadSet {
        if (count < 0) {
            throw new IllegalArgumentException("count must be non-negative");
        }

        if (centers.length != count * 3) {
            throw new IllegalArgumentException("centers length must be count * 3");
        }

        if (bounds.length != count * 6) {
            throw new IllegalArgumentException("bounds length must be count * 6");
        }

        if (normals.length != count * 3) {
            throw new IllegalArgumentException("normals length must be count * 3");
        }

        if (dots.length != count) {
            throw new IllegalArgumentException("dots length must be count");
        }

        if (facings.length != count) {
            throw new IllegalArgumentException("facings length must be count");
        }
    }

    /**
     * The smallest projection of the quad's bounds onto {@code (nx, ny, nz)}. The nearest corner is the one that is
     * lowest along each axis the direction points up, and highest along each axis it points down, so no corner
     * enumeration is needed.
     */
    public float minDot(int quad, float nx, float ny, float nz) {
        int boundOffset = quad * 6;

        return nx * (nx >= 0 ? bounds[boundOffset + 0] : bounds[boundOffset + 3])
                + ny * (ny >= 0 ? bounds[boundOffset + 1] : bounds[boundOffset + 4])
                + nz * (nz >= 0 ? bounds[boundOffset + 2] : bounds[boundOffset + 5]);
    }

    /**
     * The largest projection of the quad's bounds onto {@code (nx, ny, nz)}: {@link #minDot} with the corner choices
     * reversed.
     */
    public float maxDot(int quad, float nx, float ny, float nz) {
        int boundOffset = quad * 6;

        return nx * (nx >= 0 ? bounds[boundOffset + 3] : bounds[boundOffset + 0])
                + ny * (ny >= 0 ? bounds[boundOffset + 4] : bounds[boundOffset + 1])
                + nz * (nz >= 0 ? bounds[boundOffset + 5] : bounds[boundOffset + 2]);
    }

    public boolean isCoplanar(int a, int b) {
        int ao = a * 3, bo = b * 3;
        float normalDot = normals[ao] * normals[bo] + normals[ao + 1] * normals[bo + 1] + normals[ao + 2] * normals[bo + 2];

        if (Math.abs(Math.abs(normalDot) - 1.0f) > EPSILON) {
            return false;
        }

        float offsetB = normalDot < 0 ? -dots[b] : dots[b];
        return Math.abs(dots[a] - offsetB) < EPSILON;
    }
}
