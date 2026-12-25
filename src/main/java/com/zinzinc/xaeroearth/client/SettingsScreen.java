package com.zinzinc.xaeroearth.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

/** Client-only preferences used by the panorama viewer. */
final class SettingsScreen extends Screen {
    private final Screen parent;

    SettingsScreen(Screen parent) {
        super(text("settings_title"));
        this.parent = parent;
    }

    @Override protected void init() {
        int left = width / 2 - 130;
        addRenderableWidget(filterButton(left, height / 2 - 34, 260));
        addRenderableWidget(infoButton(left, height / 2 - 8, 260));
        addRenderableWidget(Button.builder(text("back"), b -> onClose())
                .bounds(left, height / 2 + 25, 260, 20).build());
    }

    static CycleButton<Boolean> filterButton(int x, int y, int width) {
        var settings = ClientSettings.current();
        return CycleButton.onOffBuilder(settings.panoramaFilter())
                .withTooltip(value -> Tooltip.create(text("filter_help")))
                .create(x, y, width, 20, text("setting_filter"), (button, value) -> settings.setPanoramaFilter(value));
    }

    static CycleButton<Boolean> infoButton(int x, int y, int width) {
        var settings = ClientSettings.current();
        return CycleButton.onOffBuilder(settings.panoramaInfo())
                .withTooltip(value -> Tooltip.create(text("info_help")))
                .create(x, y, width, 20, text("setting_info"), (button, value) -> settings.setPanoramaInfo(value));
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, width, height, 0xff0d1822);
        g.fill(width / 2 - 145, height / 2 - 75, width / 2 + 145, height / 2 + 58, 0xf413202c);
        g.drawCenteredString(font, title, width / 2, height / 2 - 63, 0xffe8fbff);
        g.drawCenteredString(font, text("settings_hint"), width / 2, height / 2 - 49, 0xff9ebdca);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
