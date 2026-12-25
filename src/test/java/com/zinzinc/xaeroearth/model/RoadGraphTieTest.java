package com.zinzinc.xaeroearth.model;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RoadGraphTieTest {
    private static Point p(int y, int x, int z) { return new Point(x, y, z); }

    @Test void destinationPrefersRoadAtRequestedHeightWhenBridgesOverlap() {
        var ground = Entry.create(UUID.randomUUID(), "Test", "Ground", List.of(p(64, 0, 0), p(64, 4, 0)));
        var bridge = Entry.create(UUID.randomUUID(), "Test", "Bridge", List.of(p(80, 0, 0), p(80, 4, 0)));
        var graph = new RoadGraph(List.of(ground, bridge));
        assertEquals(p(64, 0, 0), graph.destinationAt(0, 0, 65));
        assertEquals(p(80, 0, 0), graph.destinationAt(0, 0, 79));
    }
}
