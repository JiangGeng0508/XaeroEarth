package com.zinzinc.xaeroearth.model;

import java.util.Collection;

/** Resolve both the map tooltip and the context menu against the same visible feature. */
public record MapPick(Entry entry, Point point) {
    public static MapPick at(Collection<Entry> entries, int x, int y, int z, double pixelsPerBlock) {
        double scale = Math.max(0.001, pixelsPerBlock);
        double pinRadius = 6 / scale, roadRadius = 3 / scale;
        MapPick best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Entry e : entries) {
            if (!e.panorama()) continue;
            Point p = e.first();
            double dx = (double) p.x() - x, dz = (double) p.z() - z;
            if (Math.abs(dx) > pinRadius || Math.abs(dz) > pinRadius) continue;
            double gap = dx * dx + dz * dz;
            if (prefer(gap, nearest, y, p.y(), e, best)) {
                nearest = gap;
                best = new MapPick(e, p);
            }
        }
        if (best != null) return best;

        for (Entry e : entries) {
            var points = e.points();
            for (int i = 1; i < points.size(); i++) {
                Point a = points.get(i - 1), b = points.get(i);
                if (x < Math.min(a.x(), b.x()) - roadRadius || x > Math.max(a.x(), b.x()) + roadRadius
                        || z < Math.min(a.z(), b.z()) - roadRadius || z > Math.max(a.z(), b.z()) + roadRadius) continue;
                double dx = b.x() - a.x(), dz = b.z() - a.z();
                double length = dx * dx + dz * dz;
                double t = length == 0 ? 0 : Math.clamp(((x - a.x()) * dx + (z - a.z()) * dz) / length, 0, 1);
                double px = a.x() + t * dx, pz = a.z() + t * dz;
                double gap = (px - x) * (px - x) + (pz - z) * (pz - z);
                int py = (int) Math.round(a.y() + t * (b.y() - a.y()));
                if (gap <= roadRadius * roadRadius && prefer(gap, nearest, y, py, e, best)) {
                    nearest = gap;
                    best = new MapPick(e, new Point((int) Math.round(px), py, (int) Math.round(pz)));
                }
            }
        }
        return best;
    }

    private static boolean prefer(double gap, double nearest, int y, int py, Entry entry, MapPick best) {
        if (best == null || gap != nearest) return gap < nearest;
        int vertical = Math.abs(py - y), previous = Math.abs(best.point.y() - y);
        return vertical == previous ? entry.created() > best.entry.created() : vertical < previous;
    }
}
