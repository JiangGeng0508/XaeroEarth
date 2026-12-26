package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.XaeroEarth;
import com.zinzinc.xaeroearth.model.Point;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Optional bridge to Xaero's minimap destination waypoint.
 *
 * Xaero's minimap is optional for XaeroEarth, so this class deliberately uses
 * reflection. Xaero's own temporary-waypoint API handles dimension scaling and
 * waypoint storage. The created waypoint is then promoted to a one-off
 * destination, which lets Xaero remove it when the player reaches it.
 */
final class XaeroTargetPoint {
    private static final String SESSION_CLASS = "xaero.common.XaeroMinimapSession";
    private static final String SUPPORT_CLASS = "xaero.map.mods.SupportMods";

    private Object waypoint;
    private Object waypointSet;

    void set(Point target, String name) {
        clear();
        try {
            Object session = Class.forName(SESSION_CLASS).getMethod("getCurrentSession").invoke(null);
            if (session == null) return;
            Object manager = invoke(session, "getWaypointsManager");
            if (manager != null) create(manager, target, name);
            if (waypoint != null) refreshWorldMapWaypoints();
        } catch (ClassNotFoundException ignored) {
            // Xaero's minimap is optional. XaeroEarth still works with World Map alone.
        } catch (LinkageError ignored) {
            // An incompatible or absent optional minimap must not prevent navigation.
        } catch (ReflectiveOperationException | RuntimeException error) {
            XaeroEarth.LOGGER.debug("Could not create Xaero navigation destination", error);
        }
    }

    void create(Object manager, Point target, String name) throws ReflectiveOperationException {
        Object world = invoke(manager, "getCurrentWorld");
        if (world == null) return;
        Object set = invoke(world, "getCurrentWaypointSet");
        if (set == null) return;

        // Xaero synchronously inserts one temporary waypoint (at either end) and scales
        // its coordinates itself. Identify it by identity, even if the user has a duplicate.
        Set<Object> existing = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object point : (Iterable<?>) invoke(set, "getWaypoints")) existing.add(point);
        invoke(manager, "createTemporaryWaypoints", world, target.x(), target.y(), target.z(), true);
        for (Object point : (Iterable<?>) invoke(set, "getWaypoints")) {
            if (existing.contains(point)) continue;
            // Keep the handles even if promotion, naming or map refresh fails.
            waypointSet = set;
            waypoint = point;
            invoke(point, "setOneoffDestination", true);
            if (name != null && !name.isBlank()) invoke(point, "setName", name);
            return;
        }
    }

    void clear() {
        if (waypoint == null) return;
        try {
            invoke(waypointSet, "remove", waypoint);
            refreshWorldMapWaypoints();
        } catch (LinkageError ignored) {
            // An incompatible or absent optional minimap must not prevent navigation.
        } catch (ReflectiveOperationException | RuntimeException error) {
            XaeroEarth.LOGGER.debug("Could not remove Xaero navigation destination", error);
        } finally {
            waypoint = null;
            waypointSet = null;
        }
    }

    private static void refreshWorldMapWaypoints() throws ReflectiveOperationException {
        Class<?> support = Class.forName(SUPPORT_CLASS);
        Object minimap = support.getField("xaeroMinimap").get(null);
        if (minimap != null) invoke(minimap, "requestWaypointsRefresh");
    }

    private static Object invoke(Object receiver, String method, Object... args)
            throws ReflectiveOperationException {
        Method match = null;
        for (Method candidate : receiver.getClass().getMethods()) {
            if (!candidate.getName().equals(method) || candidate.getParameterCount() != args.length) continue;
            boolean compatible = true;
            for (int i = 0; i < args.length; i++) {
                if (args[i] != null && !compatible(candidate.getParameterTypes()[i], args[i].getClass())) {
                    compatible = false;
                    break;
                }
            }
            if (compatible) {
                match = candidate;
                break;
            }
        }
        if (match == null) throw new NoSuchMethodException(receiver.getClass().getName() + "." + method);
        return match.invoke(receiver, args);
    }

    private static boolean compatible(Class<?> parameter, Class<?> argument) {
        if (parameter.isAssignableFrom(argument)) return true;
        return parameter == boolean.class && argument == Boolean.class
                || parameter == int.class && argument == Integer.class
                || parameter == long.class && argument == Long.class
                || parameter == double.class && argument == Double.class
                || parameter == float.class && argument == Float.class
                || parameter == short.class && argument == Short.class
                || parameter == byte.class && argument == Byte.class
                || parameter == char.class && argument == Character.class;
    }
}
