package com.zinzinc.xaeroearth.model;

import com.zinzinc.xaeroearth.model.Navigation.Instruction;
import java.util.List;

/** Pick stable instruction points once per route, for both map matching and guidance. */
final class RouteTurns {
    private static final double WINDOW = 4;
    private static final double MIN_ANGLE = 48;

    private RouteTurns() {}

    static Instruction[] detect(List<Point> path) {
        var turns = new Instruction[path.size()];
        int last = -1;
        double lastAngle = 0;
        for (int i = 1; i + 1 < path.size(); i++) {
            Point a = path.get(i - 1), b = path.get(i), c = path.get(i + 1);
            // A change several samples away must never move a corner onto a straight or vertical edge.
            double cross = (double) (b.x() - a.x()) * (c.z() - b.z())
                    - (double) (b.z() - a.z()) * (c.x() - b.x());
            if (cross == 0) continue;
            double angle = Math.IEEEremainder(heading(path, i, 1) - heading(path, i, -1), 360);
            if (Math.abs(angle) < MIN_ANGLE || cross * angle < 0) continue;
            Instruction turn = angle > 0 ? Instruction.RIGHT : Instruction.LEFT;
            double local = Math.abs(Math.IEEEremainder(b.bearing(c) - a.bearing(b), 360));
            // A short diagonal often splits a single turn into two smaller bends. Retain the
            // sharper vertex, but keep separate corners for a switchback or an S-shaped road.
            if (last == i - 1 && turns[last] == turn && a.horizontalSquared(b) <= WINDOW * WINDOW
                    && (local < MIN_ANGLE || lastAngle < MIN_ANGLE)) {
                if (local <= lastAngle) continue;
                turns[last] = null;
            }
            turns[i] = turn;
            last = i;
            lastAngle = local;
        }
        return turns;
    }

    /** Incoming and outgoing headings use the same physical span even on unevenly sampled roads. */
    private static double heading(List<Point> path, int i, int step) {
        double dx = 0, dz = 0, left = WINDOW;
        while (left > 0 && i + step >= 0 && i + step < path.size()) {
            Point a = path.get(i), b = path.get(i + step);
            double length = Math.sqrt(a.horizontalSquared(b));
            if (length == 0) break;
            double scale = Math.min(1, left / length) * step;
            dx += scale * (b.x() - a.x());
            dz += scale * (b.z() - a.z());
            left -= length;
            i += step;
        }
        return Math.toDegrees(Math.atan2(-dx, dz));
    }
}
