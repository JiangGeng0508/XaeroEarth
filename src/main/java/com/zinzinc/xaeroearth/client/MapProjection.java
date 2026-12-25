package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Point;

/** Projects block centers and clips line segments in the map's own pixel coordinates. */
record MapProjection(double cameraX, double cameraZ, double cosScale, double sinScale,
                     double centerX, double centerY, double halfWidth, double halfHeight, boolean circle) {
    double x(Point p) {
        return centerX + (p.x() + 0.5 - cameraX) * cosScale - (p.z() + 0.5 - cameraZ) * sinScale;
    }

    double y(Point p) {
        return centerY + (p.x() + 0.5 - cameraX) * sinScale + (p.z() + 0.5 - cameraZ) * cosScale;
    }

    double radiusInBlocks() {
        // The diagonal covers the corners of a square at every rotation.
        double radius = circle ? Math.min(halfWidth, halfHeight) : Math.hypot(halfWidth, halfHeight);
        return radius / Math.hypot(cosScale, sinScale);
    }

    record Segment(double x1, double y1, double x2, double y2) {}

    Segment clip(double x1, double y1, double x2, double y2, double width) {
        // Allow for the diagonal of a square line cap. Both endpoints may be outside a visible crossing.
        double inset = width * Math.sqrt(0.5);
        double w = halfWidth - inset, h = halfHeight - inset;
        if (w <= 0 || h <= 0 || Math.min(x1, x2) > centerX + w || Math.max(x1, x2) < centerX - w
                || Math.min(y1, y2) > centerY + h || Math.max(y1, y2) < centerY - h) return null;
        double dx = x2 - x1, dy = y2 - y1;
        if (dx == 0 && dy == 0) return null;
        double x = x1 - centerX, y = y1 - centerY;
        double start = 0, end = 1;
        if (circle) {
            double radius = Math.min(w, h);
            double lengthSquared = dx * dx + dy * dy;
            double cross = x * dy - y * dx;
            double discriminant = radius * radius * lengthSquared - cross * cross;
            if (discriminant <= 0) return null;
            double middle = -(x * dx + y * dy) / lengthSquared;
            double extent = Math.sqrt(discriminant) / lengthSquared;
            start = Math.max(start, middle - extent);
            end = Math.min(end, middle + extent);
        } else {
            if (dx != 0) {
                double a = (-w - x) / dx, b = (w - x) / dx;
                start = Math.max(start, Math.min(a, b));
                end = Math.min(end, Math.max(a, b));
            }
            if (dy != 0) {
                double a = (-h - y) / dy, b = (h - y) / dy;
                start = Math.max(start, Math.min(a, b));
                end = Math.min(end, Math.max(a, b));
            }
        }
        if (end <= start) return null;
        return new Segment(x1 + start * dx, y1 + start * dy, x1 + end * dx, y1 + end * dy);
    }
}
