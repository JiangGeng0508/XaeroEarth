package com.zinzinc.xaeroearth.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
            return Double.compare(cost, other.cost);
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
        // Sampling is about every two blocks. Join adjacent traces, but keep flyovers separate.
        for (int i = 0; i < nodes.size(); i++) {
            Point p = nodes.get(i);
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (dx * dx + dz * dz > 5) continue;
                    for (int dy = -1; dy <= 1; dy++) {
                        int x = p.x() + dx, z = p.z() + dz, y = p.y() + dy;
                        if (Math.abs(x) > 30_000_000 || Math.abs(z) > 30_000_000 || Math.abs(y) > 4096) continue;
                        Integer j = byPosition.get(new Point(x, y, z));
                        if (j != null && j < i) connect(i, j, "");
                    }
                }
            }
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

    boolean stillClosest(Point player, Point access) {
        int index = nearest(player, false);
        return index >= 0 && nodes.get(index).equals(access);
    }

    /** Dijkstra between the closest access points. A disconnected road is never a straight-line route. */
    public List<Point> route(Point start, Point destination) {
        return plan(start, destination).points();
    }

    Route plan(Point start, Point destination) {
        if (nodes.isEmpty()) return Route.EMPTY;
        int from = nearest(start, false);
        int to = nearest(destination, false);
        double[] costs = new double[nodes.size()];
        Arrays.fill(costs, Double.POSITIVE_INFINITY);
        costs[from] = 0;
        int[] parent = new int[nodes.size()];
        String[] via = new String[nodes.size()];
        PriorityQueue<Step> open = new PriorityQueue<>();
        open.add(new Step(from, 0));
        while (!open.isEmpty()) {
            Step current = open.remove();
            int i = current.index;
            if (current.cost > costs[i]) continue;
            if (i == to) {
                List<Point> result = new ArrayList<>();
                List<String> streets = new ArrayList<>();
                for (int j = to; ; j = parent[j]) {
                    result.add(nodes.get(j));
                    if (j == from) break;
                    // A junction can bridge a small gap. Announce the next recorded road across it.
                    streets.add(via[j].isEmpty() && !streets.isEmpty() ? streets.getLast() : via[j]);
                }
                Collections.reverse(result);
                Collections.reverse(streets);
                return new Route(List.copyOf(result), List.copyOf(streets));
            }
            for (Edge step : edges.get(i)) {
                double cost = costs[i] + step.cost;
                if (cost < costs[step.index]) {
                    costs[step.index] = cost;
                    parent[step.index] = i;
                    via[step.index] = step.street;
                    open.add(new Step(step.index, cost));
                }
            }
        }
        return Route.EMPTY;
    }
}
