package com.zinzinc.xaeroearth.mixin;

import com.zinzinc.xaeroearth.client.MapOverlay;
import java.util.ArrayList;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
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
    @Shadow private Button dimensionToggleButton;
    @Shadow public abstract <T extends GuiEventListener & Renderable & NarratableEntry> T addButton(T button);

    @Inject(method = "init()V", at = @At("TAIL"))
    private void xaeroearth$addAtlasButton(CallbackInfo ci) {
        addButton(MapOverlay.atlasButton((Screen) (Object) this, dimensionToggleButton));
    }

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
