package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.DrawnRoad;
import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.Point;
import com.zinzinc.xaeroearth.model.RoadWidth;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.lwjgl.glfw.GLFW;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

/** One unsaved polyline, scoped to the map screen and the dimension where drawing began. */
public final class RoadDrawing {
    private static final int BAR_WIDTH = 280;
    private final Screen map;
    private final ClientAtlas atlas = ClientAtlas.current();
    private final List<Point> vertices = new ArrayList<>();
    private final Button undo, save, cancel;
    private boolean finished, held, dragged, full;
    private double lastX, lastY, length;
    private int samples;
    private String name = "";
    private RoadWidth roadWidth = RoadWidth.STANDARD;

    public RoadDrawing(Screen map, Point start) {
        this.map = map;
        undo = Button.builder(text("undo"), b -> undo()).size(46, 20).build();
        save = Button.builder(text("save_road"), b -> save(GLFW.GLFW_KEY_UNKNOWN)).size(66, 20).build();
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
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> save(key);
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
        return Math.abs(x - map.width / 2) <= BAR_WIDTH / 2 && y <= 47;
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
        float stroke = roadWidth.stroke() + 1.3f;
        lines.path(vertices, stroke + 2, MapPaths.OUTLINE);
        lines.path(vertices, stroke, 0xff64ffe0);
        if (!vertices.isEmpty() && cursor != null) {
            lines.path(List.of(vertices.getLast(), cursor), stroke - 1, 0xffe3fff9);
        }
        for (Point p : vertices) lines.marker(p, p == vertices.getFirst() ? 0xffffc462 : 0xff64ffe0);
        lines.flush();
        int cx = map.width / 2;
        var font = Minecraft.getInstance().font;
        AtlasUi.panel(g, cx - BAR_WIDTH / 2, 4, BAR_WIDTH, 43);
        g.drawString(font, text("draw_stats", vertices.size(), (int) length), cx - 134, 14, MapPaths.ROAD);
        g.drawCenteredString(font, text(full ? "draw_limit" : "draw_help"), cx, 33,
                full ? AtlasUi.WARNING : AtlasUi.TEXT);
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

    private void save(int openingKey) {
        held = false;
        if (vertices.size() > 1) Minecraft.getInstance().setScreen(new NameScreen(openingKey, atlas.shared));
    }

    class NameScreen extends Screen {
        private final Button back, confirm;
        private CycleButton<RoadWidth> widthButton;
        private EditBox input;
        private int openingKey;
        private boolean failed;

        NameScreen(int openingKey, boolean shared) {
            super(text("save_road"));
            this.openingKey = openingKey;
            back = Button.builder(text("back"), b -> onClose()).size(86, 20).build();
            confirm = Button.builder(text(shared ? "draw_share" : "save_local"), b -> submit()).size(148, 20).build();
        }

        @Override protected void init() {
            input = addRenderableWidget(new EditBox(font, 240, 18, text("name_hint")));
            input.setMaxLength(Entry.NAME_LENGTH);
            input.setHint(text("name_hint").copy().withStyle(ChatFormatting.GRAY));
            input.setValue(name);
            input.setResponder(value -> name = value);
            addRenderableWidget(back);
            addRenderableWidget(confirm);
            widthButton = addRenderableWidget(AtlasUi.widthButton(240, roadWidth, value -> roadWidth = value));
            repositionElements();
        }

        @Override protected void setInitialFocus() { setInitialFocus(input); }

        @Override protected void repositionElements() {
            int left = width / 2 - 120, top = height / 2;
            input.setPosition(left, top - 39);
            widthButton.setPosition(left, top - 15);
            back.setPosition(left, top + 25);
            confirm.setPosition(left + 92, top + 25);
        }

        void submit() {
            if (minecraft.screen != this) return;
            Point start = vertices.getFirst();
            String label = Entry.clean(name);
            if (label.isEmpty()) label = text("road").getString() + " " + start.x() + ", " + start.z();
            if (atlas.saveDrawing(label, vertices, roadWidth)) {
                finished = true;
                onClose();
            } else failed = true;
        }

        @Override public void renderBackground(GuiGraphics g, int x, int y, float delta) {
            super.renderBackground(g, x, y, delta);
            AtlasUi.dimWorld(g);
            int cx = width / 2, cy = height / 2;
            g.drawCenteredString(font, title, cx, cy - 59, AtlasUi.TEXT);
            g.drawCenteredString(font, failed ? text("invalid_road") : text("draw_stats", vertices.size(), (int) length),
                    cx, cy + 11, failed ? AtlasUi.WARNING : MapPaths.ROAD);
        }

        @Override public boolean keyPressed(int key, int scan, int mods) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                // Holding Enter on the map must not also confirm sharing the drawing.
                if (key == openingKey) return true;
                if (getFocused() == input && confirm.active && confirm.visible) {
                    submit();
                    return true;
                }
            }
            return super.keyPressed(key, scan, mods);
        }

        @Override public boolean keyReleased(int key, int scan, int mods) {
            if (key == GLFW.GLFW_KEY_UNKNOWN || key != openingKey) return super.keyReleased(key, scan, mods);
            openingKey = GLFW.GLFW_KEY_UNKNOWN;
            return true;
        }

        @Override public void onClose() {
            if (minecraft.screen == this) minecraft.setScreen(atlas == ClientAtlas.current() ? map : null);
        }

        @Override public boolean isPauseScreen() { return false; }
    }
}
