package com.zinzinc.xaeroearth.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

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

    public void render(GuiGraphics graphics, Vec3 center, ResourceKey<Level> dimension) {
        var atlas = ClientAtlas.current();
        if (atlas == null || dimension == null || !atlas.dimension.equals(dimension.location())
                || zoom <= 0 || halfWidth <= 0 || halfHeight <= 0) return;
        // Both the center and the atlas are in this dimension's blocks, including in the Nether.
        var paths = new MapPaths(graphics, projection(center.x, center.z));
        paths.draw(atlas, null);
        if (atlas.navigation != null && atlas.navigation.target() != null) {
            paths.direction(atlas.position(), atlas.navigation.target(), scale);
        }
        paths.flush();
    }
}
