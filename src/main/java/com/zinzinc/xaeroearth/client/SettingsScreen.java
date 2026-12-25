package com.zinzinc.xaeroearth.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

/** Client-only preferences used by the panorama viewer. */
final class SettingsScreen extends Screen {
    private final Screen parent;

    SettingsScreen(Screen parent) {
        super(text("settings_title"));
        this.parent = parent;
    }

    @Override protected void init() {
        int center = width / 2;
        int y = height / 2 - 10;
        addRenderableWidget(filterButton(center - 155, y, 150));
        addRenderableWidget(infoButton(center + 5, y, 150));
        addRenderableWidget(Button.builder(text("back"), b -> onClose())
                .bounds(center - 100, y + 36, 200, 20).build());
    }

    private static CycleButton.Builder<Boolean> toggle(boolean value) {
        return CycleButton.booleanBuilder(CommonComponents.OPTION_ON.copy().withStyle(ChatFormatting.GREEN),
                CommonComponents.OPTION_OFF.copy().withStyle(ChatFormatting.RED)).withInitialValue(value);
    }

    static CycleButton<Boolean> filterButton(int x, int y, int width) {
        var settings = ClientSettings.current();
        return toggle(settings.panoramaFilter())
                .withTooltip(value -> Tooltip.create(text("filter_help")))
                .create(x, y, width, 20, text("setting_filter"), (button, value) -> settings.setPanoramaFilter(value));
    }

    static CycleButton<Boolean> infoButton(int x, int y, int width) {
        var settings = ClientSettings.current();
        return toggle(settings.panoramaInfo())
                .withTooltip(value -> Tooltip.create(text("info_help")))
                .create(x, y, width, 20, text("setting_info"), (button, value) -> settings.setPanoramaInfo(value));
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        AtlasUi.dimWorld(g);
        g.drawCenteredString(font, title, width / 2, height / 2 - 52, AtlasUi.TEXT);
        g.drawCenteredString(font, text("settings_hint"), width / 2, height / 2 - 36, 0xffdddddd);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
