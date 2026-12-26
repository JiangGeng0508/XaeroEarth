package com.zinzinc.xaeroearth.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

/** Client-only panorama and navigation preferences. */
final class SettingsScreen extends Screen {
    private final Screen parent;
    private final ClientAtlas atlas;

    SettingsScreen(Screen parent, ClientAtlas atlas) {
        super(text("settings_title"));
        this.parent = parent;
        this.atlas = atlas;
    }

    @Override protected void init() {
        int center = width / 2;
        int y = height / 2 - 24;
        addRenderableWidget(filterButton(center - 155, y, 150));
        addRenderableWidget(infoButton(center + 5, y, 150));
        addRenderableWidget(voiceButton(atlas, center - 155, y + 26, 150));
        addRenderableWidget(worldPathButton(center + 5, y + 26, 150));
        addRenderableWidget(Button.builder(text("back"), b -> onClose())
                .bounds(center - 100, y + 62, 200, 20).build());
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

    static CycleButton<Boolean> voiceButton(ClientAtlas atlas, int x, int y, int width) {
        return toggle(atlas.voice.enabled())
                .withTooltip(value -> Tooltip.create(text("voice_help")))
                .create(x, y, width, 20, text(width < 150 ? "voice" : "setting_voice"),
                        (button, value) -> atlas.voice.setEnabled(value, atlas.navigation));
    }

    static CycleButton<Boolean> worldPathButton(int x, int y, int width) {
        var settings = ClientSettings.current();
        return toggle(settings.worldPath())
                .withTooltip(value -> Tooltip.create(text("world_path_help")))
                .create(x, y, width, 20, text(width < 150 ? "world_path" : "setting_world_path"),
                        (button, value) -> settings.setWorldPath(value));
    }

    @Override public void tick() {
        if (!atlas.isCurrent()) minecraft.setScreen(null);
    }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        AtlasUi.dimWorld(g);
        g.drawCenteredString(font, title, width / 2, height / 2 - 66, AtlasUi.TEXT);
        g.drawCenteredString(font, text("settings_hint"), width / 2, height / 2 - 50, 0xffdddddd);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
