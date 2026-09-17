package org.embeddedt.embeddium.impl.blaze3d;

/**
 * Implemented on the renderpearl OpenGL backend objects that skip GL calls when they believe the
 * state they need is already bound. Celeritas issues raw GL calls in the middle of a vanilla render
 * pass, so those caches must be invalidated afterward.
 */
public interface CeleritasGlStateCache {
    void celeritas$invalidateCachedGlState();
}
