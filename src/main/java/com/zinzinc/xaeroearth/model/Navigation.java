package com.zinzinc.xaeroearth.model;

import java.util.List;

/** Route progress, independent of the map screen and HUD. */
public final class Navigation {
    public enum Instruction { JOIN, STRAIGHT, LEFT, RIGHT, EXIT, ARRIVED, DISCONNECTED }

    // Horizontal tolerance only. Keep the smaller height check to distinguish stacked roads.
    private static final double JOIN_RADIUS = 8;
    private static final double FOLLOW_RADIUS = 10;
    private static final double HEIGHT_TOLERANCE = 3;
    private static final double ARRIVAL_RADIUS = 2.5;
    private static final double END_MARGIN = 3;
    private static final double ARROW_LOOKAHEAD = 10;
    private static final double TURN_ANGLE = 48;

    private final Point destination;
    private final String name;
    private final RoadGraph graph;
    private List<Point> path;
    private List<String> streets;
    private String street = "";
    private double[] remaining;
    private int cursor;
    private Point lastPosition;
    private Point arrowOrigin;
    private Point target;
    private Instruction instruction;
    private double distance;
    private double turnIn;
    private Point turn;
    private Point roadStart;
    private boolean following;
    private double exitLimit;

    public Navigation(RoadGraph graph, Point start, Point destination, String name) {
        this.graph = graph;
        this.destination = destination;
        this.name = name;
        recalculate(start);
        update(start);
    }

    private void recalculate(Point start) {
        RoadGraph.Route route = graph.plan(start, destination);
        path = route.points();
        streets = route.streets();
        following = false;
        exitLimit = 0;
        cursor = 0;
        remaining = new double[path.size()];
        if (path.isEmpty()) return;
        remaining[path.size() - 1] = path.getLast().distance(destination);
        for (int i = path.size() - 2; i >= 0; i--) {
            remaining[i] = remaining[i + 1] + path.get(i).distance(path.get(i + 1));
        }
    }

    /** The nearest point on a route segment, with progress measured from its first sample. */
    private record Match(int index, double fraction, double horizontalSquared, double height) {
        double squared() { return horizontalSquared + height * height; }
        int nearestSample() { return fraction > 0.5 ? index + 1 : index; }
        boolean within(double radius) {
            return horizontalSquared <= radius * radius && Math.abs(height) <= HEIGHT_TOLERANCE;
        }
    }

    private Match project(Point player, int i) {
        Point a = path.get(i);
        if (i == path.size() - 1) return new Match(i, 0, player.horizontalSquared(a), player.y() - a.y());
        Point b = path.get(i + 1);
        double dx = b.x() - a.x(), dz = b.z() - a.z(), dy = b.y() - a.y();
        double x = player.x() - a.x(), z = player.z() - a.z(), y = player.y() - a.y();
        double lengthSquared = dx * dx + dz * dz;
        // Vertical segments can occur on stairs and ladders. The graph has no zero-length edges.
        double t = Math.clamp(lengthSquared == 0 ? y / dy : (x * dx + z * dz) / lengthSquared, 0, 1);
        if (t == 1) return new Match(i + 1, 0, player.horizontalSquared(b), player.y() - b.y());
        x -= t * dx;
        z -= t * dz;
        return new Match(i, t, x * x + z * z, y - t * dy);
    }

    private double remainingAt(Match match) {
        int i = match.index;
        if (match.fraction == 0) return remaining[i];
        return remaining[i] - match.fraction * (remaining[i] - remaining[i + 1]);
    }

    private double turnAngle(int i) {
        Point corner = path.get(i);
        Point before = path.get(Math.max(0, i - 2));
        Point after = path.get(Math.min(path.size() - 1, i + 2));
        if (before.horizontalSquared(corner) == 0 || corner.horizontalSquared(after) == 0) return 0;
        return Math.IEEEremainder(corner.bearing(after) - before.bearing(corner), 360);
    }

    private boolean movingOntoNextLeg(Point previous, Point player, int i) {
        if (previous.horizontalSquared(player) == 0) return false;
        double heading = previous.bearing(player);
        Point corner = path.get(i);
        double incoming = path.get(Math.max(0, i - 2)).bearing(corner);
        double outgoing = corner.bearing(path.get(Math.min(path.size() - 1, i + 2)));
        double difference = Math.abs(Math.IEEEremainder(heading - outgoing, 360));
        return difference < 90 && difference < Math.abs(Math.IEEEremainder(heading - incoming, 360));
    }

    private Match locate(Point player, Point previous) {
        Match best = project(player, cursor);
        // A sideways step near a hairpin must not jump to the parallel return road.
        double movement = previous == null ? 0 : player.distance(previous);
        double maxAdvance = movement * 1.5 + 4;
        double start = remainingAt(best);
        for (int i = cursor + 1; i < path.size() - 1 && (i < cursor + 8 || best.index == i); i++) {
            if (following && best.index != i) {
                if (start - remaining[i] > maxAdvance) break;
                // On the inside of a bend the outgoing road becomes closer several blocks early.
                // Stay on the approach until we pass the corner or actually turn onto that road.
                if (best.within(FOLLOW_RADIUS) && Math.abs(turnAngle(i)) >= TURN_ANGLE
                        && !movingOntoNextLeg(previous, player, i)) break;
            }
            Match candidate = project(player, i);
            if (candidate.squared() < best.squared()) best = candidate;
        }
        return best;
    }

    private Point pointOnRoad(Match match) {
        Point a = path.get(match.index);
        if (match.fraction == 0) return a;
        Point b = path.get(match.index + 1);
        return new Point((int) Math.round(a.x() + match.fraction * (b.x() - a.x())),
                (int) Math.round(a.y() + match.fraction * (b.y() - a.y())),
                (int) Math.round(a.z() + match.fraction * (b.z() - a.z())));
    }

    private boolean beforeStart(Point player) {
        if (cursor != 0 || path.size() < 2) return false;
        Point a = path.getFirst(), b = path.get(1);
        double dx = b.x() - a.x(), dz = b.z() - a.z();
        double along = (player.x() - a.x()) * dx + (player.z() - a.z()) * dz;
        return along < -3.5 * Math.hypot(dx, dz);
    }

    public void update(Point player) {
        if (player.equals(lastPosition)) return;
        Point previous = lastPosition;
        lastPosition = player;
        arrowOrigin = player;
        street = "";
        turnIn = 0;
        turn = null;
        if (path.isEmpty()) {
            instruction = Instruction.DISCONNECTED;
            target = null;
            return;
        }
        if (player.squared(destination) <= ARRIVAL_RADIUS * ARRIVAL_RADIUS) {
            instruction = Instruction.ARRIVED;
            distance = 0;
            target = destination;
            return;
        }
        if (exitLimit > 0 && player.distance(destination) <= exitLimit) {
            distance = player.distance(destination);
            return;
        }

        Match match = locate(player, previous);
        // Hysteresis avoids repeated route changes at the edge of the road. A distant start
        // keeps its access point until a different one actually becomes closer.
        boolean leftRoad = !match.within(FOLLOW_RADIUS);
        boolean returning = exitLimit > 0 && match.squared() > 36;
        if ((leftRoad || returning) && !graph.stillClosest(player, path.get(match.nearestSample()))) {
            recalculate(player);
            if (path.isEmpty()) {
                instruction = Instruction.DISCONNECTED;
                target = null;
                return;
            }
            match = locate(player, null);
        }

        exitLimit = 0;
        cursor = match.index;
        roadStart = pointOnRoad(match);
        double along = remainingAt(match);
        boolean nearby = match.within(following ? FOLLOW_RADIUS : JOIN_RADIUS) && !beforeStart(player);
        double finalLeg = remaining[path.size() - 1];
        // Pass the exit alongside the road. A single access point has no outgoing road
        // direction, so also check whether the player is already heading toward the goal.
        if (nearby && along - finalLeg <= END_MARGIN && (path.size() > 1
                || match.squared() <= END_MARGIN * END_MARGIN || player.distance(destination) <= finalLeg + END_MARGIN)) {
            following = false;
            instruction = Instruction.EXIT;
            target = destination;
            distance = player.distance(destination);
            exitLimit = Math.max(finalLeg, distance) + END_MARGIN;
            return;
        }

        following = nearby && cursor < path.size() - 1;
        street = cursor < streets.size() ? streets.get(cursor) : "";
        if (!following) {
            instruction = Instruction.JOIN;
            target = roadStart;
            distance = Math.sqrt(match.squared()) + along;
            return;
        }

        guide(player, along);
    }

    private void guide(Point player, double along) {
        distance = Math.max(along, player.distance(destination));
        instruction = Instruction.STRAIGHT;
        // Use two ordered road samples for the heading. Neither sideways steps nor rounding
        // the projected position to a block should steer the player back to the centerline.
        arrowOrigin = path.get(cursor);
        int look = cursor + 1;
        while (look < path.size() - 1 && along - remaining[look + 1] <= ARROW_LOOKAHEAD) look++;
        for (int i = cursor + 1; i < path.size() - 1; i++) {
            double ahead = along - remaining[i];
            if (ahead > 24) break;
            double angle = turnAngle(i);
            if (Math.abs(angle) >= TURN_ANGLE) {
                Point corner = path.get(i);
                instruction = angle > 0 ? Instruction.RIGHT : Instruction.LEFT;
                turn = corner;
                turnIn = Math.max(0, ahead);
                street = streets.get(i);
                if (ahead <= 1) {
                    // Switch to the outgoing leg at the same progress on either side of the road.
                    arrowOrigin = corner;
                    look = i + 1;
                } else {
                    look = Math.min(look, i);
                }
                break;
            }
        }
        // A ladder has no horizontal heading. Look past it, or guide to its base if it ends the road.
        while (look < path.size() - 1 && arrowOrigin.horizontalSquared(path.get(look)) == 0) look++;
        target = path.get(look);
        if (arrowOrigin.horizontalSquared(target) == 0) arrowOrigin = player;
    }

    public Point roadStart() { return roadStart; }
    public String name() { return name; }
    public String street() { return street; }
    public Point destination() { return destination; }
    /** Start of the arrow vector to target(), on the route while following it. */
    public Point arrowOrigin() { return arrowOrigin; }
    public Point target() { return target; }
    public Instruction instruction() { return instruction; }
    public int distance() { return (int) Math.ceil(distance); }
    public Point turn() { return turn; }
    public int turnIn() { return (int) Math.ceil(turnIn); }
    public List<Point> roadAhead() {
        return instruction == Instruction.EXIT || instruction == Instruction.ARRIVED
                ? List.of() : path.subList(cursor, path.size());
    }
}
