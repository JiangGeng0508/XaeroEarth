package com.zinzinc.xaeroearth.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.zinzinc.xaeroearth.model.Photos;
import java.awt.image.BufferedImage;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Render six square, 90-degree views in one frame, with no GUI, hand or files in screenshots/. */
final class Capture {
    private Capture() {}

    static BufferedImage take(Minecraft mc) {
        int side = Photos.SIDE;
        var window = mc.getWindow();
        var renderer = mc.gameRenderer;
        var player = mc.player;
        int width = window.getWidth(), height = window.getHeight();
        float yaw = player.getYRot(), pitch = player.getXRot(), oldYaw = player.yRotO, oldPitch = player.xRotO;
        CameraType camera = mc.options.getCameraType();
        boolean bob = mc.options.bobView().get();
        var hit = mc.hitResult;
        var entity = mc.crosshairPickEntity;
        var atlas = new BufferedImage(Photos.WIDTH, Photos.HEIGHT, BufferedImage.TYPE_INT_RGB);
        var target = new TextureTarget(side, side, true, Minecraft.ON_OSX);
        try {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.bobView().set(false);
            renderer.setRenderBlockOutline(false);
            renderer.setPanoramicMode(true);
            mc.levelRenderer.graphicsChanged();
            window.setWidth(side);
            window.setHeight(side);
            for (int face = 0; face < 6; face++) {
                player.setYRot(face < 4 ? 90f * face : 0f);
                player.setXRot(face == 4 ? -90f : face == 5 ? 90f : 0f);
                player.yRotO = player.getYRot();
                player.xRotO = player.getXRot();
                target.bindWrite(true);
                renderer.renderLevel(DeltaTracker.ONE);
                try (NativeImage image = Screenshot.takeScreenshot(target)) {
                    int[] pixels = image.getPixelsRGBA();
                    for (int i = 0; i < pixels.length; i++) pixels[i] = swapRedBlue(pixels[i]);
                    atlas.setRGB(face % 3 * side, face / 3 * side, side, side, pixels, 0, side);
                }
            }
            return atlas;
        } finally {
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.yRotO = oldYaw;
            player.xRotO = oldPitch;
            mc.options.setCameraType(camera);
            mc.options.bobView().set(bob);
            mc.hitResult = hit;
            mc.crosshairPickEntity = entity;
            renderer.setRenderBlockOutline(true);
            renderer.setPanoramicMode(false);
            window.setWidth(width);
            window.setHeight(height);
            target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
            mc.levelRenderer.graphicsChanged();
            renderer.getMainCamera().setup(mc.level, player, !camera.isFirstPerson(), camera.isMirrored(), 1);
        }
    }

    static int swapRedBlue(int pixel) {
        return (pixel & 0xff00ff00) | ((pixel & 255) << 16) | ((pixel >>> 16) & 255);
    }
}
