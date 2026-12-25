package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.Point;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.network.chat.Style;
import org.joml.Vector2i;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AtlasUiTest {
    // Exercise Minecraft's text splitting with deterministic advances, without a running client.
    private static final Font FONT = new Font(id -> null, false) {
        private final StringSplitter metrics = new StringSplitter((code, style) -> switch (code) {
            case ',' -> 2;
            case ' ' -> 4;
            default -> code >= 0x2e80 ? 9 : 6;
        });

        @Override public int width(String text) { return (int) metrics.stringWidth(text); }
        @Override public String plainSubstrByWidth(String text, int width) {
            return metrics.plainHeadByWidth(text, width, Style.EMPTY);
        }
    };

    @Test void exactFitPreservesNameAndSpacing() {
        String line = "Rin  ·  50, 64, -80";
        assertEquals(line, AtlasUi.detail(FONT, "Rin", "  ·  ", "50, 64, -80", FONT.width(line)));
    }

    @Test void longNamesLeaveAllThreeSignedCoordinatesIntact() {
        String coords = new Point(-30_000_000, -4096, -30_000_000).coords();
        for (int width : new int[]{189, 288, 300}) {
            String line = AtlasUi.detail(FONT, "海滨公路".repeat(8), " · ", coords, width);
            assertTrue(line.startsWith("海"));
            assertTrue(line.endsWith("… · " + coords));
            assertTrue(FONT.width(line) <= width);
        }
    }

    @Test void narrowRoadRowsKeepTheDistanceAndUnit() {
        for (String length : new String[]{"4096 格", "4096 blocks"}) {
            String line = AtlasUi.detail(FONT, "TravellerFromSeaside", " · ", length, 154);
            assertTrue(line.endsWith("… · " + length));
            assertTrue(FONT.width(line) <= 154);
        }
    }

    @Test void noDanglingSeparatorWhenTheNameCannotBeShown() {
        String value = "4096 blocks";
        int width = FONT.width("… · " + value);
        assertEquals(value, AtlasUi.detail(FONT, "Road", " · ", value, width));
        assertEquals(value, AtlasUi.detail(FONT, "", " · ", value, width));
        assertEquals("", AtlasUi.detail(FONT, "Road", " · ", value, 0));
    }

    @Test void targetInfoKeepsTheFullNameAuthorAndOnlyTheChosenEndpoint() {
        Point start = new Point(50, 64, -80), end = new Point(70, 63, -100);
        String name = "海滨公路".repeat(8);
        Entry road = Entry.create(UUID.randomUUID(), "TravellerFromSea", name, List.of(start, end));
        for (Point target : road.points()) {
            assertEquals(name + "\nTravellerFromSea\n" + target.coords(),
                    AtlasUi.entryInfo(road, target.coords()).getString());
        }
    }

    @Test void rowTooltipWrapsBetweenEndpointsOnlyWhenNeeded() {
        Point start = new Point(-29_870_000, -62, -28_970_001);
        Point end = new Point(-29_865_904, -62, -28_970_001);
        Entry road = Entry.create(UUID.randomUUID(), "Rin", "Coast", List.of(start, end));
        String line = start.coords() + " → " + end.coords();
        assertEquals(line, AtlasUi.rowCoordinates(FONT, road, FONT.width(line)));
        for (int width : new int[]{288, FONT.width(line) - 1}) {
            String coords = AtlasUi.rowCoordinates(FONT, road, width);
            assertEquals(start.coords() + "\n→ " + end.coords(), coords);
            for (String part : coords.split("\n")) assertTrue(FONT.width(part) <= width);
        }
    }

    @Test void panoramaTooltipShowsOneLocationWithoutAnArrow() {
        Point point = new Point(50, 64, -80);
        Entry photo = Entry.create(UUID.randomUUID(), "Rin", "Bridge", List.of(point));
        assertEquals(point.coords(), AtlasUi.rowCoordinates(FONT, photo, 288));
    }

    @Test void keyboardTooltipLeavesRoomForTheFrameAtTheRightEdge() {
        var button = new ScreenRectangle(377, 34, 98, 20);
        var positioner = AtlasUi.boundedTooltip(new BelowOrAboveWidgetTooltipPositioner(button));
        assertEquals(new Vector2i(378, 58), positioner.positionTooltip(540, 360, 0, 0, 158, 30));
        assertEquals(new Vector2i(380, 58), positioner.positionTooltip(540, 360, 0, 0, 150, 30));
    }

    @Test void mouseTooltipStaysInsideTheTopAndBottomEdges() {
        var positioner = AtlasUi.boundedTooltip(DefaultTooltipPositioner.INSTANCE);
        assertEquals(new Vector2i(32, 4), positioner.positionTooltip(320, 240, 20, 0, 160, 40));
        assertEquals(new Vector2i(32, 196), positioner.positionTooltip(320, 240, 20, 239, 160, 40));
    }
}
