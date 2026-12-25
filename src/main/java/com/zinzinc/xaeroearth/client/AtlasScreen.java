package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.PanoramaImport;
import com.zinzinc.xaeroearth.model.Point;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

final class AtlasScreen extends Screen {
    private static final int ROW = 32;
    private final ClientAtlas atlas;
    private final Screen parent;
    private final boolean panoramas;
    private AtlasScreen otherPage;
    private final List<Button> actions = new ArrayList<>();
    private List<Entry> rows = List.of();
    private int left, top, wide, visible, page, pages, revision, matching;
    private String draft = "", query = "";
    private boolean importing, importError;

    AtlasScreen(ClientAtlas atlas, Screen parent, boolean panoramas) {
        super(text(panoramas ? "panoramas" : "navigation"));
        this.atlas = atlas;
        this.parent = parent;
        this.panoramas = panoramas;
    }

    private void switchPage() {
        // Keep each screen's search, draft name and pagination when switching tabs.
        if (otherPage == null) {
            otherPage = new AtlasScreen(atlas, parent, !panoramas);
            otherPage.otherPage = this;
        }
        minecraft.setScreen(otherPage);
    }

    private Button button(int x, int y, int w, String key, Runnable action) {
        return addRenderableWidget(Button.builder(text(key), b -> action.run())
                .bounds(left + x, top + y, w, 20).build());
    }

    private EditBox input(int x, int y, int w, String hint, String value) {
        var box = new EditBox(font, left + x, top + y, w, 18, text(hint));
        box.setHint(text(hint));
        box.setMaxLength(Entry.NAME_LENGTH);
        box.setValue(value);
        return addRenderableWidget(box);
    }

    @Override protected void init() {
        revision = atlas.revision;
        atlas.lastPanoramas = panoramas;
        wide = Math.min(width - 16, 448);
        visible = Math.clamp((height - 146) / ROW, 1, 9);
        left = (width - wide) / 2;
        top = (height - (138 + visible * ROW)) / 2;
        actions.clear();
        button(8, 5, 88, "panoramas", this::switchPage).active = !panoramas;
        button(100, 5, 88, "navigation", this::switchPage).active = panoramas && !importing;
        int half = (wide - 20) / 2;
        if (panoramas || atlas.track == null) {
            var name = input(9, 30, wide - 18, "name_hint", draft);
            name.setResponder(value -> draft = value);
        }
        if (panoramas) {
            boolean available = atlas.ready && !importing;
            button(8, 53, half, "capture", () -> atlas.capture(this, label("photo"))).active = available;
            var choose = button(12 + half, 53, half, "import", this::chooseImage);
            choose.active = available;
            choose.setTooltip(Tooltip.create(text("import_help")));
        } else if (atlas.track == null) {
            button(8, 53, wide - 16, "record", () -> {
                atlas.record(label("road"));
                minecraft.setScreen(null);
            }).active = atlas.ready;
        } else {
            button(8, 53, half, "save_road", () -> {
                atlas.finish(true);
                minecraft.setScreen(null);
            });
            button(12 + half, 53, half, "discard", () -> {
                if (atlas.track != null) confirm("discard_confirm", atlas.track.name(), () -> atlas.finish(false));
            });
        }
        var filter = input(wide / 2, 93, wide / 2 - 9, "filter", query);
        filter.setResponder(value -> {
            query = value;
            page = 0;
            populate();
        });
        int bottom = 115 + visible * ROW;
        if (panoramas) {
            button(8, bottom, 92, "settings", () -> minecraft.setScreen(new SettingsScreen(this))).active = !importing;
        }
        if (!panoramas && atlas.navigation != null) button(8, bottom, 92, "stop", () -> atlas.stop("stopped"));
        button(wide - 78, bottom, 70, "back", this::onClose);
        populate();
    }

    private String label(String kind) {
        String value = Entry.clean(draft);
        if (!value.isEmpty()) return value;
        Point point = atlas.position();
        return text(kind).getString() + " " + point.x() + ", " + point.z();
    }

    private void chooseImage() {
        try (var stack = MemoryStack.stackPush()) {
            var patterns = stack.pointers(stack.UTF8("*.jpg"), stack.UTF8("*.jpeg"), stack.UTF8("*.png"));
            String path = TinyFileDialogs.tinyfd_openFileDialog(text("import").getString(), "",
                    patterns, "JPEG / PNG", false);
            if (path != null) onFilesDrop(List.of(Path.of(path)));
        } catch (RuntimeException | LinkageError error) {
            // Drag and drop is also available on systems without a native file dialog.
            importError = true;
        }
    }

    @Override public void onFilesDrop(List<Path> paths) {
        if (!panoramas || importing || !atlas.ready || ClientAtlas.current() != atlas || minecraft.player == null) return;
        if (paths.size() != 1 || !minecraft.player.isAlive()) {
            importError = true;
            return;
        }
        Path path = paths.getFirst();
        Entry entry = atlas.preview(label("photo"));
        float yaw = minecraft.player.getYRot();
        importing = true;
        importError = false;
        rebuildWidgets();
        CompletableFuture.supplyAsync(() -> {
            try {
                return PanoramaImport.read(path, yaw);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, Util.backgroundExecutor()).whenCompleteAsync((image, error) -> {
            importing = false;
            importError = error != null;
            if (minecraft.screen != this || ClientAtlas.current() != atlas) return;
            if (importError) rebuildWidgets();
            else minecraft.setScreen(new PanoramaScreen(atlas, this, entry, image));
        }, minecraft);
    }

    private void confirm(String key, String label, Runnable onConfirm) {
        minecraft.setScreen(new ConfirmScreen(accepted -> {
            if (accepted && ClientAtlas.current() == atlas) onConfirm.run();
            minecraft.setScreen(ClientAtlas.current() == atlas ? this : null);
        }, text(key), Component.literal(label)));
    }

    private void populate() {
        actions.forEach(this::removeWidget);
        actions.clear();
        String search = query.strip().toLowerCase(Locale.ROOT);
        var matches = atlas.entries().stream()
                .filter(e -> e.panorama() == panoramas)
                .filter(e -> (e.name() + " " + e.author() + " " + e.first().coords() + " " + e.last().coords())
                        .toLowerCase(Locale.ROOT).contains(search))
                .sorted(Comparator.comparingLong(Entry::created).reversed()).toList();
        matching = matches.size();
        pages = Math.max(1, (matching + visible - 1) / visible);
        page = Math.clamp(page, 0, pages - 1);
        rows = matches.subList(page * visible, Math.min(matches.size(), (page + 1) * visible));
        for (int i = 0; i < rows.size(); i++) {
            Entry e = rows.get(i);
            int y = 120 + i * ROW;
            if (panoramas) {
                actions.add(button(wide - 105, y, 73, "view", () -> atlas.view(this, e)));
            } else {
                actions.add(button(wide - 141, y, 53, "start", () -> atlas.navigate(e.first(), e.name())));
                actions.add(button(wide - 85, y, 53, "end", () -> atlas.navigate(e.last(), e.name())));
            }
            if (atlas.canDelete(e)) {
                Button delete = button(wide - 29, y, 21, "remove", () ->
                        confirm("delete_confirm", e.name(), () -> atlas.delete(e)));
                delete.setTooltip(Tooltip.create(text("delete")));
                actions.add(delete);
            }
        }
        int bottom = 115 + visible * ROW;
        Button prev = button(wide / 2 - 50, bottom, 22, "prev", () -> { page--; populate(); });
        Button next = button(wide / 2 + 28, bottom, 22, "next", () -> { page++; populate(); });
        prev.active = page > 0;
        next.active = page + 1 < pages;
        actions.add(prev);
        actions.add(next);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy != 0) {
            page += dy < 0 ? 1 : -1;
            populate();
        }
        return true;
    }

    @Override public void tick() {
        if (atlas != ClientAtlas.current()) minecraft.setScreen(null);
        else if (revision != atlas.revision) rebuildWidgets();
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        int right = left + wide;
        g.fill(0, 0, width, height, 0x8807101b);
        g.fill(left, top, right, top + 139 + visible * ROW, 0xf413202c);
        int tabX = left + (panoramas ? 8 : 100);
        g.fill(tabX, top + 25, tabX + 88, top + 27, panoramas ? 0xff55e4c1 : 0xffffc56c);
        var mode = text(atlas.shared ? "shared" : "local");
        g.drawString(font, mode, right - 9 - font.width(mode), top + 11, 0xffc5e2ed);
        if (!panoramas && atlas.track != null) {
            String line = text("recording", atlas.track.name(), (int) atlas.track.length()).getString();
            g.drawString(font, font.plainSubstrByWidth(line, wide - 18), left + 9, top + 35, 0xffffb647);
        }
        Component status;
        if (panoramas) status = text(importError ? "import_error" : importing ? "importing" : "import_hint");
        else if (atlas.navigation != null) status = text("route_status", atlas.navigation.name(), atlas.navigation.distance());
        else status = text(atlas.track == null ? "navigation_hint" : "record_hint");
        g.drawCenteredString(font, font.plainSubstrByWidth(status.getString(), wide - 12),
                width / 2, top + 78, importError ? 0xffff967e : 0xffa3bdcc);
        g.drawString(font, text(panoramas ? "photo_list" : "road_list", matching), left + 9, top + 98, 0xffcce3ee);
        if (rows.isEmpty()) {
            String key = !atlas.ready ? "loading" : !query.isBlank() ? "no_match" : panoramas ? "empty_photos" : "empty_roads";
            g.drawCenteredString(font, text(key), width / 2, top + 110 + visible * ROW / 2, 0xffa3bdcc);
        }
        for (int i = 0; i < rows.size(); i++) {
            Entry e = rows.get(i);
            int y = top + 114 + i * ROW;
            int available = wide - (panoramas ? 124 : 160);
            boolean hover = mouseX >= left + 7 && mouseX < left + 17 + available && mouseY >= y && mouseY < y + ROW;
            int color = e.panorama() ? 0xff71e7cf : 0xffffc56c;
            g.fill(left + 6, y, right - 6, y + 30, hover ? 0xff334e60 : 0xff223644);
            g.fill(left + 6, y, left + 9, y + 30, color);
            g.drawString(font, font.plainSubstrByWidth(e.name(), available), left + 14, y + 5, color);
            String detail = e.author() + " · " + (e.panorama() ? e.first().coords() : text("blocks", (int) e.length()).getString());
            g.drawString(font, font.plainSubstrByWidth(detail, available), left + 14, y + 17, 0xffb5cfdb);
            if (hover) {
                String coords = e.first().coords() + (e.panorama() ? "" : " → " + e.last().coords());
                setTooltipForNextRenderPass(List.of(Component.literal(e.name()).getVisualOrderText(),
                        Component.literal(coords).getVisualOrderText()));
            }
        }
        g.drawCenteredString(font, (page + 1) + "/" + pages, width / 2, top + 121 + visible * ROW, 0xffcce3ee);
    }
}
