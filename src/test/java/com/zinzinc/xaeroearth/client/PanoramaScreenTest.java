package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.PanoramaLinks;
import com.zinzinc.xaeroearth.model.Point;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.components.Button;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PanoramaScreenTest {
    private static Entry photo(int x, int z) {
        return Entry.create(UUID.randomUUID(), "Alex", "Bridge", List.of(new Point(x, 64, z)));
    }

    private final Entry origin = photo(0, 0);
    private final Entry left = photo(14, 20);
    private final Entry center = photo(0, 28);
    private final Entry right = photo(-22, 30);
    private final PanoramaLinks links = new PanoramaLinks(origin, List.of(left, center, right));

    private Entry current = origin;
    private int navigations;

    private Button navigate() {
        return PanoramaScreen.navigationButton(0, 0, () -> origin.equals(current), () -> navigations++);
    }

    @Test void navigationRechecksTheRecordBeforeTheNextTick() {
        Button button = navigate();
        assertTrue(button.active);
        current = null;
        button.onPress();
        current = new Entry(origin.id(), origin.owner(), origin.author(), origin.name(), origin.created(), left.points());
        button.onPress();
        assertEquals(0, navigations);
    }

    @Test void rebuildingWithAMissingRecordDisablesNavigationImmediately() {
        current = null;
        Button button = navigate();
        assertFalse(button.active);
        button.onPress();
        assertEquals(0, navigations);
    }

    @Test void reloadingAnEqualRecordKeepsNavigationAvailable() {
        Button button = navigate();
        current = new Entry(origin.id(), origin.owner(), origin.author(), origin.name(), origin.created(), origin.points());
        button.onPress();
        assertEquals(1, navigations);
        assertTrue(navigate().active);
    }

    @Test void turningKeepsTheSelectedPanoramaWhenItsButtonChanges() {
        var first = links.visible(0, 0, 75, 320, 240);
        var turned = links.visible(24, 0, 75, 320, 240);
        assertEquals(1, PanoramaScreen.markerIndex(first, center.id()));
        assertEquals(0, PanoramaScreen.markerIndex(turned, center.id()));
        assertEquals(1, PanoramaScreen.markerIndex(turned, right.id()));
        assertEquals(-1, PanoramaScreen.markerIndex(turned, left.id()));
    }

    @Test void zoomAndPitchDropFocusEvenWhenTheOldButtonIsReused() {
        var zoomed = links.visible(0, 0, 30, 320, 240);
        assertEquals(0, PanoramaScreen.markerIndex(zoomed, center.id()));
        assertEquals(-1, PanoramaScreen.markerIndex(zoomed, left.id()));
        assertEquals(-1, PanoramaScreen.markerIndex(links.visible(0, -48, 75, 320, 240), center.id()));
    }

    @Test void pressingBeforeRedrawRejectsChangesEvenWhenTheTargetKeepsItsId() {
        var id = center.id();
        var owner = center.owner();
        var author = center.author();
        var name = center.name();
        var time = center.created();
        var points = center.points();
        for (Entry changed : List.of(
                new Entry(id, owner, author, name, time, List.of(new Point(1, 64, 28))),
                new Entry(id, owner, author, "Tower", time, points),
                new Entry(id, owner, "Rin", name, time, points),
                new Entry(id, UUID.randomUUID(), author, name, time, points),
                new Entry(id, owner, author, name, time + 1, points))) {
            var hits = new PanoramaLinks(origin, List.of(changed)).visible(0, 0, 75, 320, 240);
            assertEquals(0, PanoramaScreen.markerIndex(hits, id));
            assertFalse(PanoramaScreen.stillVisible(center, hits), changed::toString);
            assertTrue(PanoramaScreen.stillVisible(changed, hits));
        }
    }

    @Test void pressingAfterReloadFollowsAnEqualRecordAcrossSlotsButNeverItsReplacement() {
        var copy = new Entry(center.id(), center.owner(), center.author(), center.name(), center.created(), center.points());
        var refreshed = new PanoramaLinks(origin, List.of(left, copy, right));
        var turned = refreshed.visible(24, 0, 75, 320, 240);
        assertTrue(PanoramaScreen.stillVisible(center, turned));
        assertFalse(PanoramaScreen.stillVisible(left, turned));
        var replacement = new Entry(UUID.randomUUID(), center.owner(), center.author(), center.name(),
                center.created(), center.points());
        var hits = new PanoramaLinks(origin, List.of(replacement)).visible(0, 0, 75, 320, 240);
        assertFalse(PanoramaScreen.stillVisible(center, hits));
    }

    @Test void catalogRefreshUsesIdEvenWithIdenticalNamesAndLocations() {
        var refreshed = new Entry(center.id(), center.owner(), "Rin", "New name", 42, center.points());
        var updated = new PanoramaLinks(origin, List.of(refreshed, right));
        assertEquals(0, PanoramaScreen.markerIndex(updated.visible(0, 0, 75, 540, 360), center.id()));
        var replacement = new PanoramaLinks(origin, List.of(photo(0, 28), right));
        assertEquals(-1, PanoramaScreen.markerIndex(replacement.visible(0, 0, 75, 540, 360), center.id()));
    }
}
