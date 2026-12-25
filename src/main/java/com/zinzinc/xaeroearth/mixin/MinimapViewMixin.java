package com.zinzinc.xaeroearth.mixin;

import com.zinzinc.xaeroearth.client.MinimapView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only the over-map pass has the final zoom, rotation and visible bounds. */
@Pseudo
@Mixin(targets = "xaero.hud.minimap.element.render.over.MinimapElementOverMapRendererHandler", remap = false)
abstract class MinimapViewMixin implements MinimapView.Provider {
    @Unique private MinimapView xaeroearth$view;

    @Inject(method = "prepareRender(DDDIIIIZF)V", at = @At("TAIL"), require = 0)
    private void xaeroearth$prepare(double ps, double pc, double zoom, int specW, int specH,
                                    int halfViewW, int halfViewH, boolean circle, float scale, CallbackInfo ci) {
        xaeroearth$view = new MinimapView(ps, pc, zoom, halfViewW, halfViewH, circle, scale);
    }

    @Override public MinimapView xaeroearth$view() { return xaeroearth$view; }
}
