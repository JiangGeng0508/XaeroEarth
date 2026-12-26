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

    private static void assertHeading(double expected, Navigation nav) {
        assertTrue(nav.arrowOrigin().horizontalSquared(nav.target()) > 0);
        assertEquals(expected, nav.arrowOrigin().bearing(nav.target()), 1e-8);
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
                assertHeading(0, nav);
                assertTrue(nav.distance() <= previous);
                previous = nav.distance();
            }
            assertEquals((int) Math.ceil(Math.hypot(offset, 30)), nav.distance());
        }
    }

    @Test void sparseDiagonalFollowsTheRouteInEitherDirectionWithoutRoundingDrift() {
        var road = road(p(0, 0), p(60, 30));
        var forward = navigate(road, road.first(), road.last());
        var reverse = navigate(road, road.last(), road.first());
        var player = p(33, 11);
        forward.update(player);
        reverse.update(player);
        assertHeading(road.first().bearing(road.last()), forward);
        assertHeading(road.last().bearing(road.first()), reverse);
    }

    @Test void steppingSidewaysOnAGentleBendKeepsTheSameHeading() {
        var road = road(p(0, 0), p(0, 10), p(1, 13), p(3, 16), p(20, 32));
        var nav = navigate(road, road.first(), road.last());
        nav.update(p(0, 5));
        double heading = nav.arrowOrigin().bearing(nav.target());
        for (int offset : new int[]{-8, 8, 10}) {
            nav.update(p(offset, 5));
            assertEquals(p(0, 5), nav.roadStart());
            assertHeading(heading, nav);
        }
    }

    @Test void verticalSectionLooksForTheNextHorizontalDirection() {
        var road = road(p(0, 0), new Point(0, 76, 0), new Point(20, 76, 0));
        var nav = navigate(road, road.first(), road.last());
        assertHeading(-90, nav);
        nav.update(new Point(2, 70, 0));
        assertHeading(-90, nav);
    }

    @Test void verticalEndGuidesToTheLadderOnlyWhileBesideIt() {
        var road = road(p(0, 0), new Point(0, 76, 0));
        var nav = navigate(road, p(3, 0), road.last());
        assertHeading(90, nav);
        nav.update(new Point(0, 68, 0));
        assertEquals(0, nav.arrowOrigin().horizontalSquared(nav.target()));
    }

    @Test void offsetTurnUsesRoadProgressEvenWhenTheCornerIsOffToTheSide() {
        var road = road(p(0, 0), p(0, 20), p(20, 20));
        for (int offset : new int[]{0, -8, 8}) {
            var nav = navigate(road, p(offset, 0), road.last());
            nav.update(p(offset, 18));
            assertEquals(LEFT, nav.instruction());
            assertEquals(2, nav.turnIn());
            assertHeading(0, nav);
            nav.update(p(offset, 19));
            assertEquals(1, nav.turnIn());
            assertHeading(-90, nav);
            nav.update(p(offset, 20));
            assertEquals(STRAIGHT, nav.instruction());
            assertHeading(-90, nav);
        }
    }

    @Test void followingTheInsideEdgeDoesNotSkipEitherTurnOnSampledRoads() {
        for (int side : new int[]{-1, 1}) {
            var points = DrawnRoad.sample(List.of(p(0, 0), p(0, 40), p(side * 32, 40)));
            var road = road(points.toArray(Point[]::new));
            for (int offset : new int[]{2, 6, 8}) {
                int x = side * offset;
                var nav = navigate(road, p(x, 0), road.last());
                for (int z = 1; z < 40; z++) {
                    nav.update(p(x, z));
                    assertEquals(p(0, z), nav.roadStart());
                    if (z >= 16) {
                        assertEquals(side == 1 ? LEFT : RIGHT, nav.instruction());
                        assertEquals(40 - z, nav.turnIn());
                    }
                    assertHeading(z < 39 ? 0 : -90 * side, nav);
                }
                nav.update(p(x, 40));
                assertEquals(STRAIGHT, nav.instruction());
                assertHeading(-90 * side, nav);
            }
        }
    }

    @Test void turningOntoTheOutgoingLegEarlyStillAdvancesWhileBesideIt() {
        var road = road(p(0, 0), p(0, 30), p(30, 30));
        var nav = navigate(road, p(0, 0), road.last());
        nav.update(p(0, 26));
        nav.update(p(6, 26));
        assertEquals(p(6, 30), nav.roadStart());
        assertEquals(STRAIGHT, nav.instruction());
        assertHeading(-90, nav);
    }

    @Test void onlyJoinAndExitSteerFromThePlayerEvenNearTheRoadEnd() {
        var road = road(p(0, 0), p(0, 40));
        var nav = navigate(road, p(12, 0), p(-10, 40));
        assertEquals(JOIN, nav.instruction());
        assertHeading(90, nav);
        nav.update(p(8, 36));
        assertEquals(STRAIGHT, nav.instruction());
        assertHeading(0, nav);
        nav.update(p(8, 40));
        assertEquals(EXIT, nav.instruction());
        assertHeading(90, nav);
        nav.update(p(3, 42));
        assertHeading(p(3, 42).bearing(nav.destination()), nav);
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

    @Test void backingUpRestoresPassedSamplesAndDistancesWithoutChattering() {
        var points = DrawnRoad.sample(List.of(p(0, 0), p(0, 40), p(40, 40)));
        var nav = navigate(road(points.toArray(Point[]::new)), points.getFirst(), points.getLast());
        for (int z : new int[]{30, 29, 27, 26}) {
            nav.update(p(0, z));
            assertEquals(p(0, z), nav.roadStart());
            assertEquals(80 - z, nav.distance());
            assertEquals(40 - z, nav.turnIn());
            assertEquals(LEFT, nav.instruction());
        }
        for (int z : new int[]{25, 24, 20, 21, 20}) {
            nav.update(p(0, z));
            assertEquals(TURN_AROUND, nav.instruction());
            assertEquals(p(0, z), nav.roadStart());
            assertEquals(80 - z, nav.distance());
            assertNull(nav.turn());
            assertHeading(0, nav);
        }
        nav.update(p(0, 22));
        assertEquals(LEFT, nav.instruction());
        assertEquals(18, nav.turnIn());
        assertEquals(p(0, 22), nav.roadAhead().getFirst());
    }

    @Test void startingInTheWrongDirectionExtendsTheRoadBehindTheInitialAccessPoint() {
        var points = DrawnRoad.sample(List.of(p(0, 0), p(0, 80)));
        var nav = navigate(road(points.toArray(Point[]::new)), p(0, 40), points.getLast());
        for (int z = 39; z >= 21; z--) {
            nav.update(p(0, z));
            assertEquals(z > 35 ? STRAIGHT : TURN_AROUND, nav.instruction(), "z=" + z);
            assertEquals(80 - z, nav.distance());
            assertHeading(0, nav);
        }
        nav.update(p(0, 23));
        assertEquals(STRAIGHT, nav.instruction());
        assertEquals(p(0, 23), nav.roadStart());
    }

    @Test void retracingACornerRestoresTheApproachWithoutSteeringAwayFromTheRoute() {
        var road = road(p(0, 0), p(0, 10), p(0, 20), p(8, 20), p(20, 20));
        var nav = navigate(road, road.first(), road.last());
        nav.update(p(8, 20));
        nav.update(p(0, 20));
        nav.update(p(0, 16));
        assertEquals(p(0, 16), nav.roadStart());
        assertEquals(24, nav.distance());
        assertHeading(0, nav);
        nav.update(p(0, 18));
        assertEquals(LEFT, nav.instruction());
        assertEquals(2, nav.turnIn());
    }

    @Test void unevenSpacingOnlyAnnouncesTheActualCornerInBothDirections() {
        var corner = p(0, 20);
        var road = road(p(0, 0), p(0, 10), p(0, 18), corner, p(12, 20), p(24, 20));
        var nav = navigate(road, road.first(), road.last());
        for (int z : new int[]{0, 16, 17, 18, 19}) {
            nav.update(p(0, z));
            assertEquals(corner, nav.turn());
            assertEquals(20 - z, nav.turnIn());
            assertHeading(z == 19 ? -90 : 0, nav);
        }
        var back = navigate(road, road.last(), road.first());
        assertEquals(RIGHT, back.instruction());
        assertEquals(corner, back.turn());
        back.update(corner);
        assertEquals(STRAIGHT, back.instruction());
        assertNull(back.turn());
        assertHeading(180, back);
    }

    @Test void consecutiveOppositeTurnsStayDistinctOnAShortConnectingStreet() {
        var road = road(p(0, 0), p(0, 20), p(4, 20), p(4, 40));
        var nav = navigate(road, road.first(), road.last());
        assertEquals(LEFT, nav.instruction());
        assertEquals(p(0, 20), nav.turn());
        nav.update(p(0, 20));
        assertEquals(RIGHT, nav.instruction());
        assertEquals(4, nav.turnIn());
        assertHeading(-90, nav);
        nav.update(p(3, 20));
        assertHeading(0, nav);
        nav.update(p(4, 20));
        assertEquals(STRAIGHT, nav.instruction());
    }

    @Test void aBevelledCornerProducesOneInstruction() {
        var road = road(p(0, 0), p(0, 10), p(0, 18), p(2, 20), p(10, 20), p(20, 20));
        var nav = navigate(road, road.first(), road.last());
        assertEquals(LEFT, nav.instruction());
        Point turn = nav.turn();
        assertTrue(turn.equals(p(0, 18)) || turn.equals(p(2, 20)));
        nav.update(turn);
        assertEquals(STRAIGHT, nav.instruction());
        assertNull(nav.turn());
    }

    @Test void lateralStepDoesNotJumpToReturnLegOfHairpin() {
        var road = road(p(0, 0), p(0, 16), p(0, 32), p(6, 32), p(6, 16), p(6, 0));
        var nav = navigate(road, p(0, 0), road.last());
        nav.update(p(0, 8));
        nav.update(p(4, 8));
        assertEquals(p(0, 8), nav.roadStart());
        assertTrue(nav.target().z() > 8);
    }

    @Test void steppingTowardTheApproachCannotUndoALongHairpinOnTheReturnLeg() {
        var road = road(p(0, 0), p(0, 80), p(6, 4));
        var nav = navigate(road, road.first(), road.last());
        nav.update(p(0, 80));
        nav.update(p(2, 55));
        nav.update(p(3, 42));
        int distance = nav.distance();
        nav.update(p(1, 41));
        assertEquals(STRAIGHT, nav.instruction());
        assertTrue(nav.distance() <= distance);
        assertHeading(p(0, 80).bearing(road.last()), nav);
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
        assertNull(nav.roadStart());
        assertEquals(0, nav.distance());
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
