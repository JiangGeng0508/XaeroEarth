package com.zinzinc.xaeroearth.model;

/** Coordinates of a block at the player's feet, always in the current dimension. */
public record Point(int x, int y, int z) {
    public Point {
        if (Math.abs((long) x) > 30_000_000 || Math.abs((long) z) > 30_000_000 || y < -4096 || y > 4096) {
            throw new IllegalArgumentException("Position outside the world");
        }
    }

    public double horizontalSquared(Point other) {
        double dx = x - other.x, dz = z - other.z;
        return dx * dx + dz * dz;
    }

    public double squared(Point other) {
        double dy = y - other.y;
        return horizontalSquared(other) + dy * dy;
    }

    public double distance(Point other) {
        return Math.sqrt(squared(other));
    }

    public double bearing(Point other) {
        return Math.toDegrees(Math.atan2((double) x - other.x, (double) other.z - z));
    }

    public String coords() {
        return x + ", " + y + ", " + z;
    }
}
