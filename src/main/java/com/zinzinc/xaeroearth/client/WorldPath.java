package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Navigation;
import com.zinzinc.xaeroearth.model.Point;
import net.minecraft.world.phys.Vec3;

/** Walk just the visible prefix of the route, in order from the player to the destination. */
final class WorldPath {
    static final double RANGE = 48;
    private static final double ARROW_SPACING = 4;
    private static final double DASH_SPACING = 2;

    interface Sink {
        void line(Vec3 start, Vec3 end);
        void arrow(Vec3 center, Vec3 direction);
    }

    private final Sink sink;
    private double budget = RANGE;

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
        Vec3 start = center(nav.roadStart());
        if (nav.instruction() == Navigation.Instruction.JOIN) path.connector(player, start);
        double remaining = nav.roadDistanceAhead();
        for (int i = 1; i < ahead.size() && path.budget > 0; i++) {
            Vec3 end = center(ahead.get(i));
            remaining -= path.segment(start, end, remaining, false);
            start = end;
        }
        if (path.budget > 0) path.connector(start, center(nav.destination()));
    }

    private void connector(Vec3 start, Vec3 end) {
        segment(start, end, start.distanceTo(end), true);
    }

    private double segment(Vec3 start, Vec3 end, double remaining, boolean dashed) {
        double length = start.distanceTo(end);
        if (length == 0) return 0;
        Vec3 direction = end.subtract(start).scale(1 / length);
        double visible = Math.min(length, budget);
        budget -= visible;
        // Measure from the far end so the marks stay put as the player advances or backs up.
        if (dashed) {
            for (double tip = remaining % DASH_SPACING; tip < visible + 1; tip += DASH_SPACING) {
                if (tip > 0) sink.line(start.add(direction.scale(Math.max(0, tip - 1))),
                        start.add(direction.scale(Math.min(visible, tip))));
            }
        } else {
            sink.line(start, visible == length ? end : start.add(direction.scale(visible)));
        }
        for (double d = (remaining + 1) % ARROW_SPACING; d < visible; d += ARROW_SPACING) {
            sink.arrow(start.add(direction.scale(d)), direction);
        }
        return length;
    }
}
