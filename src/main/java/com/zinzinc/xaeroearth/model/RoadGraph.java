package com.zinzinc.xaeroearth.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;

/** A dimension-local, bidirectional graph. Build once per change, not every render tick. */
public final class RoadGraph {
    /** One street name per outgoing segment. Only short links between recordings are unnamed. */
    record Route(List<Point> points, List<String> streets) {
        static final Route EMPTY = new Route(List.of(), List.of());
    }
    private record Edge(int index, double cost, String street) {}

    private record Step(int index, double cost) implements Comparable<Step> {
        @Override public int compareTo(Step other) {
            int order = Double.compare(cost, other.cost);
            return order != 0 ? order : Integer.compare(index, other.index);
        }
    }

    private final List<Point> nodes = new ArrayList<>();
    private final List<List<Edge>> edges = new ArrayList<>();

    public RoadGraph(Collection<Entry> atlas) {
        Map<Point, Integer> byPosition = new HashMap<>();
        for (Entry entry : atlas) {
            if (entry.panorama()) continue;
            int previous = -1;
            for (Point point : entry.points()) {
                Integer index = byPosition.get(point);
                if (index == null) {
                    index = nodes.size();
                    nodes.add(point);
                    edges.add(new ArrayList<>());
                    byPosition.put(point, index);
                }
                if (previous != -1 && previous != index) connect(previous, index, entry.name());
                previous = index;
            }
        }
        connectNeighbors();
    }

    private record Cell(int x, int y, int z) {
        static Cell at(int x, int y, int z) {
            return new Cell(Math.floorDiv(x, 4), Math.floorDiv(y, 2), Math.floorDiv(z, 4));
        }
    }

    private void connectNeighbors() {
        // The 5 x 3 x 5 search box spans exactly two cells on each axis, including at
        // negative coordinates. Check only earlier samples and keep the exact bridge test.
        Map<Cell, List<Integer>> cells = new HashMap<>();
        for (int i = 0; i < nodes.size(); i++) {
            Point p = nodes.get(i);
            Cell low = Cell.at(p.x() - 2, p.y() - 1, p.z() - 2);
            for (int x = low.x; x <= low.x + 1; x++) {
                for (int z = low.z; z <= low.z + 1; z++) {
                    for (int y = low.y; y <= low.y + 1; y++) {
                        var nearby = cells.get(new Cell(x, y, z));
                        if (nearby == null) continue;
                        for (int j : nearby) {
                            Point q = nodes.get(j);
                            if (Math.abs(p.y() - q.y()) <= 1 && p.horizontalSquared(q) <= 5) connect(i, j, "");
                        }
                    }
                }
            }
            Cell cell = Cell.at(p.x(), p.y(), p.z());
            cells.computeIfAbsent(cell, key -> new ArrayList<>(4)).add(i);
        }
    }

    private void connect(int a, int b, String street) {
        for (Edge step : edges.get(a)) if (step.index == b) return;
        double cost = nodes.get(a).distance(nodes.get(b));
        edges.get(a).add(new Edge(b, cost, street));
        edges.get(b).add(new Edge(a, cost, street));
    }

    public boolean isEmpty() {
        return nodes.isEmpty();
    }

    private int nearest(Point p, boolean ignoreHeight) {
        int nearest = -1;
        double distance = Double.POSITIVE_INFINITY;
        double heightDistance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < nodes.size(); i++) {
            Point q = nodes.get(i);
            double d = ignoreHeight ? q.horizontalSquared(p) : q.squared(p);
            double h = Math.abs(q.y() - p.y());
            if (d == 0 && h == 0) return i;
            if (d < distance || d == distance && ignoreHeight && h < heightDistance) {
                nearest = i;
                distance = d;
                heightDistance = h;
            }
        }
        return nearest;
    }

    /** An unexplored map tile does not supply a height. Use its nearest road as a reference. */
    public Point destinationAt(int x, int z, int fallbackHeight) {
        Point p = new Point(x, fallbackHeight, z);
        int node = nearest(p, true);
        return node < 0 ? p : new Point(x, nodes.get(node).y(), z);
    }

    /** A disconnected road is never a straight-line route. */
    public List<Point> route(Point start, Point destination) {
        return plan(start, destination).points();
    }

    Route plan(Point start, Point destination) {
        return to(destination).from(start);
    }

    Planner to(Point destination) {
        return new Planner(nearest(destination, false));
    }

    /** One lazy reverse Dijkstra search per trip. Roads are bidirectional, so each settled
     * node knows its shortest path to the goal, even if the player later takes another branch. */
    final class Planner {
        private final int goal;
        private final double[] costs = new double[nodes.size()];
        private final boolean[] settled = new boolean[nodes.size()];
        private final int[] next = new int[nodes.size()];
        private final String[] via = new String[nodes.size()];
        private final PriorityQueue<Step> open = new PriorityQueue<>();

        private Planner(int goal) {
            this.goal = goal;
            if (goal < 0) return;
            Arrays.fill(costs, Double.POSITIVE_INFINITY);
            costs[goal] = 0;
            open.add(new Step(goal, 0));
        }

        Route from(Point start) {
            return routeFrom(nearest(start, false));
        }

        /** No change if the current route still leads through the closest sample. */
        Optional<Route> replan(Point player, Point access) {
            int start = nearest(player, false);
            if (start >= 0 && nodes.get(start).equals(access)) return Optional.empty();
            return Optional.of(routeFrom(start));
        }

        private Route routeFrom(int start) {
            if (start < 0) return Route.EMPTY;
            while (!settled[start] && !open.isEmpty()) {
                Step current = open.remove();
                int i = current.index;
                if (settled[i]) continue;
                settled[i] = true;
                // Expand the start as well. The next query may be just beyond this node.
                for (Edge edge : edges.get(i)) {
                    double cost = current.cost + edge.cost;
                    if (cost < costs[edge.index]) {
                        costs[edge.index] = cost;
                        next[edge.index] = i;
                        via[edge.index] = edge.street;
                        open.add(new Step(edge.index, cost));
                    }
                }
            }
            if (!settled[start]) return Route.EMPTY;

            List<Point> result = new ArrayList<>();
            List<String> streets = new ArrayList<>();
            for (int i = start; i != goal; i = next[i]) {
                result.add(nodes.get(i));
                streets.add(via[i]);
            }
            result.add(nodes.get(goal));
            // A junction can bridge a small gap. Announce the next recorded road across it.
            for (int i = streets.size() - 2; i >= 0; i--) {
                if (streets.get(i).isEmpty()) streets.set(i, streets.get(i + 1));
            }
            return new Route(List.copyOf(result), List.copyOf(streets));
        }
    }
}
