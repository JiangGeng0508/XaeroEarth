package com.zinzinc.xaeroearth.client;

import com.mojang.math.Axis;
import com.zinzinc.xaeroearth.model.Navigation;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

public final class NavigationHud {
    private NavigationHud() {}

    public static void render(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var atlas = ClientAtlas.current();
        if (atlas == null || mc.player == null || mc.screen != null || mc.options.hideGui) return;
        var g = event.getGuiGraphics();
        var font = mc.font;
        int center = g.guiWidth() / 2;
        int top = 7;
        if (atlas.track != null) {
            String label = text("recording", atlas.track.name(), (int) atlas.track.length()).getString();
            label = font.plainSubstrByWidth(label, g.guiWidth() - 40);
            int half = font.width(label) / 2 + 10;
            g.fill(center - half, top, center + half, top + 17, 0xdf18212e);
            g.drawCenteredString(font, label, center, top + 5, 0xffffbf55);
            top += 19;
        }
        Navigation nav = atlas.navigation;
        if (nav == null || nav.target() == null) return;
        int width = Math.min(g.guiWidth() - 12, 236);
        int x = center - width / 2;
        g.fill(x, top, x + width, top + 32, 0xe3102533);
        g.fill(x, top, x + 2, top + 32, 0xff58dfef);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x + 18, top + 16, 0);
        double direction = atlas.position().bearing(nav.target()) - mc.player.getYRot();
        pose.mulPose(Axis.ZP.rotationDegrees((float) direction));
        g.fill(-1, -7, 2, 9, 0xff80f4fa);
        for (int i = 0; i < 7; i++) g.fill(-i, -10 + i, i + 1, -9 + i, 0xff80f4fa);
        pose.popPose();
        String key = "nav." + nav.instruction().name().toLowerCase(Locale.ROOT);
        String cue = text(key, nav.turnIn()).getString();
        if (!nav.street().isBlank()) cue += "  ·  " + nav.street();
        g.drawString(font, font.plainSubstrByWidth(cue, width - 40), x + 34, top + 5, 0xfff0fcff);
        String line = text("blocks", nav.distance()).getString() + "  ·  " + nav.name();
        g.drawString(font, font.plainSubstrByWidth(line, width - 40), x + 34, top + 18, 0xff91deec);
    }
}
