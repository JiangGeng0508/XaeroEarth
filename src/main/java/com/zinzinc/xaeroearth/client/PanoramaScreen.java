package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.XaeroEarth;
import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.PanoramaLinks;
import com.zinzinc.xaeroearth.model.PhotoTransfer;
import com.zinzinc.xaeroearth.model.Photos;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

final class PanoramaScreen extends Screen {
    private final ClientAtlas atlas;
    private final Screen parent;
    private final Entry entry;
    private final BufferedImage preview;
    private PanoramaTexture texture;
    private Button confirm, navigate;
    private PanoramaLinks links;
    private final Button[] markers = new Button[PanoramaLinks.LIMIT];
    private final PanoramaLinks.Link[] visible = new PanoramaLinks.Link[PanoramaLinks.LIMIT];
    private int revision = -1;
    private byte[] encoded;
    private boolean failed, decoding, configuring;
    private int ticks;
    private float yaw, pitch, fov = 75;

    PanoramaScreen(ClientAtlas atlas, Screen parent, Entry entry, BufferedImage preview) {
        super(text("view"));
        this.atlas = atlas;
        this.parent = parent;
        this.entry = entry;
        this.preview = preview;
        yaw = Minecraft.getInstance().player.getYRot();
    }

    @Override protected void init() {
        int left = width / 2 - 145;
        int y = height - 27;
        addRenderableWidget(Button.builder(text("back"), b -> onClose()).bounds(left, y, 60, 20).build());
        // Keep the viewer mounted while adjusting options, including during a download or preview encode.
        if (configuring) {
            addRenderableWidget(SettingsScreen.filterButton(left + 66, y, 109));
            addRenderableWidget(SettingsScreen.infoButton(left + 181, y, 109));
            return;
        }
        addRenderableWidget(Button.builder(text("settings"), b -> {
            configuring = true;
            rebuildWidgets();
        }).bounds(left + 66, y, 66, 20).build());
        if (preview != null) {
            confirm = addRenderableWidget(Button.builder(text(atlas.shared ? "publish" : "save_local"), b -> {
                if (atlas.upload(entry, encoded)) minecraft.setScreen(null);
            }).bounds(left + 138, y, 152, 20).build());
            updateConfirm();
            if (texture == null) {
                texture = new PanoramaTexture(preview);
                CompletableFuture.supplyAsync(() -> {
                    try {
                        return Photos.encode(preview);
                    } catch (IOException e) {
                        throw new CompletionException(e);
                    }
                }, Util.backgroundExecutor()).whenCompleteAsync((data, error) -> {
                    if (minecraft.screen != this) return;
                    if (error != null) failed();
                    else {
                        encoded = data;
                        updateConfirm();
                    }
                }, minecraft);
            }
        } else {
            navigate = addRenderableWidget(navigationButton(left + 138, y, this::canNavigate,
                    () -> atlas.navigate(entry.first(), entry.name())));
            for (int i = 0; i < markers.length; i++) {
                int slot = i;
                visible[i] = null;
                markers[i] = addRenderableWidget(Button.builder(text("view"), b -> visit(b, slot))
                        .bounds(0, 0, PanoramaLinks.WIDTH, PanoramaLinks.HEIGHT).build());
                markers[i].visible = false;
            }
        }
    }

    private boolean canNavigate() {
        return minecraft.screen == this && !configuring && atlas.isCurrent(entry);
    }

    static Button navigationButton(int x, int y, BooleanSupplier available, Runnable action) {
        Button button = Button.builder(text("navigate"), b -> {
            // The catalog can change between the last tick and a click or Enter.
            if (b.active && available.getAsBoolean()) action.run();
        }).bounds(x, y, 152, 20).build();
        button.active = available.getAsBoolean();
        return button;
    }

    private void updateConfirm() {
        confirm.active = encoded != null && !failed && atlas.uploadBlocker(entry) == null;
    }

    boolean expects(UUID id) {
        return preview == null && entry.id().equals(id) && texture == null && !decoding && !failed
                && atlas.isCurrent(entry);
    }

    void decode(byte[] data) {
        decoding = true;
        CompletableFuture.supplyAsync(() -> {
            try {
                return Photos.decode(data);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, Util.backgroundExecutor()).whenCompleteAsync((image, error) -> {
            if (minecraft.screen != this) return;
            if (!atlas.isCurrent(entry)) failed();
            else if (error != null) {
                XaeroEarth.LOGGER.warn("Could not decode panorama", error);
                failed();
            } else texture = new PanoramaTexture(image);
        }, minecraft);
    }

    void failed() { failed = true; }

    private void visit(Button button, int slot) {
        // Rebuilding the screen can assign the same slot to a new button.
        if (minecraft.screen != this || !children().contains(button) || !atlas.isCurrent()) return;
        var shown = visible[slot];
        if (shown == null || !stillVisible(shown.entry(), visibleLinks())) return;
        atlas.view(parent, shown.entry());
        if (minecraft.screen instanceof PanoramaScreen next) {
            next.yaw = yaw;
            next.pitch = pitch;
            next.fov = fov;
        }
    }

    // Focus follows the UUID, but a press must open the exact record shown before the next render.
    static boolean stillVisible(Entry target, List<PanoramaLinks.Marker> hits) {
        return hits.stream().anyMatch(hit -> target.equals(hit.link().entry()));
    }

    private int focusedMarker() {
        if (getFocused() == null) return -1;
        for (int i = 0; i < markers.length; i++) {
            if (getFocused() == markers[i]) return i;
        }
        return -1;
    }

    static int markerIndex(List<PanoramaLinks.Marker> hits, UUID id) {
        for (int i = 0; i < hits.size(); i++) {
            if (hits.get(i).link().entry().id().equals(id)) return i;
        }
        return -1;
    }

    private List<PanoramaLinks.Marker> visibleLinks() {
        if (links == null || revision != atlas.revision) {
            revision = atlas.revision;
            links = new PanoramaLinks(entry, atlas.entries());
        }
        return links.visible(yaw, pitch, fov, width, height);
    }

    private void updateLinks() {
        var hits = visibleLinks();
        // The distance-sorted buttons are reused. Follow the selected panorama across slot changes.
        int focused = focusedMarker();
        if (focused >= 0) {
            int next = markerIndex(hits, visible[focused].entry().id());
            if (next != focused) setFocused(next < 0 ? null : markers[next]);
        }
        for (int i = 0; i < markers.length; i++) {
            Button marker = markers[i];
            marker.visible = i < hits.size();
            if (!marker.visible) {
                visible[i] = null;
                continue;
            }
            var hit = hits.get(i);
            marker.setPosition(hit.x() - marker.getWidth() / 2, hit.y() - marker.getHeight() / 2);
            if (visible[i] != hit.link()) {
                visible[i] = hit.link();
                Entry target = hit.link().entry();
                int distance = (int) hit.link().distance();
                marker.setMessage(text("view_distance", distance));
                var info = AtlasUi.entryInfo(target, target.first().coords());
                marker.setTooltip(Tooltip.create(text("view_target", info, distance)));
            }
        }
    }

    @Override public void tick() {
        if (!atlas.isCurrent()) {
            minecraft.setScreen(null);
            return;
        }
        ticks++;
        if (confirm != null) updateConfirm();
        if (texture == null && ticks > 300) failed();
    }

    @Override public void removed() {
        if (texture != null) texture.close();
        texture = null;
    }

    @Override public void onClose() {
        if (configuring) {
            configuring = false;
            rebuildWidgets();
        } else minecraft.setScreen(parent);
    }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void renderBackground(GuiGraphics g, int x, int y, float delta) {
        // Refresh the warning and the button together, even for updates between ticks.
        boolean stale = preview == null && !atlas.isCurrent(entry);
        if (preview == null && !configuring) {
            navigate.active = !stale;
            if (stale && getFocused() == navigate) setFocused(null);
        }
        if (texture != null) {
            g.flush();
            texture.draw(yaw, pitch, fov);
            if (preview == null && !configuring && ticks >= PhotoTransfer.OPEN_COOLDOWN) updateLinks();
        } else g.fill(0, 0, width, height, 0xff101010);
        if (!stale && (failed || texture == null)) {
            g.drawCenteredString(font, text(failed ? "photo_error" : "loading"), width / 2, height / 2, 0xffffffff);
        }
        var settings = ClientSettings.current();
        if (settings.panoramaFilter()) {
            g.fillGradient(0, 0, width, 45, 0xe0000000, 0x00000000);
            g.fillGradient(0, height - 60, width, height, 0x00000000, 0xe0000000);
        }
        if (settings.panoramaInfo()) {
            String heading = text("heading." + Math.floorMod(Math.round(yaw / 90f), 4)).getString()
                    + "  " + Math.round(fov) + "°";
            int headingX = width - 10 - font.width(heading);
            g.drawString(font, AtlasUi.fit(font, entry.name(), headingX - 20), 10, 8, AtlasUi.TEXT);
            String detail = AtlasUi.detail(font, entry.author(), "  ·  ", entry.first().coords(), width - 20);
            g.drawString(font, detail, 10, 21, 0xffdddddd);
            g.drawString(font, heading, headingX, 8, AtlasUi.PHOTO);
        }
        if (stale) {
            g.drawCenteredString(font, text("photo_changed"), width / 2,
                    texture == null ? height / 2 : height - 41, AtlasUi.WARNING);
        } else if (preview != null) {
            String blocker = atlas.uploadBlocker(entry);
            if (blocker != null) g.drawCenteredString(font, text(blocker), width / 2, height - 41, AtlasUi.WARNING);
        }
    }

    @Override public void mouseMoved(double x, double y) {
        if (focusedMarker() < 0) return;
        if (minecraft.getLastInputType().isKeyboard()) minecraft.setLastInputType(InputType.MOUSE);
        // Once a marker is selected, Enter should open the same target as the hover tooltip.
        for (Button marker : markers) {
            if (marker != getFocused() && marker.isMouseOver(x, y)) {
                setFocused(marker);
                break;
            }
        }
    }

    @Override public void setTooltipForNextRenderPass(List<FormattedCharSequence> lines,
                                                      ClientTooltipPositioner positioner, boolean override) {
        super.setTooltipForNextRenderPass(lines, AtlasUi.boundedTooltip(positioner), override);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 0) return false;
        yaw -= (float) dx * fov / height;
        pitch = Mth.clamp(pitch - (float) dy * fov / height, -90, 90);
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        fov = Mth.clamp(fov - (float) vertical * 5, 30, 100);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_LEFT -> yaw -= 8;
            case GLFW.GLFW_KEY_RIGHT -> yaw += 8;
            case GLFW.GLFW_KEY_UP -> pitch = Math.max(-90, pitch - 8);
            case GLFW.GLFW_KEY_DOWN -> pitch = Math.min(90, pitch + 8);
            default -> { return super.keyPressed(key, scan, modifiers); }
        }
        return true;
    }
}
