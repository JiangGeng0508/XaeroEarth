package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.DrawnRoad;
import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.Point;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.lwjgl.glfw.GLFW;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

/** One unsaved polyline, scoped to the map screen and the dimension where drawing began. */
public final class RoadDrawing {
    private final Screen map;
    private final ClientAtlas atlas = ClientAtlas.current();
    private final List<Point> vertices = new ArrayList<>();
    private final Button undo, save, cancel;
    private boolean finished, held, dragged, full;
    private double lastX, lastY, length;
    private int samples;
    private String name = "";

    public RoadDrawing(Screen map, Point start) {
        this.map = map;
        undo = Button.builder(text("undo"), b -> undo()).size(46, 20).build();
        save = Button.builder(text("save_road"), b -> save()).size(66, 20).build();
        cancel = Button.builder(text("draw_cancel"), b -> cancel()).size(48, 20).build();
        append(start);
    }

    public boolean active(ResourceKey<Level> dim) {
        return !finished && dim != null && atlas != null && atlas == ClientAtlas.current()
                && atlas.dimension.equals(dim.location()) && atlas.canDraw();
    }

    static Point point(ClientAtlas atlas, int x, int y, int z) {
        if (Math.abs((long) x) > 30_000_000 || Math.abs((long) z) > 30_000_000) return null;
        // Xaero reports the top block, whereas tracks store the player's feet. Unexplored tiles use a sentinel.
        int feet = y >= -4096 && y < 4096 ? y + 1 : atlas.position().y();
        return new Point(x, feet, z);
    }

    private void append(Point point) {
        if (point == null) return;
        if (vertices.isEmpty()) {
            samples = 1;
        } else {
            Point previous = vertices.getLast();
            if (point.horizontalSquared(previous) == 0) return;
            int steps = DrawnRoad.steps(previous, point);
            if (vertices.size() >= DrawnRoad.MAX_VERTICES || samples + steps > Entry.MAX_POINTS) {
                full = true;
                return;
            }
            samples += steps;
            length += previous.distance(point);
        }
        full = false;
        vertices.add(point);
    }

    private void undo() {
        held = full = false;
        if (vertices.isEmpty()) return;
        Point removed = vertices.removeLast();
        if (vertices.isEmpty()) {
            length = samples = 0;
        } else {
            samples -= DrawnRoad.steps(vertices.getLast(), removed);
            length -= vertices.getLast().distance(removed);
        }
    }

    public boolean click(double x, double y, int button, int bx, int by, int bz) {
        if (button == 1) {
            undo();
            return true;
        }
        if (button != 0) return false;
        if (undo.mouseClicked(x, y, 0) || save.mouseClicked(x, y, 0) || cancel.mouseClicked(x, y, 0)) return true;
        if (overBar(x, y)) return true;
        if (map.getChildAt(x, y).isPresent()) return false;
        lastX = x;
        lastY = y;
        held = true;
        dragged = false;
        append(point(atlas, bx, by, bz));
        return true;
    }

    public void release(int x, int y, int z) {
        if (held && dragged && atlas == ClientAtlas.current()) append(point(atlas, x, y, z));
        held = false;
    }

    public boolean key(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> cancel();
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> save();
            case GLFW.GLFW_KEY_BACKSPACE -> undo();
            case GLFW.GLFW_KEY_Z -> {
                if (!Screen.hasControlDown()) return false;
                undo();
            }
            default -> { return false; }
        }
        return true;
    }

    private boolean overBar(double x, double y) {
        return Math.abs(x - map.width / 2) <= 142 && y <= 47;
    }

    void render(GuiGraphics g, MapProjection projection, int x, int y, int bx, int by, int bz, float delta) {
        Point cursor = overBar(x, y) || map.getChildAt(x, y).isPresent() ? null : point(atlas, bx, by, bz);
        if (cursor == null) held = false;
        if (held && Math.hypot(x - lastX, y - lastY) >= 4) {
            dragged = true;
            append(cursor);
            lastX = x;
            lastY = y;
        }
        var lines = new MapPaths(g, projection);
        lines.path(vertices, 5, MapPaths.OUTLINE);
        lines.path(vertices, 3, 0xff64ffe0);
        if (!vertices.isEmpty() && cursor != null) {
            lines.path(List.of(vertices.getLast(), cursor), 2, 0xffe3fff9);
        }
        for (Point p : vertices) lines.marker(p, p == vertices.getFirst() ? 0xffffc462 : 0xff64ffe0);
        lines.flush();
        int cx = map.width / 2;
        var font = Minecraft.getInstance().font;
        g.fill(cx - 142, 4, cx + 142, 47, 0xf0102533);
        g.drawString(font, text("draw_stats", vertices.size(), (int) length), cx - 136, 14, 0xff64ffe0);
        g.drawCenteredString(font, text(full ? "draw_limit" : "draw_help"), cx, 33,
                full ? 0xffffad81 : 0xffe3fff9);
        undo.active = !vertices.isEmpty();
        save.active = vertices.size() > 1;
        undo.setPosition(cx - 32, 8);
        save.setPosition(cx + 17, 8);
        cancel.setPosition(cx + 86, 8);
        undo.render(g, x, y, delta);
        save.render(g, x, y, delta);
        cancel.render(g, x, y, delta);
    }

    private void cancel() {
        held = false;
        if (vertices.size() < 2) finished = true;
        else Minecraft.getInstance().setScreen(new ConfirmScreen(yes -> {
            finished = yes;
            Minecraft.getInstance().setScreen(atlas == ClientAtlas.current() ? map : null);
        }, text("draw_discard"), text("draw_stats", vertices.size(), (int) length)));
    }

    private void save() {
        held = false;
        if (vertices.size() > 1) Minecraft.getInstance().setScreen(new NameScreen());
    }

    private final class NameScreen extends Screen {
        private boolean failed;

        NameScreen() { super(text("save_road")); }

        @Override protected void init() {
            int left = width / 2 - 120, top = height / 2;
            var input = new EditBox(font, left, top - 13, 240, 18, text("name_hint"));
            input.setMaxLength(Entry.NAME_LENGTH);
            input.setHint(text("name_hint"));
            input.setValue(name);
            input.setResponder(value -> name = value);
            setInitialFocus(addRenderableWidget(input));
            addRenderableWidget(Button.builder(text("back"), b -> onClose()).bounds(left, top + 25, 86, 20).build());
            addRenderableWidget(Button.builder(text(atlas.shared ? "draw_share" : "save_local"), b -> submit())
                    .bounds(left + 92, top + 25, 148, 20).build());
        }

        private void submit() {
            Point start = vertices.getFirst();
            String label = Entry.clean(name);
            if (label.isEmpty()) label = text("road").getString() + " " + start.x() + ", " + start.z();
            if (atlas.saveDrawing(label, vertices)) {
                finished = true;
                onClose();
            } else failed = true;
        }

        @Override public void renderBackground(GuiGraphics g, int x, int y, float delta) {
            int cx = width / 2, cy = height / 2;
            g.fill(0, 0, width, height, 0x9907101b);
            g.fill(cx - 134, cy - 51, cx + 134, cy + 56, 0xf4102533);
            g.drawCenteredString(font, title, cx, cy - 37, 0xffe8fbff);
            g.drawCenteredString(font, failed ? text("invalid_road") : text("draw_stats", vertices.size(), (int) length),
                    cx, cy + 11, failed ? 0xffffad81 : 0xff64ffe0);
        }

        @Override public boolean keyPressed(int key, int scan, int mods) {
            if (key != GLFW.GLFW_KEY_ENTER && key != GLFW.GLFW_KEY_KP_ENTER) return super.keyPressed(key, scan, mods);
            submit();
            return true;
        }

        @Override public void onClose() { minecraft.setScreen(atlas == ClientAtlas.current() ? map : null); }
        @Override public boolean isPauseScreen() { return false; }
    }
}
