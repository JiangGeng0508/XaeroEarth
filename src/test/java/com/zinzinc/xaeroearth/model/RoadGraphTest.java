package com.zinzinc.xaeroearth.model;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RoadGraphTest {
    private static Point p(int x, int z) { return new Point(x, 64, z); }
    private static Entry road(Point... points) {
        return Entry.create(UUID.randomUUID(), "Test", "Road", List.of(points));
    }

    @Test void choosesShortestRoadInEitherDirection() {
        var a = p(-8, 0);
        var b = p(0, 0);
        var c = p(8, 0);
        var graph = new RoadGraph(List.of(road(a, p(0, 10), c), road(a, b, c)));
        assertEquals(List.of(a, b, c), graph.route(a, c));
        assertEquals(List.of(c, b, a), graph.route(c, a));
    }

    @Test void connectsCrossingTracesWithoutMergingBridges() {
        var start = p(-6, 0);
        var end = p(1, 6);
        var trace = road(start, p(0, 0), p(6, 0));
        var junction = road(p(1, -6), new Point(1, 65, 1), end);
        var bridge = road(new Point(1, 69, -6), new Point(1, 69, 0), new Point(1, 69, 6));
        var graph = new RoadGraph(List.of(trace, junction, bridge));
        assertEquals(List.of(start, p(0, 0), new Point(1, 65, 1), end), graph.route(start, end));
        assertTrue(graph.route(start, bridge.last()).isEmpty());
        assertEquals(bridge.points(), graph.route(bridge.first(), bridge.last()));
    }

    @Test void spatialCellsPreserveTheExactConnectionLimitsAcrossZero() {
        for (int x = -4; x < 0; x++) {
            for (int z = -4; z < 0; z++) {
                for (int y = -2; y < 0; y++) {
                    Point a = new Point(x, y, z);
                    var first = road(new Point(x, y - 10, z), a);
                    for (Point b : List.of(new Point(x + 2, y + 1, z + 1), new Point(x - 1, y - 1, z - 2),
                            new Point(x, y + 1, z), new Point(x + 2, y, z + 2), new Point(x, y + 2, z))) {
                        var second = road(b, new Point(b.x(), b.y() + 10, b.z()));
                        var graph = new RoadGraph(List.of(first, second));
                        boolean linked = Math.abs(a.y() - b.y()) <= 1 && a.horizontalSquared(b) <= 5;
                        assertEquals(linked, !graph.route(a, b).isEmpty(), () -> a + " to " + b);
                    }
                }
            }
        }
    }

    @Test void mapDestinationsUseNearbyRoadHeightAndIgnorePhotos() {
        var graph = new RoadGraph(List.of(road(p(0, 0), p(4, 0)), road(new Point(1, 120, 2))));
        assertEquals(p(1, 2), graph.destinationAt(1, 2, 32));
        assertTrue(new RoadGraph(List.of(road(p(0, 0)))).isEmpty());
        assertTrue(new RoadGraph(List.of()).route(p(0, 0), p(1, 2)).isEmpty());
    }

    @Test void keepsDistantRoadsSeparateAndHandlesLargeCoordinates() {
        var a = p(-29_000_000, -6);
        var b = p(29_000_000, 5);
        var graph = new RoadGraph(List.of(road(a, p(-29_000_000, 0)), road(b, p(29_000_000, 0))));
        assertTrue(graph.route(a, b).isEmpty());
        assertTrue(a.distance(b) >= 58_000_000);
        assertEquals(Navigation.Instruction.DISCONNECTED, new Navigation(graph, a, b, "").instruction());
    }

    @Test void announcesTurnThenExitThenArrival() {
        var path = road(p(0, 0), p(0, 2), p(0, 4), p(0, 6), p(-2, 6), p(-4, 6), p(-6, 6));
        var nav = new Navigation(new RoadGraph(List.of(path)), p(0, -8), p(-11, 6), "Dock");
        assertEquals(Navigation.Instruction.JOIN, nav.instruction());
        assertEquals(25, nav.distance());
        nav.update(p(0, 0));
        assertEquals(Navigation.Instruction.RIGHT, nav.instruction());
        assertEquals(6, nav.turnIn());
        nav.update(p(-6, 6));
        assertEquals(Navigation.Instruction.EXIT, nav.instruction());
        nav.update(p(-10, 6));
        assertEquals(Navigation.Instruction.ARRIVED, nav.instruction());
    }

    @Test void reroutesWhenPlayerMovesToAnotherBranch() {
        var fork = p(0, 0);
        var end = p(0, 8);
        var other = p(12, 0);
        var nav = new Navigation(new RoadGraph(List.of(road(fork, p(0, 4), end), road(fork, other))), fork, end, "");
        nav.update(other);
        assertEquals(other, nav.roadAhead().getFirst());
        assertEquals(20, nav.distance());
    }

    @Test void replanningResumesPastPreviousStartsAndKeepsNamesInTravelOrder() {
        var branch = Entry.create(UUID.randomUUID(), "Test", "Hill", List.of(p(-30, 0), p(-20, 0), p(-2, 0)));
        var main = Entry.create(UUID.randomUUID(), "Test", "Main", List.of(p(0, 0), p(0, 10), p(0, 20)));
        var graph = new RoadGraph(List.of(branch, main, road(p(40, 0), p(40, 10))));
        var planner = graph.to(main.last());
        assertEquals(List.of(main.last()), planner.from(main.last()).points());
        assertEquals(main.points(), planner.from(main.first()).points());
        assertTrue(planner.replan(p(1, 10), p(0, 10)).isEmpty());
        var viaBranch = planner.replan(branch.first(), main.first()).orElseThrow();
        assertEquals(List.of(p(-30, 0), p(-20, 0), p(-2, 0), p(0, 0), p(0, 10), p(0, 20)), viaBranch.points());
        assertEquals(List.of("Hill", "Hill", "Main", "Main", "Main"), viaBranch.streets());
        assertTrue(planner.from(p(40, 0)).points().isEmpty());
        assertEquals(viaBranch, planner.from(branch.first()));
        assertEquals(List.of("Main", "Main", "Hill", "Hill", "Hill"),
                graph.plan(main.last(), branch.first()).streets());
    }

    @Test void aLaterShorterPathWinsEvenWhenTheFirstBranchIsSettled() {
        var goal = p(0, 0);
        var near = p(-3, 0);
        var far = p(5, 0);
        var start = p(15, 0);
        var graph = new RoadGraph(List.of(road(goal, near, start), road(goal, far, start)));
        var planner = graph.to(goal);
        assertEquals(List.of(near, goal), planner.from(near).points());
        assertEquals(List.of(start, far, goal), planner.from(start).points());
        assertEquals(List.of(far, goal), planner.from(far).points());
    }

    @Test void samplesTravelNotIdleTimeAndRejectsTeleport() {
        var track = new Track("  Main§ St\n", p(0, 0));
        assertEquals("Main St", track.name());
        assertEquals(Track.Result.UNCHANGED, track.sample(p(0, 1), false));
        assertEquals(Track.Result.ADDED, track.sample(p(0, 2), false));
        assertEquals(Track.Result.JUMP, track.sample(p(80, 2), false));
        assertEquals(Track.Result.ADDED, track.sample(p(0, 3), true));
        assertEquals(3, track.length());
        assertEquals(List.of(p(0, 0), p(0, 2), p(0, 3)), track.points());
    }

    @Test void fastTravelKeepsUnobservedJunctionsConnected() {
        var east = new Track("E", p(-8, 0));
        var south = new Track("S", p(0, -8));
        east.sample(p(8, 0), false);
        south.sample(p(0, 8), false);
        var graph = new RoadGraph(List.of(road(east.points().toArray(Point[]::new)), road(south.points().toArray(Point[]::new))));
        assertFalse(graph.route(p(-8, 0), p(0, 8)).isEmpty());
        assertEquals(16, east.length());
    }

    @Test void passingTheLookaheadWindowAtACornerDoesNotPointBackwards() {
        var corner = p(27, 0);
        var road = road(p(0, 0), p(3, 0), p(6, 0), p(9, 0), p(12, 0), p(15, 0),
                p(18, 0), p(21, 0), p(24, 0), corner, p(27, 6), p(27, 12));
        var nav = new Navigation(new RoadGraph(List.of(road)), road.first(), road.last(), "South");
        nav.update(corner);
        assertEquals(corner, nav.roadAhead().getFirst());
        assertEquals(p(27, 6), nav.target());
        assertEquals(12, nav.distance());
    }

    @Test void movingBetweenSamplesNeverIncreasesDistance() {
        var graph = new RoadGraph(List.of(road(p(0, 0), p(0, 2), p(0, 4), p(0, 6), p(0, 8))));
        var nav = new Navigation(graph, p(0, 0), p(0, 8), "Town");
        for (int z = 0; z < 6; z++) {
            nav.update(p(0, z));
            assertEquals(8 - z, nav.distance());
        }
    }

    @Test void labelsRoadsInTravelOrderAndUpdatesAtJunction() {
        var corner = p(0, 6);
        var first = Entry.create(UUID.randomUUID(), "Dev", "河岸路", List.of(p(0, 0), p(0, 2), p(0, 4), corner));
        var second = Entry.create(UUID.randomUUID(), "Dev", "大桥", List.of(corner, p(-2, 6), p(-4, 6), p(-6, 6)));
        var graph = new RoadGraph(List.of(first, second));
        var nav = new Navigation(graph, p(0, -8), second.last(), "港口");
        assertEquals("河岸路", nav.street());
        nav.update(first.first());
        assertEquals(Navigation.Instruction.RIGHT, nav.instruction());
        assertEquals("大桥", nav.street());
        nav.update(corner);
        assertEquals(Navigation.Instruction.STRAIGHT, nav.instruction());
        assertEquals("大桥", nav.street());
        var back = new Navigation(graph, second.last(), first.first(), "城镇");
        assertEquals(Navigation.Instruction.LEFT, back.instruction());
        assertEquals("河岸路", back.street());
    }

    @Test void finalLegRetiresTheCompletedPathAndReacquiresIfWalkingBack() {
        var graph = new RoadGraph(List.of(road(p(0, 0), p(0, 5), p(0, 10))));
        var nav = new Navigation(graph, p(0, 0), p(0, 30), "");
        nav.update(p(0, 10));
        nav.update(p(0, 19));
        assertEquals(Navigation.Instruction.EXIT, nav.instruction());
        assertTrue(nav.roadAhead().isEmpty());
        assertEquals(11, nav.distance());
        assertEquals(nav.destination(), nav.target());
        nav.update(p(0, 0));
        assertEquals(Navigation.Instruction.STRAIGHT, nav.instruction());
        assertEquals(p(0, 0), nav.roadAhead().getFirst());
        nav.update(p(0, 30));
        assertEquals(Navigation.Instruction.ARRIVED, nav.instruction());
        assertEquals(0, nav.distance());
    }

    @Test void approachingFromFarOffRoadKeepsTheAccessPointAndThenJoins() {
        var graph = new RoadGraph(List.of(road(p(0, 0), p(0, 4), p(0, 8))));
        var nav = new Navigation(graph, p(-60, 0), p(0, 8), "Station");
        for (int i = 60; i > 8; i--) {
            nav.update(p(-i, 0));
            assertEquals(Navigation.Instruction.JOIN, nav.instruction());
            assertEquals(p(0, 0), nav.target());
            assertEquals(i + 8, nav.distance());
        }
        nav.update(p(-8, 0));
        assertEquals(Navigation.Instruction.STRAIGHT, nav.instruction());
        assertTrue(nav.target().z() > 0);
        nav.update(p(0, 0));
        assertEquals(Navigation.Instruction.STRAIGHT, nav.instruction());
    }

    @Test void returningTowardRoadClearsExitStateEvenWithinReplanDistance() {
        var graph = new RoadGraph(List.of(road(p(0, 0), p(0, 5), p(0, 10))));
        var nav = new Navigation(graph, p(0, 10), p(0, 30), "");
        assertEquals(Navigation.Instruction.EXIT, nav.instruction());
        nav.update(p(0, 5));
        assertEquals(Navigation.Instruction.JOIN, nav.instruction());
        assertFalse(nav.roadAhead().isEmpty());
    }
}
