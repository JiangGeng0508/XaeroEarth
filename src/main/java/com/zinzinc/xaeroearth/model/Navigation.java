package com.zinzinc.xaeroearth.model;

import java.util.List;

/** Route progress, independent of the map screen and HUD. */
public final class Navigation {
    public enum Instruction { JOIN, STRAIGHT, LEFT, RIGHT, TURN_AROUND, EXIT, ARRIVED, DISCONNECTED }

    // Horizontal tolerance only. Keep the smaller height check to distinguish stacked roads.
    private static final double JOIN_RADIUS = 8;
    private static final double FOLLOW_RADIUS = 10;
    private static final double HEIGHT_TOLERANCE = 3;
    private static final double ARRIVAL_RADIUS = 2.5;
    private static final double END_MARGIN = 3;
    private static final double ARROW_LOOKAHEAD = 10;
    private static final double TURN_NOTICE = 24;
    private static final double START_MARGIN = 3.5;
    private static final double WRONG_WAY_DISTANCE = 5;
    private static final double RECOVERY_DISTANCE = 2;

    private final Point destination;
    private final String name;
    private final RoadGraph.Planner planner;
    private List<Point> path;
    private List<String> streets;
    private String street = "";
    private double[] remaining;
    private Instruction[] turns;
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
    private boolean wrongWay;
    private double directionAnchor;
    private double exitLimit;

    public Navigation(RoadGraph graph, Point start, Point destination, String name) {
        this.planner = graph.to(destination);
        this.destination = destination;
        this.name = name;
        setRoute(planner.from(start));
        update(start);
    }

    private void setRoute(RoadGraph.Route route) {
        path = route.points();
        streets = route.streets();
        following = false;
        exitLimit = 0;
        cursor = 0;
        remaining = new double[path.size()];
        turns = RouteTurns.detect(path);
        if (path.isEmpty()) {
            instruction = Instruction.DISCONNECTED;
            target = null;
            roadStart = null;
            distance = 0;
            return;
        }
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

    private boolean movingOntoNextLeg(Point previous, Point player, int i) {
        if (previous.horizontalSquared(player) == 0) return false;
        double heading = previous.bearing(player);
        Point corner = path.get(i);
        double incoming = path.get(i - 1).bearing(corner);
        double outgoing = corner.bearing(path.get(i + 1));
        double difference = Math.abs(Math.IEEEremainder(heading - outgoing, 360));
        return difference < 90 && difference < Math.abs(Math.IEEEremainder(heading - incoming, 360));
    }

    private Match backtrack(Point player, Point previous, Match best, double limit) {
        // Adjacent segments can run parallel for a long way. Bound the projected progress,
        // not just the sample index, so a step sideways cannot undo a whole hairpin.
        for (int i = cursor - 1; i >= 0 && remaining[i + 1] <= limit; i--) {
            Point a = path.get(i), b = path.get(i + 1);
            double forward = (double) (b.x() - a.x()) * (player.x() - previous.x())
                    + (double) (b.z() - a.z()) * (player.z() - previous.z());
            if (a.horizontalSquared(b) == 0) forward = (double) (b.y() - a.y()) * (player.y() - previous.y());
            if (forward >= 0) break;
            Match candidate = project(player, i);
            if (candidate.squared() >= best.squared() || remainingAt(candidate) > limit) break;
            best = candidate;
            if (best.fraction > 0) break;
        }
        return best;
    }

    private Match locate(Point player, Point previous) {
        Match best = project(player, cursor);
        double movement = previous == null ? 0 : player.distance(previous);
        double maxAdvance = movement * 1.5 + 4;
        double start = remainingAt(best);
        if (following) {
            best = backtrack(player, previous, best, start + maxAdvance);
            if (best.index < cursor) return best;
        }
        for (int i = cursor + 1; i < path.size() - 1 && (i < cursor + 8 || best.index == i); i++) {
            if (following && best.index != i) {
                if (start - remaining[i] > maxAdvance) break;
                // On the inside of a bend the outgoing road becomes closer several blocks early.
                // Stay on the approach until we pass the corner or actually turn onto that road.
                if (best.within(FOLLOW_RADIUS) && turns[i] != null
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

    private double behindStart(Point player, Match match) {
        if (match.index != 0 || match.fraction > 0 || path.size() < 2) return 0;
        Point a = path.getFirst(), b = path.get(1);
        double dx = b.x() - a.x(), dz = b.z() - a.z();
        double along = (player.x() - a.x()) * dx + (player.z() - a.z()) * dz;
        return along < 0 ? -along / Math.hypot(dx, dz) : 0;
    }

    private boolean extendsApproach(RoadGraph.Route replacement) {
        // The planner has one settled successor per node. Reaching the old start guarantees
        // that the entire remaining route is unchanged.
        int prefix = replacement.points().size() - path.size();
        return prefix > 0 && replacement.points().get(prefix).equals(path.getFirst());
    }

    /** Keep the current road within the follow radius unless we can extend it behind the player. */
    private Match matchRoute(Point player, Point previous) {
        Match match = locate(player, previous);
        if (previous == null) return match;
        boolean leftRoad = !match.within(FOLLOW_RADIUS);
        boolean returning = exitLimit > 0 && match.squared() > 36;
        boolean backingPastStart = following && behindStart(player, match) > 0;
        if (!leftRoad && !returning && !backingPastStart) return match;

        var replacement = planner.replan(player, path.get(match.nearestSample()));
        if (replacement.isEmpty()) return match;
        boolean extension = backingPastStart && extendsApproach(replacement.get());
        if (!extension && !leftRoad && !returning) return match;

        setRoute(replacement.get());
        if (path.isEmpty()) return null;
        match = locate(player, null);
        following = extension;
        return match;
    }

    private void updateDirection(double along) {
        // Allow a few steps of backtracking, then require forward progress to clear the warning.
        double change = wrongWay ? directionAnchor - along : along - directionAnchor;
        if (change <= 0) directionAnchor = along;
        else if (change >= (wrongWay ? RECOVERY_DISTANCE : WRONG_WAY_DISTANCE)) {
            wrongWay = !wrongWay;
            directionAnchor = along;
        }
    }

    public void update(Point player) {
        if (player.equals(lastPosition)) return;
        Point previous = lastPosition;
        lastPosition = player;
        arrowOrigin = player;
        street = "";
        turnIn = 0;
        Point previousTurn = turn;
        turn = null;
        if (path.isEmpty()) return;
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

        Match match = matchRoute(player, previous);
        if (match == null) return;

        exitLimit = 0;
        cursor = match.index;
        roadStart = pointOnRoad(match);
        double along = remainingAt(match);
        double behind = behindStart(player, match);
        boolean nearby = match.within(following ? FOLLOW_RADIUS : JOIN_RADIUS) && behind <= START_MARGIN;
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

        if (!following) {
            wrongWay = false;
            previousTurn = null;
            directionAnchor = along + behind;
        }
        following = nearby && cursor < path.size() - 1;
        street = cursor < streets.size() ? streets.get(cursor) : "";
        if (!following) {
            instruction = Instruction.JOIN;
            target = roadStart;
            distance = Math.sqrt(match.squared()) + along;
            return;
        }

        updateDirection(along + behind);
        guide(player, along + behind, previousTurn);
    }

    private void guide(Point player, double along, Point previousTurn) {
        distance = Math.max(along, player.distance(destination));
        instruction = wrongWay ? Instruction.TURN_AROUND : Instruction.STRAIGHT;
        // Use two ordered road samples for the heading. Neither sideways steps nor rounding
        // the projected position to a block should steer the player back to the centerline.
        arrowOrigin = path.get(cursor);
        int look = cursor + 1;
        while (look < path.size() - 1 && along - remaining[look + 1] <= ARROW_LOOKAHEAD) look++;
        for (int i = cursor + 1; i < path.size() - 1; i++) {
            double ahead = along - remaining[i];
            // Retain an announced turn through small steps back over the notice boundary.
            if (ahead > TURN_NOTICE + WRONG_WAY_DISTANCE) break;
            if (turns[i] != null) {
                if (ahead > TURN_NOTICE && !path.get(i).equals(previousTurn)) break;
                if (wrongWay) {
                    look = Math.min(look, i);
                    break;
                }
                Point corner = path.get(i);
                instruction = turns[i];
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

    /** The incoming edge still shapes the bend as we pass its center. */
    public Point previousRoadPoint() { return cursor > 0 ? path.get(cursor - 1) : null; }

    /** Length from the current sample, before clipping the first edge at the player. */
    public double roadDistanceFromSample() {
        if (cursor + 1 >= path.size() || instruction == Instruction.EXIT || instruction == Instruction.ARRIVED) return 0;
        return remaining[cursor] - remaining[path.size() - 1];
    }

    /** Length of the displayed road polyline, starting at the rounded, projected roadStart(). */
    public double roadDistanceAhead() {
        if (cursor + 1 >= path.size() || instruction == Instruction.EXIT || instruction == Instruction.ARRIVED) return 0;
        return roadStart.distance(path.get(cursor + 1)) + remaining[cursor + 1] - remaining[path.size() - 1];
    }

    public List<Point> roadAhead() {
        return instruction == Instruction.EXIT || instruction == Instruction.ARRIVED
                ? List.of() : path.subList(cursor, path.size());
    }
}
