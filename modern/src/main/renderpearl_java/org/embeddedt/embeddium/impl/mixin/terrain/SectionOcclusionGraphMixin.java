package org.embeddedt.embeddium.impl.mixin.terrain;

import net.minecraft.client.renderer.SectionOcclusionGraph;
import org.embeddedt.embeddium.impl.render.CeleritasWorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SectionOcclusionGraph.class)
public class SectionOcclusionGraphMixin {
    /**
     * Vanilla invalidates its graph whenever the visible terrain may have changed (e.g. on resize). This replaces
     * the old LevelRenderer.needsUpdate hook.
     */
    @Inject(method = "invalidate", at = @At("RETURN"))
    private void onTerrainUpdateScheduled(CallbackInfo ci) {
        var renderer = CeleritasWorldRenderer.instanceNullable();

        if (renderer != null) {
            renderer.scheduleTerrainUpdate();
        }
    }
}
