package com.zinzinc.xaeroearth.model;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DrawnRoadTest {
    private static Point p(int x, int z) { return new Point(x, 64, z); }

    @Test void samplesLongSegmentsOnceAndConnectsCrossings() {
        var points = DrawnRoad.sample(List.of(p(-40, 0), p(40, 0), p(40, 40)));
        assertEquals(61, points.size());
        assertEquals(p(40, 0), points.get(40));
        var branch = DrawnRoad.sample(List.of(p(0, -20), p(0, 20)));
        var graph = new RoadGraph(List.of(Entry.create(UUID.randomUUID(), "A", "Main", points),
                Entry.create(UUID.randomUUID(), "B", "Branch", branch)));
        assertFalse(graph.route(branch.getFirst(), points.getLast()).isEmpty());
        assertEquals(points.getFirst(), graph.route(points.getLast(), points.getFirst()).getLast());
    }

    @Test void interpolatesSlopeAndRejectsOversizedOrDegeneratePaths() {
        var points = DrawnRoad.sample(List.of(p(0, 0), new Point(8, 70, 0)));
        assertEquals(6, points.size());
        assertEquals(66, points.get(2).y());
        assertTrue(DrawnRoad.sample(List.of(p(0, 0))).isEmpty());
        assertTrue(DrawnRoad.sample(List.of(p(0, 0), p(0, 0))).isEmpty());
        assertTrue(DrawnRoad.sample(List.of(p(-30000000, 0), p(30000000, 0))).isEmpty());
        assertEquals(Entry.MAX_POINTS, DrawnRoad.sample(List.of(p(0, 0), p(8190, 0))).size());
    }
}
