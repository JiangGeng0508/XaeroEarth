package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.RoadWidth;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.Component;
import org.joml.Vector2i;

/** Shared styling for the atlas list and overlays drawn over the map or world. */
final class AtlasUi {
    static final int TEXT = 0xffffffff;
    static final int SECONDARY = 0xffaaaaaa;
    static final int PHOTO = 0xff65ffe1;
    static final int WARNING = 0xffffad81;

    private AtlasUi() {}

    static Component widthLabel(RoadWidth width) {
        return ClientAtlas.text("width_" + width.name().toLowerCase(Locale.ROOT));
    }

    static CycleButton<RoadWidth> widthButton(int width, RoadWidth initial, Consumer<RoadWidth> change) {
        return CycleButton.builder(AtlasUi::widthLabel).withValues(RoadWidth.values()).withInitialValue(initial)
                .withTooltip(value -> Tooltip.create(ClientAtlas.text("width_help")))
                .create(0, 0, width, 20, ClientAtlas.text("road_width"), (button, value) -> change.accept(value));
    }

    static void dimWorld(GuiGraphics g) {
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0x66000000);
    }

    static void panel(GuiGraphics g, int x, int y, int width, int height) {
        g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xc8000000);
        g.renderOutline(x, y, width, height, TEXT);
    }

    static String fit(Font font, String value, int width) {
        if (font.width(value) <= width) return value;
        if (width < font.width("…")) return "";
        return font.plainSubstrByWidth(value, width - font.width("…")) + "…";
    }

    // Shorten the name first so coordinates and distances keep all their digits.
    static String detail(Font font, String name, String separator, String value, int width) {
        String suffix = separator + value;
        String shown = fit(font, name, width - font.width(suffix));
        if (shown.isEmpty() || (shown.equals("…") && !shown.equals(name))) return fit(font, value, width);
        return shown + suffix;
    }

    static Component entryInfo(Entry entry, String coordinates) {
        return Component.literal(entry.name() + "\n" + entry.author() + "\n" + coordinates);
    }

    static ClientTooltipPositioner boundedTooltip(ClientTooltipPositioner positioner) {
        // Vanilla positions the text. Its background extends four more pixels on each side.
        return (screenWidth, screenHeight, mouseX, mouseY, width, height) -> {
            var pos = positioner.positionTooltip(screenWidth, screenHeight, mouseX, mouseY, width, height);
            return new Vector2i(Math.max(4, Math.min(pos.x(), screenWidth - width - 4)),
                    Math.max(4, Math.min(pos.y(), screenHeight - height - 4)));
        };
    }

    static String rowCoordinates(Font font, Entry entry, int width) {
        String start = entry.first().coords();
        if (entry.panorama()) return start;
        // Wrap between endpoints so the last coordinate never ends up on its own.
        String end = "→ " + entry.last().coords();
        String line = start + " " + end;
        return font.width(line) <= width ? line : start + "\n" + end;
    }

    // Keep the distance readable even when the route name takes up the whole line.
    static Component progress(Font font, String key, String name, int distance, int width) {
        int reserved = font.width(ClientAtlas.text(key, "", distance));
        return ClientAtlas.text(key, fit(font, name, width - reserved), distance);
    }
}
