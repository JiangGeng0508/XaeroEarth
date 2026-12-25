package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.client.AtlasScreen.RowAction;
import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.Point;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AtlasScreenTest {
    private final Point start = new Point(123, 64, 456);
    private final Point end = new Point(120, 63, 412);
    private final Entry road = Entry.create(UUID.randomUUID(), "Ash", "Hilltop", List.of(start, end));

    private static Button button() {
        return Button.builder(Component.empty(), b -> {}).build();
    }

    @Test void reloadedRecordKeepsTheSameEndpointAfterRowsMove() {
        Entry copy = new Entry(road.id(), road.owner(), road.author(), road.name(), road.created(), road.points());
        Entry other = Entry.create(road.owner(), road.author(), road.name(), road.points());
        Button first = button(), last = button();
        var buttons = Map.of(button(), new RowAction(other, "end"),
                first, new RowAction(copy, "start"), last, new RowAction(copy, "end"));
        assertSame(first, new RowAction(road, "start").findIn(buttons));
        assertSame(last, new RowAction(road, "end").findIn(buttons));
    }

    @Test void aNewPanoramaWithTheSameNameAndPositionDoesNotInheritFocus() {
        Entry photo = Entry.create(road.owner(), "Rin", "Bridge", List.of(start));
        Entry replacement = new Entry(UUID.randomUUID(), photo.owner(), photo.author(), photo.name(),
                photo.created(), photo.points());
        var selected = new RowAction(photo, "view");
        assertNull(selected.findIn(Map.of(button(), new RowAction(replacement, "view"))));
        assertNull(selected.findIn(Map.of()));
    }

    @Test void changedDestinationDoesNotReuseAnOutdatedSelection() {
        Entry changed = new Entry(road.id(), road.owner(), road.author(), road.name(), road.created(),
                List.of(start, new Point(170, 65, 512)));
        var buttons = Map.of(button(), new RowAction(changed, "end"), button(), new RowAction(changed, "remove"));
        assertNull(new RowAction(road, "end").findIn(buttons));
        assertNull(new RowAction(road, "remove").findIn(buttons));
    }

    @Test void identicalCoordinatesAndLostDeletePermissionCannotChangeTheAction() {
        Entry loop = Entry.create(road.owner(), "Ash", "Loop", List.of(start, end, start));
        var buttons = Map.of(button(), new RowAction(loop, "start"));
        assertNull(new RowAction(loop, "end").findIn(buttons));
        assertNull(new RowAction(loop, "remove").findIn(buttons));
    }
}
