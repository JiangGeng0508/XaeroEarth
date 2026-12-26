package com.zinzinc.xaeroearth.client;

import com.mojang.math.Axis;
import com.zinzinc.xaeroearth.XaeroEarth;
import com.zinzinc.xaeroearth.model.Navigation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

public final class NavigationHud {
    private static final int EDGE = 7, GAP = 2;
    private static final int RECORD_HEIGHT = 17, NAV_HEIGHT = 26;
    private static final int TEXT_LEFT = 28, PADDING = 6, TURN_GAP = 12;
    private static final int CYAN = 0xff80f4fa;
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
        Cue cue = navigating ? cue(nav.instruction(), nav.distance(), nav.turnIn(), false) : null;
        int navWidth = navigating ? cue.width(font) : 0;
        int recordWidth = track == null ? 0 : Math.min(available,
                font.width(text("recording", track.name(), (int) track.length())) + 20);
        int height = navigating ? NAV_HEIGHT : 0;
        if (track != null) height += RECORD_HEIGHT + (navigating ? GAP : 0);
        var bounds = layout(g.guiWidth(), g.guiHeight(), Math.min(available, Math.max(recordWidth, navWidth)), height, map);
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
        if (navWidth > bounds.width()) {
            cue = cue(nav.instruction(), nav.distance(), nav.turnIn(), true);
            navWidth = cue.width(font);
        }
        boolean stacked = !cue.turn.isEmpty() && navWidth > bounds.width();
        if (stacked) navWidth = TEXT_LEFT + Math.max(font.width(cue.distance), font.width(cue.turn)) + PADDING;
        int width = Math.min(bounds.width(), navWidth);
        int x = center - width / 2;
        AtlasUi.panel(g, x, top, width, NAV_HEIGHT);
        var origin = nav.arrowOrigin();
        if (origin.horizontalSquared(nav.target()) > 0) {
            var pose = g.pose();
            pose.pushPose();
            pose.translate(x + 14, top + NAV_HEIGHT / 2, 0);
            double direction = origin.bearing(nav.target()) - mc.player.getYRot();
            pose.mulPose(Axis.ZP.rotationDegrees((float) direction));
            g.fill(-1, -7, 2, 9, CYAN);
            for (int i = 0; i < 7; i++) g.fill(-i, -10 + i, i + 1, -9 + i, CYAN);
            pose.popPose();
        }
        int left = x + TEXT_LEFT;
        int room = width - TEXT_LEFT - PADDING;
        g.drawString(font, AtlasUi.fit(font, cue.distance, room), left, top + (stacked ? 4 : 9), AtlasUi.TEXT);
        if (!cue.turn.isEmpty()) {
            int offset = stacked ? 0 : font.width(cue.distance) + TURN_GAP;
            g.drawString(font, AtlasUi.fit(font, cue.turn, room - offset),
                    left + offset, top + (stacked ? 15 : 9), CYAN);
        }
    }

    record Cue(String distance, String turn) {
        int width(Font font) {
            return TEXT_LEFT + font.width(distance) + (turn.isEmpty() ? 0 : TURN_GAP + font.width(turn)) + PADDING;
        }
    }

    static Cue cue(Navigation.Instruction instruction, int distance, int turnIn, boolean compact) {
        String suffix = compact ? "_short" : "";
        String turn = switch (instruction) {
            case LEFT -> turnIn <= 1 ? text("voice_left_now").getString()
                    : text("nav.left" + suffix, turnIn).getString();
            case RIGHT -> turnIn <= 1 ? text("voice_right_now").getString()
                    : text("nav.right" + suffix, turnIn).getString();
            case TURN_AROUND -> text("nav.turn_around_short").getString();
            default -> "";
        };
        return new Cue(text("blocks" + suffix, distance).getString(), turn);
    }
}
