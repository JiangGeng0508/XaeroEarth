package com.zinzinc.xaeroearth.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Xaero has already translated the GUI pose to the minimap's center. */
public record MinimapView(double ps, double pc, double zoom, int halfWidth, int halfHeight,
                          boolean circle, float scale) {
    public interface Provider {
        MinimapView xaeroearth$view();
    }

    MapProjection projection(double x, double z) {
        // Xaero uses (ps * dx - pc * dz, pc * dx + ps * dz). North-up is ps=1, pc=0.
        return new MapProjection(x, z, ps * zoom, pc * zoom, 0, 0, halfWidth, halfHeight, circle);
    }

    ScreenRectangle bounds(Matrix4f pose) {
        // Xaero's over-map pass is axis-aligned even on a rotating map. The frame adds
        // nine minimap UI units per edge, while the visible half extents are already scaled.
        float rx = (halfWidth + 9 * scale) * Math.abs(pose.m00());
        float ry = (halfHeight + 9 * scale) * Math.abs(pose.m11());
        int x = (int) Math.floor(pose.m30() - rx);
        int y = (int) Math.floor(pose.m31() - ry);
        return new ScreenRectangle(x, y, (int) Math.ceil(pose.m30() + rx) - x,
                (int) Math.ceil(pose.m31() + ry) - y);
    }

    private boolean visible(ClientAtlas atlas, ResourceKey<Level> dimension) {
        return dimension != null && atlas.dimension.equals(dimension.location()) && zoom > 0
                && halfWidth > 0 && halfHeight > 0;
    }

    public void render(GuiGraphics graphics, Vec3 center, ResourceKey<Level> dimension) {
        var atlas = ClientAtlas.current();
        if (atlas == null || halfWidth <= 0 || halfHeight <= 0) return;
        if (atlas.track != null || atlas.navigation != null) {
            NavigationHud.reserveMinimap(bounds(graphics.pose().last().pose()));
        }
        if (!visible(atlas, dimension)) return;
        // Both the center and the atlas are in this dimension's blocks, including in the Nether.
        var paths = new MapPaths(graphics, projection(center.x, center.z));
        paths.draw(atlas, null);
        paths.flush();
    }

    /** Draw only the chevron above radar icons and waypoints. Roads stay underneath. */
    public void renderDirection(GuiGraphics graphics, Vec3 center, ResourceKey<Level> dimension) {
        var atlas = ClientAtlas.current();
        if (atlas == null || !visible(atlas, dimension)) return;
        var nav = atlas.navigation;
        if (nav == null || nav.target() == null) return;
        var paths = new MapPaths(graphics, projection(center.x, center.z));
        paths.direction(nav.arrowOrigin(), nav.target(), scale);
        paths.flush();
    }
}
