package com.zinzinc.xaeroearth.model;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MapPickTest {
    private static Entry entry(long created, Point... points) {
        return new Entry(UUID.randomUUID(), UUID.randomUUID(), "Dev", "Test", created, List.of(points));
    }

    @Test void pinsWinOverRoadsAndNewerPhotosWinAtIdenticalCoordinates() {
        var pin = new Point(8, 66, -1);
        var newer = entry(2, pin);
        var older = entry(1, pin);
        var road = entry(3, new Point(0, 64, 0), new Point(12, 64, 0));
        var entries = List.of(newer, road, older);
        assertEquals(new MapPick(newer, pin), MapPick.at(entries, 6, 64, 0, 2));
        assertEquals(new MapPick(road, new Point(6, 64, 0)), MapPick.at(entries, 6, 64, 0, 4));
        assertNull(MapPick.at(entries, 6, 64, 8, 2));
    }

    @Test void roadsSnapToClosestSegmentAtMatchingElevation() {
        var slope = entry(1, new Point(-10, 60, 0), new Point(0, 70, 0));
        var bridge = entry(2, new Point(-5, 85, -5), new Point(-5, 85, 5));
        var entries = List.of(bridge, slope);
        assertEquals(new MapPick(slope, new Point(-6, 64, 0)), MapPick.at(entries, -6, 66, 1, 2));
        assertEquals(slope, MapPick.at(entries, -5, 65, 0, 1).entry());
        assertEquals(bridge, MapPick.at(entries, -5, 83, 0, 1).entry());
        assertNull(MapPick.at(entries, -11, 60, 0, 8));
    }
}
