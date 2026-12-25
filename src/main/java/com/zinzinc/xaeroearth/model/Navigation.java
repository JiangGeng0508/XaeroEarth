package com.zinzinc.xaeroearth.model;

import java.util.List;

/** Route progress, independent of the map screen and HUD. */
public final class Navigation {
    public enum Instruction { JOIN, STRAIGHT, LEFT, RIGHT, EXIT, ARRIVED, DISCONNECTED }

    private final Point destination;
    private final String name;
    private final RoadGraph graph;
    private List<Point> path;
    private List<String> streets;
    private String street = "";
    private double[] remaining;
    private int cursor;
    private Point lastPosition;
    private Point target;
    private Instruction instruction;
    private double distance;
    private double turnIn;
    private boolean exiting;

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
        exiting = false;
        cursor = 0;
        remaining = new double[path.size()];
        if (path.isEmpty()) return;
        remaining[path.size() - 1] = path.getLast().distance(destination);
        for (int i = path.size() - 2; i >= 0; i--) {
            remaining[i] = remaining[i + 1] + path.get(i).distance(path.get(i + 1));
        }
    }

    public void update(Point player) {
        if (player.equals(lastPosition)) return;
        lastPosition = player;
        street = "";
        turnIn = 0;
        if (path.isEmpty()) {
            instruction = Instruction.DISCONNECTED;
            return;
        }
        if (player.squared(destination) <= 6.25) {
            instruction = Instruction.ARRIVED;
            distance = 0;
            target = destination;
            return;
        }
        // Advance only along the next few samples, so a loop cannot skip to its far side.
        int closest = cursor;
        for (int i = cursor + 1; i < Math.min(path.size(), cursor + 8); i++) {
            if (player.squared(path.get(i)) < player.squared(path.get(closest))) closest = i;
        }
        cursor = closest;
        double gapSquared = player.squared(path.get(cursor));
        // A distant off-road start can take hundreds of steps. Keep the current access point
        // while approaching it instead of running Dijkstra for every block of walking.
        if (gapSquared > 36 && !onExitLeg(player) && !graph.stillClosest(player, path.get(cursor))) {
            recalculate(player);
            if (path.isEmpty()) {
                instruction = Instruction.DISCONNECTED;
                return;
            }
        }
        Point next = path.get(cursor);
        double gap = player.distance(next);
        if (onExitLeg(player)) {
            exiting = true;
            instruction = Instruction.EXIT;
            target = destination;
            distance = player.distance(destination);
            return;
        }
        exiting = false;
        street = cursor < streets.size() ? streets.get(cursor) : "";
        distance = gap + remaining[cursor];
        if (gap <= 3.5 && cursor < path.size() - 1) {
            // Use progress along the current segment to avoid counting backwards to the nearest sample.
            distance = Math.min(distance, player.distance(path.get(cursor + 1)) + remaining[cursor + 1]);
        }
        target = next;
        if (gap > 3.5) {
            instruction = Instruction.JOIN;
            return;
        }
        instruction = Instruction.STRAIGHT;
        int look = cursor;
        while (look < path.size() - 1 && player.squared(path.get(look)) < 16) look++;
        target = path.get(look);
        for (int i = cursor + 1; i < path.size() - 1; i++) {
            double ahead = distance - remaining[i];
            if (ahead > 24) break;
            Point corner = path.get(i);
            Point before = path.get(Math.max(0, i - 2));
            Point after = path.get(Math.min(path.size() - 1, i + 2));
            double angle = Math.IEEEremainder(corner.bearing(after) - before.bearing(corner), 360);
            if (Math.abs(angle) >= 48) {
                instruction = angle > 0 ? Instruction.RIGHT : Instruction.LEFT;
                turnIn = Math.max(0, ahead);
                street = streets.get(i);
                if (i < look && player.horizontalSquared(corner) > 1) target = corner;
                break;
            }
        }
    }

    private boolean onExitLeg(Point player) {
        if (cursor != path.size() - 1) return false;
        double gap = player.distance(path.getLast());
        // Only leave the network after reaching the final access point. Going back past it
        // should reacquire a route, while approaching the goal should not redraw the road behind us.
        return gap <= 3 || exiting && player.distance(destination) <= remaining[cursor] + 3;
    }

    public String name() { return name; }
    public String street() { return street; }
    public Point destination() { return destination; }
    public Point target() { return target; }
    public Instruction instruction() { return instruction; }
    public int distance() { return (int) Math.ceil(distance); }
    public int turnIn() { return (int) Math.ceil(turnIn); }
    public List<Point> roadAhead() { return exiting ? List.of() : path.subList(cursor, path.size()); }
}
