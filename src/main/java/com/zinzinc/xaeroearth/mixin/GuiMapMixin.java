package com.zinzinc.xaeroearth.mixin;

import com.zinzinc.xaeroearth.client.MapOverlay;
import java.util.ArrayList;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.map.gui.GuiMap;
import xaero.map.gui.IRightClickableElement;
import xaero.map.gui.dropdown.rightclick.RightClickOption;

@Mixin(value = GuiMap.class, remap = false)
abstract class GuiMapMixin {
    @Shadow private double cameraX;
    @Shadow private double cameraZ;
    @Shadow private double scale;
    @Shadow private ResourceKey<Level> mouseBlockDim;
    @Shadow private int mouseBlockPosX;
    @Shadow private int mouseBlockPosY;
    @Shadow private int mouseBlockPosZ;
    @Shadow private ResourceKey<Level> rightClickDim;
    @Shadow private int rightClickX;
    @Shadow private int rightClickY;
    @Shadow private int rightClickZ;

    // Draw before Xaero's buttons and dropdowns so all native controls stay usable.
    @Inject(method = "renderPreDropdown", at = @At("HEAD"))
    private void xaeroearth$render(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        MapOverlay.render(graphics, mouseBlockDim, cameraX, cameraZ, scale, mouseX, mouseY,
                mouseBlockPosX, mouseBlockPosY, mouseBlockPosZ);
    }

    @Inject(method = "getRightClickOptions", at = @At("RETURN"))
    private void xaeroearth$options(CallbackInfoReturnable<ArrayList<RightClickOption>> ci) {
        MapOverlay.options((IRightClickableElement) (Object) this, ci.getReturnValue(), rightClickDim,
                rightClickX, rightClickY, rightClickZ, scale);
    }
}
