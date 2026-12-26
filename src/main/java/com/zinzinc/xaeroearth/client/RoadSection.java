package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.Point;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Cache bounds over immutable road samples so a minimap frame can skip distant sections. */
record RoadSection(List<Point> points, float stroke, int minX, int minZ, int maxX, int maxZ) {
    private static final int SEGMENTS = 64;

    static List<RoadSection> split(Collection<Entry> entries) {
        var sections = new ArrayList<RoadSection>();
        for (var entry : entries) {
            var points = entry.points();
            // Adjacent sections share one endpoint. Every segment belongs to exactly one section.
            for (int start = 0; start < points.size() - 1; start += SEGMENTS) {
                int end = Math.min(points.size(), start + SEGMENTS + 1);
                Point first = points.get(start);
                int minX = first.x(), maxX = first.x(), minZ = first.z(), maxZ = first.z();
                for (int i = start + 1; i < end; i++) {
                    Point p = points.get(i);
                    minX = Math.min(minX, p.x());
                    maxX = Math.max(maxX, p.x());
                    minZ = Math.min(minZ, p.z());
                    maxZ = Math.max(maxZ, p.z());
                }
                sections.add(new RoadSection(points.subList(start, end), entry.roadWidth().stroke(),
                        minX, minZ, maxX, maxZ));
            }
        }
        return List.copyOf(sections);
    }

    boolean intersects(double x, double z, double radius) {
        return minX + 0.5 <= x + radius && maxX + 0.5 >= x - radius
                && minZ + 0.5 <= z + radius && maxZ + 0.5 >= z - radius;
    }
}
