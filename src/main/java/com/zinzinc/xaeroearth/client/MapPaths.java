package com.zinzinc.xaeroearth.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.Navigation;
import com.zinzinc.xaeroearth.model.Point;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** Shared road, recording and route layers for the world map and minimap. */
final class MapPaths {
    static final int ROAD = 0xffffc462;
    private static final int ROUTE = 0xff3ae4ff;
    static final int OUTLINE = 0xff102439;
    private final GuiGraphics graphics;
    private final MapProjection map;
    private final float strokeScale;
    private VertexConsumer buffer;

    MapPaths(GuiGraphics graphics, MapProjection map) {
        this.graphics = graphics;
        this.map = map;
        strokeScale = strokeScale(graphics.pose().last().pose());
    }

    static float strokeScale(Matrix4f pose) {
        // Xaero's minimap uses framebuffer pixels. Undo its pose scale for GUI-width strokes
        // without changing the projected block positions or the minimap's own player marker.
        return (float) (1 / Math.hypot(pose.m00(), pose.m01()));
    }

    void draw(ClientAtlas atlas, Entry highlight) {
        double radius = map.radiusInBlocks();
        var sections = atlas.roadSections();
        // Outline every road before drawing the fills so junctions stay continuous.
        roads(sections, radius, 1.5f, OUTLINE);
        roads(sections, radius, 0, ROAD);
        if (highlight != null && !highlight.panorama()) {
            path(highlight.points(), highlight.roadWidth().stroke() + 0.8f, 0xfffff1bd);
        }
        if (atlas.track != null) path(atlas.track.points(), atlas.track.roadWidth().stroke() + 0.8f, 0xffff704e);
        var nav = atlas.navigation;
        if (nav == null) return;
        if (nav.instruction() == Navigation.Instruction.EXIT) {
            connector(atlas.position(), nav.destination());
        } else {
            var ahead = nav.roadAhead();
            if (ahead.isEmpty()) return;
            path(ahead, nav.roadStart(), 5, OUTLINE);
            path(ahead, nav.roadStart(), 3.5f, ROUTE);
            if (nav.instruction() == Navigation.Instruction.JOIN) connector(atlas.position(), nav.roadStart());
            connector(ahead.getLast(), nav.destination());
        }
    }

    void flush() {
        if (buffer != null) graphics.flush();
    }

    void marker(Point point, int color) {
        double x = map.x(point), y = map.y(point);
        if (Math.abs(x - map.centerX()) > map.halfWidth() || Math.abs(y - map.centerY()) > map.halfHeight()) return;
        square((float) x, (float) y, 3, OUTLINE);
        square((float) x, (float) y, 2, color);
    }

    private void square(float x, float y, float r, int color) {
        Matrix4f pose = graphics.pose().last().pose();
        if (buffer == null) buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        buffer.addVertex(pose, x - r, y + r, 0).setColor(color);
        buffer.addVertex(pose, x + r, y + r, 0).setColor(color);
        buffer.addVertex(pose, x + r, y - r, 0).setColor(color);
        buffer.addVertex(pose, x - r, y - r, 0).setColor(color);
    }

    private void roads(List<RoadSection> sections, double radius, float extraWidth, int color) {
        for (var section : sections) {
            if (section.intersects(map.cameraX(), map.cameraZ(), radius)) {
                path(section.points(), section.stroke() + extraWidth, color);
            }
        }
    }

    void path(List<Point> points, float width, int color) {
        if (points.isEmpty()) return;
        path(points, points.getFirst(), width, color);
    }

    private void path(List<Point> points, Point first, float width, int color) {
        if (points.size() < 2) return;
        width *= strokeScale;
        double x = map.x(first), y = map.y(first);
        for (int i = 1; i < points.size(); i++) {
            Point point = points.get(i);
            double nextX = map.x(point), nextY = map.y(point);
            var line = map.clip(x, y, nextX, nextY, width);
            if (line != null) quad(line.x1(), line.y1(), line.x2(), line.y2(), width, color);
            x = nextX;
            y = nextY;
        }
    }

    private void connector(Point a, Point b) {
        // Clip before dashing so even a distant off-road destination has short, distinct dashes.
        float width = 2 * strokeScale;
        var line = map.clip(map.x(a), map.y(a), map.x(b), map.y(b), width);
        if (line == null) return;
        double x = line.x1(), y = line.y1(), dx = line.x2() - x, dy = line.y2() - y;
        int count = (int) Math.ceil(Math.hypot(dx, dy) / (7 * strokeScale));
        for (int i = 0; i < count; i++) {
            double start = (double) i / count, end = (i + 0.55) / count;
            quad(x + start * dx, y + start * dy, x + end * dx, y + end * dy, width, ROUTE);
        }
    }

    void direction(Point origin, Point target, float scale) {
        // A fixed-size chevron stays clear of Xaero's player marker even at low zoom.
        double dx = map.x(target) - map.x(origin), dy = map.y(target) - map.y(origin);
        double length = Math.hypot(dx, dy);
        if (length == 0) return;
        double size = Math.min(Math.min(map.halfWidth(), map.halfHeight()) / 30, scale * 0.5);
        double u = dx / length * size, v = dy / length * size;
        chevron(u, v, 5 * size, OUTLINE);
        chevron(u, v, 2.5 * size, 0xffffffff);
    }

    private void chevron(double u, double v, double width, int color) {
        quad(20 * u + 5 * v, 20 * v - 5 * u, 26 * u, 26 * v, width, color);
        quad(20 * u - 5 * v, 20 * v + 5 * u, 26 * u, 26 * v, width, color);
    }

    private void quad(double x1, double y1, double x2, double y2, double width, int color) {
        double dx = x2 - x1, dy = y2 - y1;
        double length = Math.hypot(dx, dy);
        if (length == 0) return;
        double u = dx * width / (2 * length), v = dy * width / (2 * length);
        Matrix4f pose = graphics.pose().last().pose();
        if (buffer == null) buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        buffer.addVertex(pose, (float) (x1 - u - v), (float) (y1 - v + u), 0).setColor(color);
        buffer.addVertex(pose, (float) (x2 + u - v), (float) (y2 + v + u), 0).setColor(color);
        buffer.addVertex(pose, (float) (x2 + u + v), (float) (y2 + v - u), 0).setColor(color);
        buffer.addVertex(pose, (float) (x1 - u + v), (float) (y1 - v - u), 0).setColor(color);
    }
}
