package com.zinzinc.xaeroearth.model;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PanoramaLinksTest {
    private static Entry photo(int x, int y, int z) {
        return Entry.create(UUID.randomUUID(), "Dev", "Photo", List.of(new Point(x, y, z)));
    }

    private final Entry origin = photo(0, 64, 0);

    @Test void onlyVisibleNearbyPhotosGetMarkers() {
        var south = photo(0, 64, 24);
        var west = photo(-24, 64, 0);
        var road = Entry.create(UUID.randomUUID(), "Dev", "Street", List.of(origin.first(), south.first()));
        var links = new PanoramaLinks(origin, List.of(origin, south, west, road,
                photo(0, 64, 129), photo(0, 64, 0), photo(0, 64, -10)));
        var visible = links.visible(0, 0, 90, 400, 240);
        assertEquals(1, visible.size());
        assertEquals(south, visible.getFirst().link().entry());
        assertEquals(200, visible.getFirst().x());
        assertEquals(128, visible.getFirst().y());
        assertEquals(west, links.visible(90, 0, 90, 400, 240).getFirst().link().entry());
        assertEquals(west, links.visible(-270, 0, 90, 400, 240).getFirst().link().entry());
        assertTrue(links.visible(-90, 0, 90, 400, 240).isEmpty());
    }

    @Test void nearestMarkerWinsWhenAlignedAndBranchesStayClickable() {
        var near = photo(0, 64, 15);
        var far = photo(0, 64, 30);
        var right = photo(-10, 64, 12);
        var left = photo(10, 64, 12);
        var links = new PanoramaLinks(origin, List.of(far, near, right, left));
        var markers = links.visible(0, 0, 90, 400, 240);
        assertEquals(3, markers.size());
        assertEquals(near, markers.getFirst().link().entry());
        assertTrue(markers.stream().anyMatch(m -> m.x() == 300 && m.link().entry().equals(right)));
        assertTrue(markers.stream().anyMatch(m -> m.x() == 100 && m.link().entry().equals(left)));
        // Zooming in reveals the more distant marker above the near one. Both branches leave the frame.
        var zoomed = links.visible(0, 0, 30, 400, 240);
        assertEquals(List.of(near, far), zoomed.stream().map(m -> m.link().entry()).toList());
        assertTrue(zoomed.getFirst().y() - zoomed.getLast().y() > PanoramaLinks.HEIGHT);
        assertEquals(right, links.visible(40, 0, 30, 400, 240).getFirst().link().entry());
    }

    @Test void pitchCanRevealAnElevatedView() {
        var high = photo(0, 86, 20);
        var links = new PanoramaLinks(origin, List.of(high));
        assertTrue(links.visible(0, 0, 60, 400, 240).isEmpty());
        var hit = links.visible(0, -45, 60, 400, 240).getFirst();
        assertEquals(120, hit.y(), 4);
        assertEquals(high, hit.link().entry());
    }
}
