package com.zinzinc.xaeroearth.model;

import java.util.ArrayList;
import java.util.List;

/** Expand a polyline into the same closely spaced road samples used for recorded tracks. */
public final class DrawnRoad {
    public static final int MAX_VERTICES = 1024;

    private DrawnRoad() {}

    public static int steps(Point a, Point b) {
        return (int) Math.ceil(a.distance(b) / 2);
    }

    public static List<Point> sample(List<Point> vertices) {
        if (vertices.size() < 2 || vertices.size() > MAX_VERTICES) return List.of();
        var points = new ArrayList<Point>();
        points.add(vertices.getFirst());
        for (int i = 1; i < vertices.size(); i++) {
            Point a = vertices.get(i - 1), b = vertices.get(i);
            int steps = steps(a, b);
            if (a.horizontalSquared(b) == 0 || points.size() + steps > Entry.MAX_POINTS) return List.of();
            for (int j = 1; j <= steps; j++) {
                double t = (double) j / steps;
                points.add(new Point((int) Math.round(a.x() + t * (b.x() - a.x())),
                        (int) Math.round(a.y() + t * (b.y() - a.y())),
                        (int) Math.round(a.z() + t * (b.z() - a.z()))));
            }
        }
        return List.copyOf(points);
    }
}
