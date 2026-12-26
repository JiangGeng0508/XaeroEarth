package com.zinzinc.xaeroearth.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Sampling is independent of tick rate. Long jumps must never make a road across a teleport. */
public final class Track {
    public enum Result { UNCHANGED, ADDED, FULL, JUMP }

    private final List<Point> points = new ArrayList<>();
    private final String name;
    private final RoadWidth roadWidth;
    private double length;

    public Track(String name, Point start) {
        this(name, start, RoadWidth.STANDARD);
    }

    public Track(String name, Point start, RoadWidth roadWidth) {
        this.name = Entry.clean(name);
        this.roadWidth = java.util.Objects.requireNonNull(roadWidth);
        points.add(start);
    }

    public Result sample(Point current, boolean finish) {
        Point previous = points.getLast();
        if (current.equals(previous)) return Result.UNCHANGED;
        if (points.size() >= Entry.MAX_POINTS) return Result.FULL;
        double distance = previous.distance(current);
        if (distance > 16) return Result.JUMP;
        if (!finish && distance < 2) return Result.UNCHANGED;
        // Fast vehicles and occasional delayed ticks can cross an entire junction in one sample.
        int steps = (int) Math.ceil(distance / 2.5);
        if (points.size() + steps > Entry.MAX_POINTS) return Result.FULL;
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            Point point = i == steps ? current : new Point(
                    (int) Math.round(previous.x() + (current.x() - previous.x()) * t),
                    (int) Math.round(previous.y() + (current.y() - previous.y()) * t),
                    (int) Math.round(previous.z() + (current.z() - previous.z()) * t));
            length += points.getLast().distance(point);
            points.add(point);
        }
        return Result.ADDED;
    }

    public List<Point> points() {
        return Collections.unmodifiableList(points);
    }

    public double length() {
        return length;
    }

    public String name() {
        return name;
    }

    public RoadWidth roadWidth() {
        return roadWidth;
    }
}
