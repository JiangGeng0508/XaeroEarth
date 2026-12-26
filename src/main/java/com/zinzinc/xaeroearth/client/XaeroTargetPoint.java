package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.XaeroEarth;
import com.zinzinc.xaeroearth.model.Point;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.client.Minecraft;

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
    private static final String WORLD_CLASS = "xaero.common.minimap.waypoints.WaypointWorld";
    private static final String SUPPORT_CLASS = "xaero.map.mods.SupportMods";

    private Object waypoint;
    private Object waypointSet;

    void set(Point target, String name) {
        clear();
        try {
            Object session = invokeStatic(SESSION_CLASS, "getCurrentSession");
            if (session == null) return;
            Object manager = invoke(session, "getWaypointsManager");
            Object world = invoke(manager, "getCurrentWorld");
            if (manager == null || world == null) return;

            Object set = invoke(world, "getCurrentWaypointSet");
            Set<Object> existing = snapshot(set);
            Method create = Class.forName(manager.getClass().getName()).getMethod(
                    "createTemporaryWaypoints", Class.forName(WORLD_CLASS),
                    int.class, int.class, int.class, boolean.class, double.class);
            double coordinateScale = Minecraft.getInstance().level.dimensionType().coordinateScale();
            create.invoke(manager, world, target.x(), target.y(), target.z(), true, coordinateScale);

            Object selected = newestWaypoint(set, target, existing, coordinateScale, world, session);
            if (selected == null) return;
            invoke(selected, "setOneoffDestination", true);
            invoke(selected, "setTemporary", true);
            if (name != null && !name.isBlank()) invoke(selected, "setName", name);
            waypoint = selected;
            waypointSet = set;
            refreshWorldMapWaypoints();
        } catch (ClassNotFoundException ignored) {
            // Xaero's minimap is optional. XaeroEarth still works with World Map alone.
        } catch (LinkageError ignored) {
            // An incompatible or absent optional minimap must not prevent navigation.
        } catch (ReflectiveOperationException | RuntimeException error) {
            XaeroEarth.LOGGER.debug("Could not create Xaero navigation destination", error);
            waypoint = null;
            waypointSet = null;
        }
    }

    void clear() {
        if (waypoint == null || waypointSet == null) {
            waypoint = null;
            waypointSet = null;
            return;
        }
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

    private static Object newestWaypoint(Object set, Point target, Set<Object> existing, double coordinateScale,
                                         Object world, Object session) throws ReflectiveOperationException {
        if (set == null) return null;
        Object helper = invoke(session, "getDimensionHelper");
        double worldScale = ((Number) invoke(helper, "getDimCoordinateScale", world)).doubleValue();
        double factor = coordinateScale / worldScale;
        int expectedX = (int) Math.floor(target.x() * factor);
        int expectedZ = (int) Math.floor(target.z() * factor);
        Object best = null;
        long bestCreated = Long.MIN_VALUE;
        Object iterable = invoke(set, "getWaypoints");
        for (Object candidate : (Iterable<?>) iterable) {
            if (existing.contains(candidate)) continue;
            if (!Boolean.TRUE.equals(invoke(candidate, "isTemporary"))) continue;
            int x = ((Number) invoke(candidate, "getX")).intValue();
            int y = ((Number) invoke(candidate, "getY")).intValue();
            int z = ((Number) invoke(candidate, "getZ")).intValue();
            if (x != expectedX || z != expectedZ || y != target.y()) continue;
            long created = ((Number) invoke(candidate, "getCreatedAt")).longValue();
            if (created >= bestCreated) {
                best = candidate;
                bestCreated = created;
            }
        }
        return best;
    }

    private static Set<Object> snapshot(Object set) throws ReflectiveOperationException {
        Set<Object> existing = Collections.newSetFromMap(new IdentityHashMap<>());
        if (set == null) return existing;
        for (Object candidate : (Iterable<?>) invoke(set, "getWaypoints")) existing.add(candidate);
        return existing;
    }

    private static void refreshWorldMapWaypoints() throws ReflectiveOperationException {
        Class<?> support = Class.forName(SUPPORT_CLASS);
        Object minimap = support.getField("xaeroMinimap").get(null);
        if (minimap != null) invoke(minimap, "requestWaypointsRefresh");
    }

    private static Object invokeStatic(String className, String method, Object... args)
            throws ReflectiveOperationException {
        Class<?> type = Class.forName(className);
        return type.getMethod(method).invoke(null, args);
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
