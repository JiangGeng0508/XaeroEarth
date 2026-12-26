package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.Point;
import com.zinzinc.xaeroearth.model.RoadWidth;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MapProjectionTest {
    private static final double EPSILON = 1e-7;

    @Test void northUpUsesBlockCentersAndTheMapZoom() {
        var map = new MinimapView(1, 0, 2, 50, 50, false, 1).projection(400.25, -120.5);
        var point = new Point(405, 64, -124);
        assertEquals(10.5, map.x(point), EPSILON);
        assertEquals(-6, map.y(point), EPSILON);
    }

    @Test void facingEastRotatesEastUpAndSouthRight() {
        var map = new MinimapView(0, -1, 0.5, 60, 60, true, 1).projection(3.5, 1.5);
        var east = new Point(13, 64, 1);
        var south = new Point(3, 64, 11);
        assertEquals(0, map.x(east), EPSILON);
        assertEquals(-5, map.y(east), EPSILON);
        assertEquals(5, map.x(south), EPSILON);
        assertEquals(0, map.y(south), EPSILON);
    }

    @Test void squareClipsCrossingsInBothDirectionsAndRejectsExteriorSegments() {
        var map = new MapProjection(0, 0, 1, 0, 30, 20, 30, 20, false);
        var horizontal = map.clip(-100, 10, 80, 10, 0);
        assertEquals(0, horizontal.x1(), EPSILON);
        assertEquals(60, horizontal.x2(), EPSILON);
        assertEquals(10, horizontal.y2(), EPSILON);
        var vertical = map.clip(20, 100, 20, -100, 2);
        assertEquals(40 - Math.sqrt(2), vertical.y1(), EPSILON);
        assertEquals(Math.sqrt(2), vertical.y2(), EPSILON);
        assertNull(map.clip(-5, 3, -4, 40, 2));
        assertNull(map.clip(-10, 2, 2, -10, 0));
        assertNull(map.clip(10, 10, 10, 10, 1));
    }

    @Test void circleClipsLongOffRoadLegsWithoutDrawingThroughCorners() {
        var map = new MinimapView(1, 0, 1, 50, 50, true, 1).projection(0, 0);
        var crossing = map.clip(-80, 30, 80, 30, 0);
        assertEquals(-40, crossing.x1(), EPSILON);
        assertEquals(40, crossing.x2(), EPSILON);
        var exit = map.clip(0, 0, 30_000_000, -30_000_000, 2);
        assertEquals(50 - Math.sqrt(2), Math.hypot(exit.x2(), exit.y2()), EPSILON);
        assertEquals(-exit.x2(), exit.y2(), EPSILON);
        assertNull(map.clip(40, 40, 45, 49, 2));
        assertNull(map.clip(0, -49, 0, -80, 2));
    }

    @Test void coarseBoundsPreserveCrossingsAndEverySegmentAtSectionBoundaries() {
        var points = IntStream.rangeClosed(0, 130).mapToObj(i -> new Point(i, 64, i % 4)).toList();
        var road = Entry.create(UUID.randomUUID(), "Dev", "Road", points);
        var photo = Entry.create(UUID.randomUUID(), "Dev", "Photo", List.of(points.getFirst()));
        var sections = RoadSection.split(List.of(photo, road));
        assertEquals(3, sections.size());
        assertEquals(points.size() - 1, sections.stream().mapToInt(s -> s.points().size() - 1).sum());
        assertEquals(sections.getFirst().points().getLast(), sections.get(1).points().getFirst());
        assertTrue(sections.getFirst().intersects(10, 0, 1));
        assertFalse(sections.getLast().intersects(10, 0, 1));
        assertFalse(sections.getFirst().intersects(10, 5, 1));
        assertTrue(sections.get(1).intersects(64.5, 0.5, 0));
    }

    @Test void rotatedSquareIncludesItsCornersWhenSkippingDistantRoads() {
        var map = new MinimapView(0.6, 0.8, 2, 40, 40, false, 1).projection(0, 0);
        assertEquals(Math.hypot(20, 20), map.radiusInBlocks(), EPSILON);
        var circle = new MinimapView(0.6, 0.8, 2, 40, 40, true, 1).projection(0, 0);
        assertEquals(20, circle.radiusInBlocks(), EPSILON);
    }

    @Test void everySectionKeepsItsOwnRoadWidthOnBothMaps() {
        var points = IntStream.rangeClosed(0, 80).mapToObj(i -> new Point(i, 64, 0)).toList();
        var roads = java.util.Arrays.stream(RoadWidth.values())
                .map(width -> Entry.create(UUID.randomUUID(), "Dev", "Road", points, width)).toList();
        var sections = RoadSection.split(roads);
        assertEquals(List.of(1f, 1f, 1.7f, 1.7f, 3.4f, 3.4f), sections.stream().map(RoadSection::stroke).toList());
    }

    @Test void minimapPoseDoesNotShrinkRoadsOrRecordingsRelativeToTheWorldMap() {
        for (int scale : new int[]{1, 2, 3, 4}) {
            var pose = new Matrix4f().translate(48, 48, 0).scale(1f / scale, 1f / scale, 1);
            for (RoadWidth width : RoadWidth.values()) {
                for (float extra : new float[]{0, 0.8f, 1.5f}) {
                    float stroke = width.stroke() + extra;
                    assertEquals(stroke, stroke * MapPaths.strokeScale(pose) * pose.m00(), 1e-5);
                }
            }
        }
    }
}
