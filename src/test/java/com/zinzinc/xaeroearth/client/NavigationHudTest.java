package com.zinzinc.xaeroearth.client;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NavigationHudTest {
    @Test void mapBoundsIncludeTheFrameAndRoundOutwardAtFractionalGuiCoordinates() {
        var view = new MinimapView(0, -1, 4, 86, 86, true, 2);
        var pose = new Matrix4f().translation(45 + 104 / 3f, 104 / 3f, 0).scale(1 / 3f);
        assertEquals(new ScreenRectangle(45, 0, 70, 70), view.bounds(pose));

        var enlarged = new MinimapView(1, 0, 1, 250, 250, false, 2);
        assertEquals(new ScreenRectangle(272, 10, 268, 268),
                enlarged.bounds(new Matrix4f().translation(406, 144, 0).scale(0.5f)));
    }

    @Test void noMapDefaultCornersAndLowMapKeepTheTopCenter() {
        var defaultHud = new ScreenRectangle(72, 7, 176, 32);
        assertEquals(defaultHud, layout(null, 32));
        assertEquals(defaultHud, layout(new ScreenRectangle(0, 0, 70, 70), 32));
        assertEquals(defaultHud, layout(new ScreenRectangle(250, 0, 70, 70), 32));
        assertEquals(defaultHud, layout(new ScreenRectangle(125, 90, 70, 70), 32));
    }

    @Test void shiftedMapsMoveBothPanelsJustPastTheFrame() {
        for (int height : new int[]{17, 32, 51}) {
            var left = layout(new ScreenRectangle(45, 0, 70, 70), height);
            var right = layout(new ScreenRectangle(205, 0, 70, 70), height);
            assertEquals(new ScreenRectangle(117, 7, 176, height), left);
            assertEquals(new ScreenRectangle(27, 7, 176, height), right);
        }
    }

    @Test void mapBesideTheSecondRowOnlyAffectsTheStack() {
        var map = new ScreenRectangle(40, 45, 70, 70);
        assertEquals(72, layout(map, 32).left());
        assertFalse(layout(map, 51).overlaps(map));
    }

    @Test void centeredMapLeavesRoomForCoordinatesCrosshairAndHotbar() {
        var map = new ScreenRectangle(125, 0, 70, 70);
        for (int height : new int[]{17, 32, 51}) {
            var hud = layout(map, height);
            assertTrue(hud.top() >= map.bottom() + 10);
            assertFalse(hud.overlaps(new ScreenRectangle(152, 112, 16, 16)));
            assertTrue(hud.bottom() <= 240 - 54);
            assertEquals(176, hud.width());
        }
    }

    @Test void enlargedCornerMapNarrowsThePanelInsideTheFreeSpace() {
        var map = new ScreenRectangle(0, 0, 179, 179);
        var hud = layout(map, 51);
        assertEquals(7, hud.top());
        assertFalse(hud.overlaps(map));
        assertTrue(hud.width() >= 128);
        assertTrue(hud.right() <= 320 - 7);
    }

    @Test void mapFillingTheScreenKeepsTheReadableForegroundLayout() {
        var full = new ScreenRectangle(0, 0, 268, 268);
        assertEquals(layout(null, 51), layout(full, 51));
    }

    @Test void oddGuiWidthsKeepPanelsOnScreenAsTheMapMoves() {
        for (int x = 0; x <= 427 - 103; x++) {
            var map = new ScreenRectangle(x, 0, 103, 103);
            var hud = NavigationHud.layout(427, 241, 236, 51, map);
            assertFalse(hud.overlaps(map));
            assertTrue(hud.left() >= 7 && hud.right() <= 420);
            assertTrue(hud.top() >= 7 && hud.bottom() <= 241 - 54);
        }
    }

    private static ScreenRectangle layout(ScreenRectangle map, int height) {
        return NavigationHud.layout(320, 240, 176, height, map);
    }
}
