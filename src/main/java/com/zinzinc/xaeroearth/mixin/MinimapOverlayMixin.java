package com.zinzinc.xaeroearth.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.zinzinc.xaeroearth.client.MinimapView;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only the over-map render pass implements Provider. */
@Pseudo
@Mixin(targets = "xaero.hud.minimap.element.render.MinimapElementRendererHandler", remap = false)
abstract class MinimapOverlayMixin {
    @Unique private static final String XAEROEARTH_RENDER =
            "render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/phys/Vec3;F"
            + "Lcom/mojang/blaze3d/pipeline/RenderTarget;DLnet/minecraft/resources/ResourceKey;)V";

    @Inject(method = XAEROEARTH_RENDER, at = @At("HEAD"), require = 0)
    private void xaeroearth$draw(GuiGraphics graphics, Vec3 renderPos, float partialTicks, RenderTarget framebuffer,
                                 double dimensionScale, ResourceKey<Level> dimension, CallbackInfo ci) {
        if (this instanceof MinimapView.Provider provider) {
            var view = provider.xaeroearth$view();
            if (view != null) view.render(graphics, renderPos, dimension);
        }
    }

    @Inject(method = XAEROEARTH_RENDER, at = @At("TAIL"), require = 0)
    private void xaeroearth$direction(GuiGraphics graphics, Vec3 renderPos, float partialTicks, RenderTarget framebuffer,
                                      double dimensionScale, ResourceKey<Level> dimension, CallbackInfo ci) {
        if (this instanceof MinimapView.Provider provider) {
            var view = provider.xaeroearth$view();
            if (view != null) view.renderDirection(graphics, renderPos, dimension);
        }
    }
}
