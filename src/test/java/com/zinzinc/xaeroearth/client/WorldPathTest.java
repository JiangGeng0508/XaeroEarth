package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.Navigation;
import com.zinzinc.xaeroearth.model.Point;
import com.zinzinc.xaeroearth.model.RoadGraph;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static com.zinzinc.xaeroearth.model.Navigation.Instruction.*;
import static org.junit.jupiter.api.Assertions.*;

class WorldPathTest implements WorldPath.Sink {
    private record Line(Vec3 start, Vec3 end) {}
    private record Arrow(Vec3 center, Vec3 direction) {}
    private final List<Line> lines = new ArrayList<>();
    private final List<Line> tangents = new ArrayList<>();
    private final List<Arrow> arrows = new ArrayList<>();

    @Override public void line(Vec3 start, Vec3 end, Vec3 startDirection, Vec3 endDirection) {
        lines.add(new Line(start, end));
        tangents.add(new Line(startDirection, endDirection));
    }
    @Override public void arrow(Vec3 center, Vec3 direction) { arrows.add(new Arrow(center, direction)); }

    private static Point p(int x, int z) { return new Point(x, 64, z); }
    private static Vec3 at(int x, int z) { return new Vec3(x + 0.5, 64, z + 0.5); }

    private static Navigation route(Point player, Point destination, Point... points) {
        var road = Entry.create(UUID.randomUUID(), "Test", "Road", List.of(points));
        return new Navigation(new RoadGraph(List.of(road)), player, destination, "Goal");
    }

    private void draw(Navigation nav, Vec3 player) {
        lines.clear();
        tangents.clear();
        arrows.clear();
        WorldPath.draw(nav, player, this);
    }

    private void assertSmoothRoad() {
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i), direction = tangents.get(i);
            assertTrue(line.start.distanceTo(line.end) > 1e-7, "degenerate strip");
            assertEquals(1, direction.start.length(), 1e-7);
            assertEquals(1, direction.end.length(), 1e-7);
            assertTrue(direction.start.dot(direction.end) > 0.95, "sharp turn");
            if (i > 0) {
                assertEquals(0, lines.get(i - 1).end.distanceTo(line.start), 1e-7);
                assertEquals(0, tangents.get(i - 1).end.distanceTo(direction.start), 1e-7);
            }
        }
    }

    @Test void roadStartsAtProjectedProgressAndArrowsStayAnchoredThroughTurnsAndBacktracking() {
        var nav = route(p(0, 0), p(12, 16), p(0, 0), p(0, 16), p(12, 16));
        nav.update(p(3, 4));
        draw(nav, at(3, 4));
        assertEquals(at(0, 4), lines.getFirst().start);
        assertEquals(at(12, 16), lines.getLast().end);
        assertTrue(lines.size() > 4);
        assertTrue(lines.stream().noneMatch(line -> line.end.equals(at(0, 16))));
        assertSmoothRoad();
        var marks = List.copyOf(arrows);
        assertEquals(6, marks.size());
        assertEquals(new Vec3(0, 0, 1), marks.getFirst().direction());
        assertEquals(new Vec3(1, 0, 0), marks.getLast().direction());
        var turning = marks.get(3);
        assertTrue(turning.direction.x > 0 && turning.direction.z > 0);
        assertEquals(1, turning.direction.length(), 1e-6);
        assertTrue(turning.center.x > 0.5 && turning.center.z < 16.5);

        nav.update(p(3, 10));
        draw(nav, at(3, 10));
        assertEquals(marks.subList(2, 6), arrows);
        nav.update(p(3, 4));
        assertEquals(TURN_AROUND, nav.instruction());
        draw(nav, at(3, 4));
        assertEquals(marks, arrows);
        nav.update(p(0, 16));
        draw(nav, at(0, 16));
        assertEquals(new Vec3(1, 64, 16), lines.getFirst().start);
        assertEquals(at(12, 16), lines.getLast().end);
        assertEquals(marks.subList(3, 6), arrows);
    }

    @Test void rangeCanEndInsideABendAndTheSameBendContinuesPastTheCursor() {
        var nav = route(p(0, 0), p(12, 48), p(0, 0), p(0, 48), p(12, 48));
        draw(nav, at(0, 0));
        assertSmoothRoad();
        var middle = lines.getLast().end;
        assertEquals(new Vec3(1, 64, 48), middle);
        assertEquals(12, arrows.size());
        assertTrue(lines.stream().mapToDouble(l -> l.start.distanceTo(l.end)).sum() <= WorldPath.RANGE);

        nav.update(p(0, 47));
        draw(nav, at(0, 47).add(0, 0, 0.25));
        assertSmoothRoad();
        assertTrue(lines.getFirst().start.x > 0.5 && lines.getFirst().start.x < middle.x);
        var marks = List.copyOf(arrows);
        var suffix = lines.stream().dropWhile(l -> !l.start.equals(middle)).toList();
        nav.update(p(0, 48));
        draw(nav, at(0, 48));
        assertEquals(suffix, lines);
        assertEquals(marks, arrows);
    }

    @Test void neighboringShortBendsShareTangentsAndStayWithinTheRecordedSlopes() {
        var goal = new Point(12, 66, 12);
        var nav = route(p(0, 0), goal, p(0, 0), p(0, 10), new Point(2, 65, 10),
                new Point(2, 66, 12), goal);
        draw(nav, at(0, 0));
        assertSmoothRoad();
        assertEquals(at(0, 0), lines.getFirst().start);
        assertEquals(new Vec3(12.5, 66, 12.5), lines.getLast().end);
        for (Line line : lines) {
            assertTrue(line.end.x >= line.start.x && line.end.z >= line.start.z);
            assertTrue(line.end.y >= line.start.y && line.end.y <= goal.y());
        }
        assertTrue(arrows.stream().anyMatch(a -> a.direction.y > 0));
    }

    @Test void twoBlockSamplesEaseIntoSuccessiveTurnsWithoutSnappingBackToTheShortEdge() {
        var nav = route(p(0, 0), p(2, 12), p(0, 0), p(0, 2), p(0, 4), p(2, 4),
                p(2, 6), p(2, 8), p(2, 10), p(2, 12));
        draw(nav, at(0, 0));
        assertSmoothRoad();
        // The first arrow is one block before the corner, already following the curve.
        var marks = List.copyOf(arrows);
        assertTrue(marks.getFirst().direction.x > 0 && marks.getFirst().direction.z > 0);
        assertTrue(tangents.stream().allMatch(t -> t.end.z > 0));
        assertTrue(lines.stream().allMatch(l -> l.end.x >= l.start.x && l.end.z >= l.start.z));

        nav.update(p(0, 4));
        draw(nav, at(0, 4));
        assertSmoothRoad();
        Vec3 start = lines.getFirst().start;
        assertTrue(start.x > 0.75 && start.x <= 1 && start.z >= 4 && start.z < 4.25);
        assertEquals(marks.subList(1, marks.size()), arrows);
    }

    @Test void bothRightAnglesAndSharperTurnsChangeHeadingInSmallSteps() {
        for (Point goal : List.of(p(10, 10), p(6, 2))) {
            draw(route(p(0, 0), goal, p(0, 0), p(0, 10), goal), at(0, 0));
            assertSmoothRoad();
            assertTrue(tangents.stream().allMatch(t -> t.start.dot(t.end) > Math.cos(Math.toRadians(6))));
            assertTrue(lines.size() < 120);
        }
    }

    @Test void aShortTurnKeepsItsResolutionWhereItMeetsALongerGentleBend() {
        var nav = route(p(-1, 0), p(3, 23), p(-1, 0), p(0, 0), p(0, 3), p(3, 23));
        draw(nav, at(-1, 0));
        assertSmoothRoad();
        assertTrue(tangents.stream().allMatch(t -> t.start.dot(t.end) > Math.cos(Math.toRadians(6))));
        var marks = List.copyOf(arrows);
        nav.update(p(0, 0));
        draw(nav, at(0, 0).add(0, 0, 0.3));
        assertSmoothRoad();
        // We passed the first arrow. The others keep their place and heading.
        assertEquals(marks.size() - 1, arrows.size());
        for (int i = 0; i < arrows.size(); i++) {
            assertEquals(0, marks.get(i + 1).center.distanceTo(arrows.get(i).center), 1e-7);
            assertEquals(0, marks.get(i + 1).direction.distanceTo(arrows.get(i).direction), 1e-7);
        }
    }

    @Test void joiningAndLeavingUseDashesAndShareTheSameRangeAsTheRoad() {
        var nav = route(p(0, -12), p(0, 50), p(0, 0), p(0, 20));
        assertEquals(JOIN, nav.instruction());
        draw(nav, at(0, -12));
        assertEquals(new Line(at(0, -1), at(0, 0)), lines.get(5));
        assertEquals(new Line(at(0, 0), at(0, 20)), lines.get(6));
        assertEquals(new Line(at(0, 21), at(0, 22)), lines.get(7));
        assertEquals(at(0, 36), lines.getLast().end());

        nav.update(p(0, 20));
        assertEquals(EXIT, nav.instruction());
        draw(nav, at(0, 20));
        assertEquals(15, lines.size());
        assertEquals(at(0, 50), lines.getLast().end());
        assertTrue(lines.stream().allMatch(line -> line.start.distanceTo(line.end) == 1));
    }

    @Test void aSingleAccessPointJoinsTwoDashedLegsWithoutInventingARoad() {
        var nav = route(p(0, -60), p(-12, 0), p(0, 0), p(10, 0));
        assertEquals(JOIN, nav.instruction());
        assertEquals(0, nav.roadDistanceAhead());
        draw(nav, at(0, -60));
        assertEquals(at(0, -12), lines.getLast().end());
        assertTrue(arrows.stream().allMatch(arrow -> arrow.direction.z > 0));

        nav.update(p(0, -12));
        draw(nav, at(0, -12));
        assertEquals(12, lines.size());
        assertEquals(at(0, 0), lines.get(5).end());
        assertEquals(at(-12, 0), lines.getLast().end());
        assertTrue(lines.stream().allMatch(line -> line.start.distanceTo(line.end) == 1));
    }

    @Test void worldBorderAndDistantOffRoadTargetsDoNotExpandTheWholeRoute() {
        var nav = route(p(-29999999, 0), p(29999999, 0), p(-29999999, 0), p(29999999, 0));
        draw(nav, at(-29999999, 0));
        assertEquals(List.of(new Line(at(-29999999, 0), at(-29999951, 0))), lines);
        assertEquals(12, arrows.size());

        nav = route(p(0, 0), p(29999999, 0), p(-10, 0), p(0, 0));
        assertEquals(EXIT, nav.instruction());
        Vec3 player = new Vec3(0.75, 64, 0.5);
        draw(nav, player);
        assertFalse(lines.isEmpty());
        assertTrue(lines.size() <= 25);
        assertTrue(lines.stream().allMatch(line -> line.start.x >= player.x && line.end.x <= player.x + WorldPath.RANGE));
        assertEquals(12, arrows.size());
    }

    @Test void verticalAndSlopingSegmentsUseRecordedHeights() {
        var nav = route(p(0, 0), new Point(12, 78, 0), p(0, 0), new Point(0, 72, 0), new Point(12, 78, 0));
        draw(nav, at(0, 0));
        assertEquals(2, lines.size());
        assertEquals(new Vec3(0.5, 72, 0.5), lines.getFirst().end);
        assertEquals(lines.getFirst().end, lines.getLast().start);
        assertEquals(new Vec3(12.5, 78, 0.5), lines.getLast().end);
        assertTrue(arrows.stream().allMatch(arrow -> arrow.direction.y > 0));
    }

    @Test void arrivedAndDisconnectedRoutesDrawNothing() {
        var nav = route(p(0, 0), p(0, 10), p(0, 0), p(0, 10));
        nav.update(p(0, 10));
        assertEquals(ARRIVED, nav.instruction());
        draw(nav, at(0, 10));
        assertTrue(lines.isEmpty() && arrows.isEmpty());
        var empty = new Navigation(new RoadGraph(List.of()), p(0, 0), p(0, 10), "Goal");
        draw(empty, at(0, 0));
        assertTrue(lines.isEmpty() && arrows.isEmpty());
    }
}
