package com.zinzinc.xaeroearth.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import xaero.map.gui.IRightClickableElement;
import xaero.map.gui.dropdown.rightclick.RightClickOption;

import static org.junit.jupiter.api.Assertions.*;

class MapOverlayTest {
    private static final class MapScreen extends Screen implements IRightClickableElement {
        private final ArrayList<RightClickOption> options = new ArrayList<>();

        MapScreen() { super(Component.empty()); }

        @Override public ArrayList<RightClickOption> getRightClickOptions() { return options; }
        @Override public boolean isRightClickValid() { return true; }
    }

    private final MapScreen map = new MapScreen();
    private final List<String> actions = new ArrayList<>();
    private boolean current = true;

    private RightClickOption add(String key) {
        MapOverlay.add(map, map.options, key, screen -> current, screen -> actions.add(key));
        return map.options.getLast();
    }

    @Test void selectionRechecksAvailabilityAfterTheMenuHasOpened() {
        for (String key : List.of("view", "navigate_photo", "navigate_road")) {
            current = true;
            var option = add(key);
            assertEquals(ClientAtlas.text(key).getContents(), option.getDisplayName().getContents());
            current = false;
            option.onSelected(map);
        }
        assertTrue(actions.isEmpty());
    }

    @Test void anExpiredRecordDoesNotBlockIndependentCoordinateActions() {
        var road = add("navigate_road");
        MapOverlay.add(map, map.options, "navigate_here", screen -> true, screen -> actions.add("here"));
        MapOverlay.add(map, map.options, "draw_here", screen -> true, screen -> actions.add("draw"));
        current = false;
        road.onSelected(map);
        map.options.get(1).onSelected(map);
        map.options.get(2).onSelected(map);
        assertEquals(List.of("here", "draw"), actions);
    }

    @Test void anOptionCanOnlyRunOnItsOriginalMap() {
        var view = add("view");
        var other = new MapScreen();
        view.onSelected(other);
        view.onAction(other);
        assertTrue(actions.isEmpty());
        view.onSelected(map);
        assertEquals(List.of("view"), actions);
    }
}
