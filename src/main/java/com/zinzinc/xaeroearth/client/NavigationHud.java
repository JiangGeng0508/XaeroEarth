package com.zinzinc.xaeroearth.client;

import com.mojang.math.Axis;
import com.zinzinc.xaeroearth.XaeroEarth;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

public final class NavigationHud {
    private static final int EDGE = 7, GAP = 2;
    private static final int RECORD_HEIGHT = 17, NAV_HEIGHT = 32;
    private static final int MIN_WIDTH = 108, PREFERRED_WIDTH = 160;
    private static ScreenRectangle minimap;

    private NavigationHud() {}

    public static void register(RegisterGuiLayersEvent event) {
        // A separate foreground layer keeps the arrow visible even when the enlarged map fills the screen.
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(XaeroEarth.MODID, "navigation"),
                (graphics, delta) -> render(graphics));
    }

    static void reserveMinimap(ScreenRectangle bounds) {
        minimap = bounds;
    }

    static ScreenRectangle layout(int screenWidth, int screenHeight, int width, int height, ScreenRectangle map) {
        int x = screenWidth / 2 - width / 2;
        var centered = new ScreenRectangle(x, EDGE, width, height);
        if (map == null || !centered.overlaps(map)) return centered;

        // Keep both panels together on the wider side, moving only as far as necessary.
        int left = map.left() - GAP - EDGE;
        int right = screenWidth - map.right() - GAP - EDGE;
        int room = Math.max(left, right);
        if (room < Math.min(width, PREFERRED_WIDTH)) {
            // A centered map may leave too little space for a turn instruction on either side.
            // Leave a line for Xaero's coordinates and keep clear of the crosshair and hotbar.
            int y = map.bottom() + 12;
            if (y + height > screenHeight / 2 - 10) y = Math.max(y, screenHeight / 2 + 10);
            if (y + height <= screenHeight - 54) return new ScreenRectangle(x, y, width, height);
            if (room < MIN_WIDTH) return centered;
        }
        width = Math.min(width, room);
        return new ScreenRectangle(left > right ? map.left() - GAP - width : map.right() + GAP,
                EDGE, width, height);
    }

    private static void render(GuiGraphics g) {
        // Consume the earlier minimap layer's bounds even if this frame has no navigation.
        var map = minimap;
        minimap = null;
        var mc = Minecraft.getInstance();
        var atlas = ClientAtlas.current();
        if (atlas == null || mc.player == null || mc.screen != null || mc.options.hideGui) return;
        var nav = atlas.navigation;
        boolean navigating = nav != null && nav.target() != null;
        var track = atlas.track;
        if (!navigating && track == null) return;
        var font = mc.font;
        int margin = Math.min(72, g.guiWidth() / 4);
        int available = g.guiWidth() - 2 * margin;
        int navWidth = navigating ? Math.min(available, 236) : 0;
        int recordWidth = track == null ? 0 : Math.min(available,
                font.width(text("recording", track.name(), (int) track.length())) + 20);
        int height = navigating ? NAV_HEIGHT : 0;
        if (track != null) height += RECORD_HEIGHT + (navigating ? GAP : 0);
        var bounds = layout(g.guiWidth(), g.guiHeight(), Math.max(recordWidth, navWidth), height, map);
        int center = bounds.left() + bounds.width() / 2;
        int top = bounds.top();
        if (track != null) {
            var label = AtlasUi.progress(font, "recording", track.name(), (int) track.length(), bounds.width() - 20);
            if (font.width(label) > bounds.width() - 20) label = text("recording_short", (int) track.length());
            int half = font.width(label) / 2 + 10;
            AtlasUi.panel(g, center - half, top, half * 2, RECORD_HEIGHT);
            g.drawCenteredString(font, label, center, top + 5, MapPaths.ROAD);
            top += RECORD_HEIGHT + GAP;
        }
        if (!navigating) return;
        int width = Math.min(bounds.width(), navWidth);
        int x = center - width / 2;
        AtlasUi.panel(g, x, top, width, NAV_HEIGHT);
        g.vLine(x + 31, top, top + 31, 0xff606060);
        var origin = nav.arrowOrigin();
        if (origin.horizontalSquared(nav.target()) > 0) {
            var pose = g.pose();
            pose.pushPose();
            pose.translate(x + 16, top + 16, 0);
            double direction = origin.bearing(nav.target()) - mc.player.getYRot();
            pose.mulPose(Axis.ZP.rotationDegrees((float) direction));
            g.fill(-1, -7, 2, 9, 0xff80f4fa);
            for (int i = 0; i < 7; i++) g.fill(-i, -10 + i, i + 1, -9 + i, 0xff80f4fa);
            pose.popPose();
        }
        String key = "nav." + nav.instruction().name().toLowerCase(Locale.ROOT);
        g.drawString(font, line(font, key, nav.turnIn(), nav.street(), width - 44), x + 37, top + 5, AtlasUi.TEXT);
        g.drawString(font, line(font, "blocks", nav.distance(), nav.name(), width - 44),
                x + 37, top + 18, AtlasUi.SECONDARY);
    }

    static String line(Font font, String key, int distance, String name, int width) {
        String cue = text(key, distance).getString();
        if (font.width(cue) > width) cue = text(key + "_short", distance).getString();
        if (name.isBlank() || font.width(cue) >= width) return AtlasUi.fit(font, cue, width);
        String prefix = cue + "  ·  ";
        String suffix = AtlasUi.fit(font, name, width - font.width(prefix));
        return suffix.isEmpty() || suffix.equals("…") ? cue : prefix + suffix;
    }
}
