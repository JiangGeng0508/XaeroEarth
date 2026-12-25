package com.zinzinc.xaeroearth.model;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static com.zinzinc.xaeroearth.model.Navigation.Instruction.*;
import static org.junit.jupiter.api.Assertions.*;

class NavigationTest {
    private static Point p(int x, int z) { return new Point(x, 64, z); }

    private static Entry road(Point... points) {
        return Entry.create(UUID.randomUUID(), "Test", "Road", List.of(points));
    }

    private static Navigation navigate(Entry road, Point start, Point end) {
        return new Navigation(new RoadGraph(List.of(road)), start, end, "Test");
    }

    @Test void parallelTravelAdvancesOnBothSidesWithoutReturningToSamples() {
        var road = road(IntStream.rangeClosed(0, 40).mapToObj(i -> p(0, 2 * i)).toArray(Point[]::new));
        for (int offset : new int[]{-8, -5, 5, 8}) {
            var nav = navigate(road, p(offset, 0), road.last());
            int previous = nav.distance();
            for (int z = 1; z <= 50; z++) {
                nav.update(p(offset, z));
                assertEquals(STRAIGHT, nav.instruction());
                assertEquals(p(0, z), nav.roadStart());
                assertTrue(nav.target().z() - z > Math.abs(offset));
                assertTrue(nav.distance() <= previous);
                previous = nav.distance();
            }
            assertEquals((int) Math.ceil(Math.hypot(offset, 30)), nav.distance());
        }
    }

    @Test void sparseSegmentsUseProjectionAndSeparateJoinAndLeaveThresholds() {
        var road = road(p(0, 0), p(0, 64));
        var nav = navigate(road, road.first(), road.last());
        nav.update(p(10, 28));
        assertEquals(STRAIGHT, nav.instruction());
        assertEquals(p(0, 28), nav.roadStart());
        nav.update(p(11, 29));
        assertEquals(JOIN, nav.instruction());
        assertEquals(p(0, 29), nav.target());
        nav.update(p(9, 30));
        assertEquals(JOIN, nav.instruction());
        nav.update(p(8, 31));
        assertEquals(STRAIGHT, nav.instruction());
        assertEquals(p(0, 31), nav.roadStart());
    }

    @Test void offsetCornerAdvancesToNextLegWithoutVisitingTheCorner() {
        var road = road(p(0, 0), p(0, 10), p(0, 20), p(0, 30), p(10, 30), p(20, 30), p(30, 30));
        var nav = navigate(road, p(-6, 0), road.last());
        nav.update(p(-6, 18));
        assertEquals(LEFT, nav.instruction());
        assertEquals(12, nav.turnIn());
        nav.update(p(-6, 30));
        assertEquals(STRAIGHT, nav.instruction());
        assertTrue(nav.target().x() > 0);
        nav.update(p(4, 36));
        assertEquals(p(4, 30), nav.roadStart());
        assertTrue(nav.target().x() > 4);
    }

    @Test void passingTheExitAtAnOffsetGuidesToTheActualGoal() {
        var road = road(p(0, 0), p(0, 10), p(0, 20));
        var nav = navigate(road, p(7, 0), p(0, 40));
        nav.update(p(9, 20));
        assertEquals(EXIT, nav.instruction());
        assertTrue(nav.roadAhead().isEmpty());
        nav.update(p(9, 27));
        assertEquals(nav.destination(), nav.target());
        nav.update(p(6, 40));
        assertEquals(EXIT, nav.instruction());
        nav.update(p(2, 40));
        assertEquals(ARRIVED, nav.instruction());
    }

    @Test void widerRoadDoesNotIncreaseArrivalRadius() {
        var road = road(p(0, 0), p(0, 20));
        var nav = navigate(road, p(7, 0), road.last());
        nav.update(p(7, 20));
        assertEquals(EXIT, nav.instruction());
        assertEquals(7, nav.distance());
        nav.update(p(0, 20));
        assertEquals(ARRIVED, nav.instruction());
        assertTrue(nav.roadAhead().isEmpty());
    }

    @Test void heightIsComparedWithTheSlopeAndNotAddedToTheRoadWidth() {
        var road = road(p(0, 0), new Point(0, 74, 20), new Point(0, 84, 40));
        var nav = navigate(road, road.first(), road.last());
        nav.update(new Point(8, 69, 10));
        assertEquals(STRAIGHT, nav.instruction());
        assertEquals(new Point(0, 69, 10), nav.roadStart());
        nav.update(new Point(0, 64, 10));
        assertEquals(JOIN, nav.instruction());
    }

    @Test void lateralStepDoesNotJumpToReturnLegOfHairpin() {
        var road = road(p(0, 0), p(0, 16), p(0, 32), p(6, 32), p(6, 16), p(6, 0));
        var nav = navigate(road, p(0, 0), road.last());
        nav.update(p(0, 8));
        nav.update(p(4, 8));
        assertEquals(p(0, 8), nav.roadStart());
        assertTrue(nav.target().z() > 8);
    }

    @Test void nearbyParallelRoadDoesNotStealTheActiveRoute() {
        var main = road(p(0, 0), p(0, 20), p(0, 40));
        var side = road(p(9, 0), p(9, 20), p(9, 40));
        var nav = new Navigation(new RoadGraph(List.of(main, side)), main.first(), main.last(), "Main");
        nav.update(p(8, 20));
        assertEquals(STRAIGHT, nav.instruction());
        assertEquals(p(0, 20), nav.roadStart());
        assertEquals(main.last(), nav.target());
        nav.update(p(12, 20));
        assertEquals(DISCONNECTED, nav.instruction());
        assertNull(nav.target());
        assertTrue(nav.roadAhead().isEmpty());
    }

    @Test void diagonalTravelUsesPerpendicularDistance() {
        var road = road(p(0, 0), p(20, 20), p(40, 40));
        var nav = navigate(road, road.first(), road.last());
        nav.update(p(5, 15));
        assertEquals(STRAIGHT, nav.instruction());
        assertEquals(p(10, 10), nav.roadStart());
        assertTrue(nav.target().x() > 5 && nav.target().z() > 15);
        nav.update(p(8, 24));
        assertEquals(JOIN, nav.instruction());
        assertEquals(p(16, 16), nav.target());
    }
}
