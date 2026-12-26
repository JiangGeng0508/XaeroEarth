package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Navigation;
import com.zinzinc.xaeroearth.model.Point;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Walk just the visible prefix of the route, in order from the player to the destination. */
final class WorldPath {
    static final double RANGE = 48;
    private static final double ARROW_SPACING = 4;
    private static final double DASH_SPACING = 2;
    // The blend moves a right-angle corner by 3/16 of its reach on each axis, at most half a block.
    private static final double MAX_REACH = 8.0 / 3;

    interface Sink {
        void line(Vec3 start, Vec3 end, Vec3 startDirection, Vec3 endDirection);
        void arrow(Vec3 center, Vec3 direction);
    }

    private final Sink sink;
    private double budget = RANGE;
    private double nextArrow;
    private Vec3 joinFrom;

    private WorldPath(Sink sink) { this.sink = sink; }

    private static Vec3 center(Point point) {
        return new Vec3(point.x() + 0.5, point.y(), point.z() + 0.5);
    }

    static void draw(Navigation nav, Vec3 player, Sink sink) {
        var path = new WorldPath(sink);
        if (nav.instruction() == Navigation.Instruction.EXIT) {
            path.connector(player, center(nav.destination()));
            return;
        }
        var ahead = nav.roadAhead();
        if (ahead.isEmpty()) return;
        if (nav.instruction() == Navigation.Instruction.JOIN) path.joinFrom = player;
        if (ahead.size() > 1) path.road(nav, player, ahead);
        if (path.budget > 0) {
            Vec3 end = center(ahead.getLast());
            path.joinAt(end);
            path.connector(end, center(nav.destination()));
        }
    }

    private void road(Navigation nav, Vec3 player, List<Point> ahead) {
        Vec3 start = center(ahead.getFirst());
        Point previous = nav.previousRoadPoint();
        Edge edge = new Edge(start, center(ahead.get(1)));
        Bend entry = previous == null ? Bend.NONE : Bend.between(new Edge(center(previous), start), edge);
        // Build each bend from complete edges, then clip. Passing a sample must not move the curve.
        Vec3 delta = edge.end.subtract(start);
        Vec3 offset = player.subtract(start);
        double fraction = delta.horizontalDistanceSqr() == 0 ? offset.y / delta.y
                : (offset.x * delta.x + offset.z * delta.z) / delta.horizontalDistanceSqr();
        double progress = Math.clamp(fraction, 0, 1) * edge.length;
        nextArrow = (nav.roadDistanceFromSample() - progress + 1) % ARROW_SPACING;

        for (int i = 2; i < ahead.size() && budget > 0; i++) {
            Edge next = new Edge(edge.end, center(ahead.get(i)));
            Bend exit = Bend.between(edge, next);
            span(new Span(edge, entry, exit), progress);
            edge = next;
            entry = exit;
            progress = 0;
        }
        if (budget > 0) span(new Span(edge, entry, Bend.NONE), progress);
    }

    private record Edge(Vec3 start, Vec3 end, double length, Vec3 direction) {
        Edge(Vec3 start, Vec3 end) {
            this(start, end, start.distanceTo(end), end.subtract(start).normalize());
        }
    }

    private record Bend(Vec3 change, double reach, int steps) {
        static final Bend NONE = new Bend(Vec3.ZERO, 0, 0);

        static Bend between(Edge in, Edge out) {
            if (in.direction.horizontalDistanceSqr() == 0 || out.direction.horizontalDistanceSqr() == 0) return NONE;
            double dot = in.direction.dot(out.direction);
            if (dot > 0.99999 || dot < -0.85) return NONE;
            double reach = Math.min(MAX_REACH, Math.min(in.length, out.length));
            // Turning speed at the vertex is proportional to tan(half the angle).
            int steps = (int) Math.ceil(16 * Math.sqrt((1 - dot) / (1 + dot)));
            return new Bend(out.direction.subtract(in.direction), reach, steps);
        }

        // Each side supplies half of a smoothstep change of heading. The integrated
        // displacement has zero curvature at the straight end and no kink at the vertex.
        double blend(double distance) {
            return distance >= reach ? 0 : (1 - distance / reach) * 0.5;
        }

        double displacement(double t) { return reach * t * t * t * (2 - t); }
        double weight(double t) { return t * t * (3 - 2 * t); }
    }

    private record Span(Edge edge, Bend entry, Bend exit) {
        // Neighbouring transitions can share a short edge. Their weights never exceed
        // one in total, so the tangent stays between the recorded directions.
        Vec3 point(double distance) {
            Vec3 point = edge.start.lerp(edge.end, distance / edge.length);
            double a = entry.blend(distance), b = exit.blend(edge.length - distance);
            if (a > 0) point = point.add(entry.change.scale(entry.displacement(a)));
            if (b > 0) point = point.add(exit.change.scale(exit.displacement(b)));
            return point;
        }

        Vec3 direction(double distance) {
            double a = entry.blend(distance), b = exit.blend(edge.length - distance);
            if (a == 0 && b == 0) return edge.direction;
            return edge.direction.subtract(entry.change.scale(entry.weight(a)))
                    .add(exit.change.scale(exit.weight(b))).normalize();
        }

        // Merge the two bends' sample positions in road order. Each retains its own
        // resolution even on overlapping bends, while a long straight needs just one strip.
        void draw(Sink sink, double from, double until) {
            Vec3 point = point(from), tangent = direction(from);
            int i = 1, j = exit.steps;
            while (from < until) {
                double left = i <= entry.steps ? entry.reach * i / entry.steps : until;
                double right = j > 0 ? edge.length - exit.reach * j / exit.steps : until;
                double d = Math.min(until, Math.min(left, right));
                if (d == left) i++;
                if (d == right) j--;
                if (d <= from) continue;
                Vec3 next = point(d), nextTangent = direction(d);
                if (point.distanceToSqr(next) > 1e-14) sink.line(point, next, tangent, nextTangent);
                from = d;
                point = next;
                tangent = nextTangent;
            }
        }
    }

    private void span(Span span, double from) {
        double length = span.edge.length;
        if (length - from < 1e-7) return;
        if (joinFrom != null) joinAt(span.point(from));
        if (budget <= 0) return;
        // Budget and arrow spacing follow the recorded distances, even on rounded bends.
        double visible = Math.min(length - from, budget);
        budget -= visible;
        span.draw(sink, from, Math.min(length, from + visible));
        while (nextArrow < visible) {
            double d = from + nextArrow;
            sink.arrow(span.point(d), span.direction(d));
            nextArrow += ARROW_SPACING;
        }
        nextArrow -= visible;
    }

    private void joinAt(Vec3 point) {
        if (joinFrom == null) return;
        connector(joinFrom, point);
        joinFrom = null;
    }

    private void connector(Vec3 start, Vec3 end) {
        double length = start.distanceTo(end);
        if (length == 0 || budget <= 0) return;
        Vec3 direction = end.subtract(start).scale(1 / length);
        double visible = Math.min(length, budget);
        budget -= visible;
        for (double tip = length % DASH_SPACING; tip < visible + 1; tip += DASH_SPACING) {
            if (tip > 0) sink.line(start.add(direction.scale(Math.max(0, tip - 1))),
                    start.add(direction.scale(Math.min(visible, tip))), direction, direction);
        }
        for (double d = (length + 1) % ARROW_SPACING; d < visible; d += ARROW_SPACING) {
            sink.arrow(start.add(direction.scale(d)), direction);
        }
    }
}
