package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.XaeroEarth;
import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.PanoramaLinks;
import com.zinzinc.xaeroearth.model.PhotoTransfer;
import com.zinzinc.xaeroearth.model.Photos;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

final class PanoramaScreen extends Screen {
    private final ClientAtlas atlas;
    private final Screen parent;
    private final Entry entry;
    private final BufferedImage preview;
    private PanoramaTexture texture;
    private Button confirm, step;
    private PanoramaLinks links;
    private PanoramaLinks.Link neighbor;
    private final Button[] markers = new Button[PanoramaLinks.LIMIT];
    private final PanoramaLinks.Link[] visible = new PanoramaLinks.Link[PanoramaLinks.LIMIT];
    private int revision = -1;
    private byte[] encoded;
    private boolean failed, decoding;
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
        addRenderableWidget(Button.builder(text("back"), b -> onClose()).bounds(left, height - 27, 80, 20).build());
        if (preview != null) {
            confirm = addRenderableWidget(Button.builder(text(atlas.shared ? "publish" : "save_local"), b -> {
                if (atlas.upload(entry, encoded)) minecraft.setScreen(null);
            }).bounds(left + 88, height - 27, 202, 20).build());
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
            step = addRenderableWidget(Button.builder(text("nearby"), b -> visit(neighbor))
                    .bounds(left + 86, height - 27, 99, 20).build());
            step.active = false;
            addRenderableWidget(Button.builder(text("navigate"), b -> atlas.navigate(entry.first(), entry.name()))
                    .bounds(left + 191, height - 27, 99, 20).build());
            for (int i = 0; i < markers.length; i++) {
                int slot = i;
                visible[i] = null;
                markers[i] = addRenderableWidget(Button.builder(text("nearby"), b -> visit(visible[slot]))
                        .bounds(0, 0, PanoramaLinks.WIDTH, PanoramaLinks.HEIGHT).build());
                markers[i].visible = false;
            }
        }
    }

    private void updateConfirm() {
        confirm.active = encoded != null && !failed && atlas.uploadBlocker(entry) == null;
    }

    boolean expects(UUID id) {
        return preview == null && entry.id().equals(id) && texture == null && !decoding && !failed;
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
            if (error != null) {
                XaeroEarth.LOGGER.warn("Could not decode panorama", error);
                failed();
            } else texture = new PanoramaTexture(image);
        }, minecraft);
    }

    void failed() { failed = true; }

    private void visit(PanoramaLinks.Link link) {
        if (link == null || atlas != ClientAtlas.current()) return;
        atlas.view(parent, link.entry());
        if (minecraft.screen instanceof PanoramaScreen next) {
            next.yaw = yaw;
            next.pitch = pitch;
            next.fov = fov;
        }
    }

    private void updateLinks() {
        if (revision != atlas.revision) {
            revision = atlas.revision;
            links = new PanoramaLinks(entry, atlas.entries());
        }
        var candidate = links.ahead(yaw);
        if (neighbor != candidate || step.getTooltip() == null) {
            neighbor = candidate;
            step.setTooltip(Tooltip.create(candidate == null ? text("no_ahead")
                    : text("step_to", candidate.entry().name(), (int) candidate.distance())));
        }
        step.active = candidate != null;
        var hits = links.visible(yaw, pitch, fov, width, height);
        for (int i = 0; i < markers.length; i++) {
            Button marker = markers[i];
            marker.visible = i < hits.size();
            if (!marker.visible) continue;
            var hit = hits.get(i);
            marker.setPosition(hit.x() - marker.getWidth() / 2, hit.y() - marker.getHeight() / 2);
            if (visible[i] != hit.link()) {
                visible[i] = hit.link();
                marker.setMessage(text("view_distance", (int) hit.link().distance()));
                marker.setTooltip(Tooltip.create(text("step_to", hit.link().entry().name(), (int) hit.link().distance())));
            }
        }
    }

    @Override public void tick() {
        if (atlas != ClientAtlas.current()) {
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

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void renderBackground(GuiGraphics g, int x, int y, float delta) {
        if (texture != null) {
            g.flush();
            texture.draw(yaw, pitch, fov);
            if (step != null && ticks >= PhotoTransfer.OPEN_COOLDOWN) updateLinks();
        } else g.fill(0, 0, width, height, 0xff142735);
        if (failed || texture == null) {
            g.drawCenteredString(font, text(failed ? "photo_error" : "loading"), width / 2, height / 2, 0xffffffff);
        }
        g.fillGradient(0, 0, width, 45, 0xee081622, 0x00081622);
        g.fillGradient(0, height - 60, width, height, 0x00081622, 0xee081622);
        g.drawString(font, font.plainSubstrByWidth(entry.name(), width - 85), 10, 8, 0xffffffff);
        g.drawString(font, entry.author() + "  ·  " + entry.first().coords(), 10, 21, 0xffc9e2ee);
        String heading = text("heading." + Math.floorMod(Math.round(yaw / 90f), 4)).getString() + "  " + Math.round(fov) + "°";
        g.drawString(font, heading, width - 10 - font.width(heading), 8, 0xff78f7cd);
        if (neighbor != null && step.active) {
            String next = text("step_to", neighbor.entry().name(), (int) neighbor.distance()).getString();
            g.drawCenteredString(font, font.plainSubstrByWidth(next, width - 24), width / 2, height - 55, 0xff78f7cd);
        }
        String blocker = preview == null ? null : atlas.uploadBlocker(entry);
        g.drawCenteredString(font, text(blocker == null ? "drag" : blocker), width / 2, height - 41,
                blocker == null ? 0xffe6f7ff : 0xffffad81);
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
