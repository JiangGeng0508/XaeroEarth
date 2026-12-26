package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.MapPick;
import com.zinzinc.xaeroearth.model.Point;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import xaero.map.gui.IRightClickableElement;
import xaero.map.gui.dropdown.rightclick.RightClickOption;

import static com.zinzinc.xaeroearth.client.MapPaths.OUTLINE;
import static com.zinzinc.xaeroearth.client.MapPaths.ROAD;

public final class MapOverlay {
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath("xaeroearth", "textures/gui/atlas.png");

    private MapOverlay() {}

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
                               int x, int y, int z, double scale, Consumer<Point> draw) {
        ClientAtlas atlas = ClientAtlas.current();
        if (!matches(atlas, dim)) return;
        Predicate<Screen> open = screen -> Minecraft.getInstance().screen == screen;
        var pick = pick(atlas, x, y, z, scale);
        if (pick != null) {
            // Keep the original pick even if another marker later covers the same position.
            var entry = pick.entry();
            var current = open.and(screen -> atlas.isCurrent(entry));
            if (entry.panorama()) add(map, options, "view", current, parent -> atlas.view(parent, entry));
            add(map, options, entry.panorama() ? "navigate_photo" : "navigate_road", current,
                    parent -> atlas.navigate(pick.point(), entry.name()));
        }
        add(map, options, "navigate_here", open.and(screen -> atlas.isCurrent()),
                parent -> atlas.navigateMap(x, y, z));
        if (atlas.canDraw()) {
            Point start = RoadDrawing.point(atlas, x, y, z);
            if (start != null) {
                add(map, options, "draw_here", open.and(screen -> atlas.canDraw()), parent -> draw.accept(start));
            }
        }
    }

    private static MapPick pick(ClientAtlas atlas, int x, int y, int z, double scale) {
        int height = Math.abs((long) y) <= 4096 ? y : atlas.position().y();
        return MapPick.at(atlas.entries(), x, height, z, scale / Minecraft.getInstance().getWindow().getGuiScale());
    }

    static void add(IRightClickableElement map, List<RightClickOption> options, String key,
                    Predicate<Screen> available, Consumer<Screen> action) {
        options.add(new RightClickOption("xaeroearth." + key, Style.EMPTY.withColor(AtlasUi.PHOTO & 0xffffff), options.size(), map) {
            @Override public void onAction(Screen screen) {
                if (screen == map && available.test(screen)) action.accept(screen);
            }
        });
    }

    public static void render(GuiGraphics g, ResourceKey<Level> dim, double cameraX, double cameraZ,
                              double scale, int mouseX, int mouseY, int blockX, int blockY, int blockZ,
                              RoadDrawing drawing, float delta) {
        ClientAtlas atlas = ClientAtlas.current();
        if (!matches(atlas, dim) || scale <= 0) return;
        // Xaero stores zoom and the camera center in framebuffer pixels. GuiGraphics uses GUI units.
        var window = Minecraft.getInstance().getWindow();
        double guiScale = window.getGuiScale();
        var map = new MapProjection(cameraX, cameraZ, scale / guiScale, 0,
                (window.getWidth() / 2) / guiScale, (window.getHeight() / 2) / guiScale,
                g.guiWidth() / 2.0 + 5, g.guiHeight() / 2.0 + 5, false);
        var hover = drawing == null ? pick(atlas, blockX, blockY, blockZ, scale) : null;
        g.pose().pushPose();
        g.pose().translate(0, 0, -2);
        var paths = new MapPaths(g, map);
        paths.draw(atlas, hover == null ? null : hover.entry());
        paths.flush();
        for (var entry : atlas.entries()) {
            if (!entry.panorama()) continue;
            int px = (int) Math.round(map.x(entry.first())), py = (int) Math.round(map.y(entry.first()));
            if (px < -6 || py < -6 || px > g.guiWidth() + 6 || py > g.guiHeight() + 6) continue;
            boolean selected = hover != null && hover.entry() == entry;
            g.fill(px - 6, py - 5, px + 6, py + 5, OUTLINE);
            g.fill(px - 3, py - 6, px + 2, py - 4, OUTLINE);
            g.fill(px - 5, py - 4, px + 5, py + 4, selected ? AtlasUi.TEXT : AtlasUi.PHOTO);
            g.fill(px - 2, py - 2, px + 2, py + 2, OUTLINE);
        }
        if (atlas.navigation != null) {
            int px = (int) Math.round(map.x(atlas.navigation.destination()));
            int py = (int) Math.round(map.y(atlas.navigation.destination()));
            g.fill(px - 1, py - 12, px + 1, py + 1, OUTLINE);
            g.fill(px, py - 12, px + 9, py - 6, 0xffff5267);
        }
        if (hover != null) {
            var font = Minecraft.getInstance().font;
            String name = hover.entry().name();
            if (!hover.entry().panorama()) name = AtlasUi.widthLabel(hover.entry().roadWidth()).getString() + " · " + name;
            String label = AtlasUi.detail(font, name, " · ", hover.point().coords(), g.guiWidth() - 32);
            int tx = Math.min(mouseX + 10, g.guiWidth() - font.width(label) - 6);
            int ty = Math.max(3, mouseY - 17);
            g.fill(tx - 3, ty - 3, tx + font.width(label) + 3, ty + 11, OUTLINE);
            g.drawString(font, label, tx, ty, hover.entry().panorama() ? AtlasUi.PHOTO : ROAD);
        }
        g.pose().popPose();
        if (drawing != null) drawing.render(g, map, mouseX, mouseY, blockX, blockY, blockZ, delta);
    }
}
