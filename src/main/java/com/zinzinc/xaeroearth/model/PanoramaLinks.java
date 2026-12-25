package com.zinzinc.xaeroearth.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** Nearby views, sorted once when the catalog changes. Positions are in GUI pixels. */
public final class PanoramaLinks {
    public static final int LIMIT = 4;
    public static final int WIDTH = 54;
    public static final int HEIGHT = 18;
    public record Link(Entry entry, double distance, double bearing) {}
    public record Marker(Link link, int x, int y) {}
    private final Point origin;
    private final List<Link> links = new ArrayList<>();

    public PanoramaLinks(Entry current, Collection<Entry> entries) {
        origin = current.first();
        for (Entry candidate : entries) {
            if (!candidate.panorama()) continue;
            double distance = origin.distance(candidate.first());
            if (distance > 128 || distance < 1) continue;
            links.add(new Link(candidate, distance, origin.bearing(candidate.first())));
        }
        links.sort(Comparator.comparingDouble(Link::distance)
                .thenComparing(Comparator.comparingLong((Link l) -> l.entry.created()).reversed()));
    }

    public Link ahead(float yaw) {
        Link best = null;
        double score = Double.POSITIVE_INFINITY;
        for (Link link : links) {
            double angle = Math.abs(Math.IEEEremainder(link.bearing - yaw, 360));
            if (angle > 65) continue;
            double cost = link.distance * (1 + angle / 30);
            if (cost < score) {
                score = cost;
                best = link;
            }
        }
        return best;
    }

    public List<Marker> visible(float yaw, float pitch, float fov, int width, int height) {
        var result = new ArrayList<Marker>(LIMIT);
        double sinYaw = Math.sin(Math.toRadians(yaw)), cosYaw = Math.cos(Math.toRadians(yaw));
        double sinPitch = Math.sin(Math.toRadians(pitch)), cosPitch = Math.cos(Math.toRadians(pitch));
        double focal = height / (2 * Math.tan(Math.toRadians(fov / 2)));
        // Match the cube renderer's west/down/south axes. Place the arrow below eye level.
        for (Link link : links) {
            Point dest = link.entry.first();
            double west = origin.x() - dest.x(), south = dest.z() - origin.z();
            double down = origin.y() - dest.y() + Math.min(1.5, link.distance * 0.25);
            double right = west * cosYaw - south * sinYaw;
            double forward = west * sinYaw + south * cosYaw;
            double depth = forward * cosPitch + down * sinPitch;
            if (depth <= 0.01) continue;
            int x = (int) Math.round(width / 2.0 + focal * right / depth);
            int y = (int) Math.round(height / 2.0 + focal * (down * cosPitch - forward * sinPitch) / depth);
            if (x < WIDTH / 2 + 4 || x > width - WIDTH / 2 - 4 || y < 44 || y > height - 72) continue;
            boolean covered = false;
            for (Marker marker : result) {
                if (Math.abs(marker.x - x) < WIDTH + 4 && Math.abs(marker.y - y) < HEIGHT + 4) {
                    covered = true;
                    break;
                }
            }
            if (!covered) result.add(new Marker(link, x, y));
            if (result.size() == LIMIT) break;
        }
        return result;
    }
}
