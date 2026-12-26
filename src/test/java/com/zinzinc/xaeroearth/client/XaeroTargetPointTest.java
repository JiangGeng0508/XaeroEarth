package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Point;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class XaeroTargetPointTest {
    private static final Point GOAL = new Point(-80, 65, 32);
    private final XaeroTargetPoint target = new XaeroTargetPoint();
    private final Manager manager = new Manager();

    // Model the optional minimap API, including a scaled world and user-defined insertion order.
    static class Manager {
        World world = new World();
        boolean enabled = true;
        boolean prepend;

        public World getCurrentWorld() { return world; }
        public void createTemporaryWaypoints(World world, int x, int y, int z, boolean includeY) {
            if (!enabled) return;
            var point = new Waypoint(new Point(x / 8, includeY ? y : 0, z / 8));
            world.points.add(prepend ? 0 : world.points.size(), point);
        }
    }

    static class World {
        final List<Waypoint> points = new ArrayList<>();
        public World getCurrentWaypointSet() { return this; }
        public Iterable<Waypoint> getWaypoints() { return points; }
        public void remove(Waypoint point) { points.remove(point); }
    }

    static class Waypoint {
        final Point position;
        boolean destination;
        String name;
        Waypoint(Point position) { this.position = position; }
        public void setOneoffDestination(boolean value) { destination = value; }
        public void setName(String name) {
            if (name.length() > 10) throw new IllegalArgumentException();
            this.name = name;
        }
    }

    @Test void clearsOnlyTheNewPointEvenWithADuplicateAndAfterChangingWorlds() throws Exception {
        for (boolean prepend : List.of(false, true)) {
            manager.prepend = prepend;
            World original = manager.world;
            var saved = new Waypoint(new Point(-10, 65, 4));
            original.points.add(saved);
            target.create(manager, GOAL, "Goal");
            assertEquals(2, original.points.size());
            var created = original.points.get(prepend ? 0 : 1);
            assertEquals(saved.position, created.position);
            assertTrue(created.destination);
            assertEquals("Goal", created.name);
            assertFalse(saved.destination);
            manager.world = new World();
            target.clear();
            target.clear();
            assertEquals(List.of(saved), original.points);
        }
    }

    @Test void aNamingFailureDoesNotOrphanTheNewWaypoint() {
        assertThrows(ReflectiveOperationException.class, () -> target.create(manager, GOAL, "Too long a name"));
        assertEquals(1, manager.world.points.size());
        target.clear();
        assertTrue(manager.world.points.isEmpty());
    }

    @Test void disabledWaypointsAndAutomaticRemovalLeaveExistingPointsAlone() throws Exception {
        var saved = new Waypoint(GOAL);
        manager.world.points.add(saved);
        manager.enabled = false;
        target.create(manager, GOAL, "Disabled");
        target.clear();
        assertFalse(saved.destination);
        manager.enabled = true;
        target.create(manager, GOAL, "Goal");
        manager.world.points.removeLast();
        target.clear();
        assertEquals(List.of(saved), manager.world.points);
    }
}
