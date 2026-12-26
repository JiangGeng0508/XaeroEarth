package com.zinzinc.xaeroearth.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Depth-tested route ribbon and direction chevrons, local to the navigating client. */
public final class WorldPathRenderer implements WorldPath.Sink {
    private static final double HEIGHT = 0.58; // Clear half slabs and the edges of steps.
    private static final int OUTLINE = 0xb0102439;
    private static final int CYAN = 0xe63ae4ff;
    private final VertexConsumer buffer;
    private final Matrix4f view;
    private final Vec3 camera;

    private WorldPathRenderer(VertexConsumer buffer, RenderLevelStageEvent event) {
        this.buffer = buffer;
        view = event.getPoseStack().last().pose();
        camera = event.getCamera().getPosition();
    }

    public static void render(RenderLevelStageEvent event) {
        // The particle pass still has the camera transform and terrain depth, including in Fabulous.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var atlas = ClientAtlas.current();
        if (atlas == null || atlas.navigation == null || !atlas.isCurrent()) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.options.hideGui || mc.gameRenderer.isPanoramicMode()
                || !ClientSettings.current().worldPath()) return;

        var buffers = mc.renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        var player = mc.player.getPosition(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        WorldPath.draw(atlas.navigation, player, new WorldPathRenderer(buffers.getBuffer(type), event));
        buffers.endBatch(type);
    }

    @Override public void line(Vec3 start, Vec3 end, Vec3 startDirection, Vec3 endDirection) {
        // Adjacent quads share the same cross-section throughout a bend, including its outline.
        Vec3 from = side(startDirection);
        Vec3 to = side(endDirection);
        if (from.lengthSqr() == 0 && to.lengthSqr() == 0) {
            // A vertical ladder needs faces visible from both horizontal axes.
            Vec3 x = new Vec3(0.08, 0, 0), z = new Vec3(0, 0, 0.08);
            strip(start, end, x, x, 0, CYAN);
            strip(start, end, z, z, 0, CYAN);
            return;
        }
        strip(start, end, from.scale(0.12), to.scale(0.12), 0, OUTLINE);
        strip(start, end, from.scale(0.075), to.scale(0.075), 0.012, CYAN);
    }

    private static Vec3 side(Vec3 direction) {
        return new Vec3(-direction.z, 0, direction.x).normalize();
    }

    private void strip(Vec3 start, Vec3 end, Vec3 from, Vec3 to, double lift, int color) {
        vertex(start.add(from), lift, color);
        vertex(end.add(to), lift, color);
        vertex(end.subtract(to), lift, color);
        vertex(start.subtract(from), lift, color);
    }

    @Override public void arrow(Vec3 center, Vec3 direction) {
        Vec3 side = side(direction);
        if (side.lengthSqr() == 0) return;
        // Fade the entire chevron together so it doesn't fill the view as we step over it.
        double distance = camera.distanceTo(center.add(0, HEIGHT, 0));
        double opacity = Math.clamp((distance - 1.1) / 1.6, 0, 1);
        if (opacity == 0) return;
        chevron(center, direction, side, 0.48, 0.05, 0.025, fade(OUTLINE, opacity));
        chevron(center, direction, side, 0.41, 0.13, 0.04, fade(0xffffffff, opacity));
    }

    private void chevron(Vec3 center, Vec3 dir, Vec3 side, double size, double inset, double lift, int color) {
        Vec3 tip = center.add(dir.scale(size));
        Vec3 notch = center.add(dir.scale(inset));
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 wing = center.add(side.scale(sign * size));
            vertex(tip, lift, color);
            vertex(wing.subtract(dir.scale(inset)), lift, color);
            vertex(wing.subtract(dir.scale(size)), lift, color);
            vertex(notch, lift, color);
        }
    }

    private void vertex(Vec3 point, double lift, int color) {
        // Subtract in double precision before submitting camera-relative vertices near the world border.
        double x = point.x - camera.x, y = point.y + HEIGHT + lift - camera.y, z = point.z - camera.z;
        double opacity = Math.clamp((WorldPath.RANGE - Math.sqrt(x * x + y * y + z * z)) / 10, 0, 1);
        buffer.addVertex(view, (float) x, (float) y, (float) z).setColor(fade(color, opacity));
    }

    private static int fade(int color, double opacity) {
        int alpha = (int) ((color >>> 24) * opacity);
        return (alpha << 24) | (color & 0xffffff);
    }
}
