package com.zinzinc.xaeroearth.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.zinzinc.xaeroearth.model.Photos;
import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/** The six inward-facing quads share a single GPU texture. The viewer looks south at yaw zero. */
final class PanoramaTexture implements AutoCloseable {
    // Top left, bottom left, bottom right, top right. Local +Y is down and +Z points south.
    private static final int[][] FACES = {
            {-1,-1, 1,  -1, 1, 1,   1, 1, 1,   1,-1, 1},
            { 1,-1, 1,   1, 1, 1,   1, 1,-1,   1,-1,-1},
            { 1,-1,-1,   1, 1,-1,  -1, 1,-1,  -1,-1,-1},
            {-1,-1,-1,  -1, 1,-1,  -1, 1, 1,  -1,-1, 1},
            {-1,-1,-1,  -1,-1, 1,   1,-1, 1,   1,-1,-1},
            {-1, 1, 1,  -1, 1,-1,   1, 1,-1,   1, 1, 1}
    };
    private final ResourceLocation texture;
    private final DynamicTexture dynamic;
    private boolean filter;

    PanoramaTexture(BufferedImage image) {
        var pixels = new NativeImage(Photos.WIDTH, Photos.HEIGHT, false);
        for (int y = 0; y < Photos.HEIGHT; y++) {
            for (int x = 0; x < Photos.WIDTH; x++) {
                pixels.setPixelRGBA(x, y, Capture.swapRedBlue(image.getRGB(x, y)));
            }
        }
        dynamic = new DynamicTexture(pixels);
        filter = ClientSettings.current().panoramaFilter();
        dynamic.setFilter(filter, false);
        texture = Minecraft.getInstance().getTextureManager().register("xaeroearth/view", dynamic);
    }

    void draw(float yaw, float pitch, float fov) {
        boolean requestedFilter = ClientSettings.current().panoramaFilter();
        if (requestedFilter != filter) {
            filter = requestedFilter;
            dynamic.setFilter(filter, false);
        }
        var window = Minecraft.getInstance().getWindow();
        var projection = new Matrix4f().setPerspective((float) Math.toRadians(fov),
                (float) window.getWidth() / window.getHeight(), 0.05f, 5f);
        RenderSystem.backupProjectionMatrix();
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        try {
            RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
            stack.rotationX((float) Math.toRadians(180 + pitch)).rotateY((float) Math.toRadians(-yaw));
            RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, texture);
            var mesh = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (int face = 0; face < FACES.length; face++) {
                int[] positions = FACES[face];
                for (int corner = 0; corner < 4; corner++) {
                    int i = corner * 3;
                    float u = (face % 3 * Photos.SIDE + (corner < 2 ? 0.5f : Photos.SIDE - 0.5f)) / Photos.WIDTH;
                    float v = (face / 3 * Photos.SIDE + (corner == 0 || corner == 3 ? 0.5f : Photos.SIDE - 0.5f)) / Photos.HEIGHT;
                    mesh.addVertex(positions[i], positions[i + 1], positions[i + 2]).setUv(u, v);
                }
            }
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        } finally {
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
        }
    }

    @Override public void close() {
        Minecraft.getInstance().getTextureManager().release(texture);
    }
}
