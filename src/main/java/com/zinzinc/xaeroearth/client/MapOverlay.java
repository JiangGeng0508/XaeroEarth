package com.zinzinc.xaeroearth.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.zinzinc.xaeroearth.model.MapPick;
import com.zinzinc.xaeroearth.model.Navigation;
import com.zinzinc.xaeroearth.model.Point;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import xaero.map.gui.IRightClickableElement;
import xaero.map.gui.dropdown.rightclick.RightClickOption;

public final class MapOverlay {
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath("xaeroearth", "textures/gui/atlas.png");
    private static final int ROAD = 0xffffc462;
    private static final int ROUTE = 0xff3ae4ff;
    private static final int PIN = 0xff65ffe1;
    private static final int OUTLINE = 0xff102439;
    private final GuiGraphics graphics;
    private final double centerX, centerY, cameraX, cameraZ, scale;

    private MapOverlay(GuiGraphics graphics, double cameraX, double cameraZ, double pixelsPerBlock) {
        this.graphics = graphics;
        this.cameraX = cameraX;
        this.cameraZ = cameraZ;
        // Xaero stores zoom and the camera center in framebuffer pixels. GuiGraphics uses GUI units.
        var window = Minecraft.getInstance().getWindow();
        this.scale = pixelsPerBlock / window.getGuiScale();
        this.centerX = (window.getWidth() / 2) / window.getGuiScale();
        this.centerY = (window.getHeight() / 2) / window.getGuiScale();
    }

    private float x(Point p) { return (float) (centerX + (p.x() + 0.5 - cameraX) * scale); }
    private float y(Point p) { return (float) (centerY + (p.z() + 0.5 - cameraZ) * scale); }

    private static boolean matches(ClientAtlas atlas, ResourceKey<Level> dim) {
        return atlas != null && dim != null && atlas.dimension.equals(dim.location());
    }

    /** Use the free toolbar slot between Xaero's coordinate jump and dimension switch. */
    public static Button atlasButton(Screen parent, Button dimension) {
        var label = ClientAtlas.text("toolbar");
        var builder = Button.builder(label, b -> {
            ClientAtlas atlas = ClientAtlas.current();
            if (atlas != null) atlas.open(parent);
        }).bounds(dimension.getX(), dimension.getY() - dimension.getHeight(), dimension.getWidth(), dimension.getHeight());
        var button = new Button(builder) {
            @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float delta) {
                int x = getX() + (getWidth() - 16) / 2;
                int y = getY() + (getHeight() - 16) / 2 - (isHovered() ? 1 : 0);
                if (isFocused()) g.fill(x, y, x + 16, y + 16, 0x55ffffff);
                g.blit(ICON, x, y, 0, 0, 16, 16, 16, 16);
            }
        };
        button.setTooltip(Tooltip.create(label));
        return button;
    }

    public static void options(IRightClickableElement map, List<RightClickOption> options, ResourceKey<Level> dim,
                               int x, int y, int z, double scale) {
        ClientAtlas atlas = ClientAtlas.current();
        if (!matches(atlas, dim)) return;
        var pick = pick(atlas, x, y, z, scale);
        if (pick != null) {
            if (pick.entry().panorama()) add(map, options, "view", parent -> atlas.view(parent, pick.entry()));
            add(map, options, pick.entry().panorama() ? "navigate_photo" : "navigate_road",
                    parent -> atlas.navigate(pick.point(), pick.entry().name()));
        }
        add(map, options, "navigate_here", parent -> atlas.navigateMap(x, y, z));
    }

    private static MapPick pick(ClientAtlas atlas, int x, int y, int z, double scale) {
        int height = Math.abs((long) y) <= 4096 ? y : atlas.position().y();
        return MapPick.at(atlas.entries(), x, height, z, scale / Minecraft.getInstance().getWindow().getGuiScale());
    }

    private static void add(IRightClickableElement map, List<RightClickOption> options, String key, Consumer<Screen> action) {
        options.add(new RightClickOption("xaeroearth." + key, Style.EMPTY.withColor(PIN & 0xffffff), options.size(), map) {
            @Override public void onAction(Screen screen) { action.accept(screen); }
        });
    }

    public static void render(GuiGraphics g, ResourceKey<Level> dim, double cameraX, double cameraZ,
                              double scale, int mouseX, int mouseY, int blockX, int blockY, int blockZ) {
        ClientAtlas atlas = ClientAtlas.current();
        if (!matches(atlas, dim) || scale <= 0) return;
        var map = new MapOverlay(g, cameraX, cameraZ, scale);
        var hover = pick(atlas, blockX, blockY, blockZ, scale);
        g.pose().pushPose();
        g.pose().translate(0, 0, -2);
        for (var entry : atlas.entries()) if (!entry.panorama()) map.path(entry.points(), 3.2f, OUTLINE);
        for (var entry : atlas.entries()) if (!entry.panorama()) map.path(entry.points(), 1.7f, ROAD);
        if (hover != null && !hover.entry().panorama()) map.path(hover.entry().points(), 2.5f, 0xfffff1bd);
        if (atlas.track != null) map.path(atlas.track.points(), 2.5f, 0xffff704e);
        if (atlas.navigation != null && atlas.navigation.instruction() == Navigation.Instruction.EXIT) {
            map.connector(atlas.position(), atlas.navigation.destination());
        } else if (atlas.navigation != null && !atlas.navigation.roadAhead().isEmpty()) {
            var path = atlas.navigation.roadAhead();
            map.path(path, 5, OUTLINE);
            map.path(path, 3.5f, ROUTE);
            map.connector(atlas.position(), path.getFirst());
            map.connector(path.getLast(), atlas.navigation.destination());
        }
        g.flush();
        for (var entry : atlas.entries()) {
            if (!entry.panorama()) continue;
            int px = Math.round(map.x(entry.first())), py = Math.round(map.y(entry.first()));
            if (px < -6 || py < -6 || px > g.guiWidth() + 6 || py > g.guiHeight() + 6) continue;
            boolean selected = hover != null && hover.entry() == entry;
            g.fill(px - 6, py - 5, px + 6, py + 5, OUTLINE);
            g.fill(px - 3, py - 6, px + 2, py - 4, OUTLINE);
            g.fill(px - 5, py - 4, px + 5, py + 4, selected ? 0xffffffff : PIN);
            g.fill(px - 2, py - 2, px + 2, py + 2, OUTLINE);
        }
        if (atlas.navigation != null) {
            int px = Math.round(map.x(atlas.navigation.destination())), py = Math.round(map.y(atlas.navigation.destination()));
            g.fill(px - 1, py - 12, px + 1, py + 1, OUTLINE);
            g.fill(px, py - 12, px + 9, py - 6, 0xffff5267);
        }
        if (hover != null) {
            var font = Minecraft.getInstance().font;
            String label = font.plainSubstrByWidth(hover.entry().name() + " · " + hover.point().coords(), g.guiWidth() - 32);
            int tx = Math.min(mouseX + 10, g.guiWidth() - font.width(label) - 6);
            int ty = Math.max(3, mouseY - 17);
            g.fill(tx - 3, ty - 3, tx + font.width(label) + 3, ty + 11, OUTLINE);
            g.drawString(font, label, tx, ty, hover.entry().panorama() ? PIN : ROAD);
        }
        g.pose().popPose();
    }

    private void path(List<Point> points, float width, int color) {
        for (int i = 1; i < points.size(); i++) {
            Point a = points.get(i - 1), b = points.get(i);
            line(x(a), y(a), x(b), y(b), width, color);
        }
    }

    private void connector(Point a, Point b) {
        float x = x(a), y = y(a), dx = x(b) - x, dy = y(b) - y;
        double distance = Math.hypot(dx, dy);
        if (distance < 1) return;
        // Restrict the number of dashes even when zoomed in on a long off-road leg.
        int count = Math.min(512, (int) Math.ceil(distance / 7));
        for (int i = 0; i < count; i++) {
            float t = (float) i / count, end = (i + 0.55f) / count;
            line(x + t * dx, y + t * dy, x + end * dx, y + end * dy, 2, ROUTE);
        }
    }

    private void line(float x1, float y1, float x2, float y2, float width, int color) {
        if (Math.max(x1, x2) < -4 || Math.max(y1, y2) < -4 || Math.min(x1, x2) > graphics.guiWidth() + 4
                || Math.min(y1, y2) > graphics.guiHeight() + 4) return;
        float dx = x2 - x1, dy = y2 - y1;
        float length = (float) Math.hypot(dx, dy);
        if (length == 0) return;
        float u = dx * width / (2 * length), v = dy * width / (2 * length);
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        buffer.addVertex(pose, x1 - u - v, y1 - v + u, 0).setColor(color);
        buffer.addVertex(pose, x2 + u - v, y2 + v + u, 0).setColor(color);
        buffer.addVertex(pose, x2 + u + v, y2 + v - u, 0).setColor(color);
        buffer.addVertex(pose, x1 - u + v, y1 - v - u, 0).setColor(color);
    }
}
