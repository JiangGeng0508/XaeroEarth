package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.PanoramaImport;
import com.zinzinc.xaeroearth.model.Point;
import com.zinzinc.xaeroearth.model.RoadWidth;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.InputType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

final class AtlasScreen extends Screen {
    private static final int LIST_TOP = 92;
    private static final int ROW = 28;
    private static final int FOOTER = 28;
    private static final int STOP_WIDTH = 84;
    private final ClientAtlas atlas;
    private final Screen parent;
    private final boolean panoramas;
    private AtlasScreen otherPage;
    private final Map<Button, RowAction> actions = new HashMap<>();
    private List<Entry> rows = List.of();
    private int left, top, wide, actionX, visible, page, pages, pageCenter, revision, matching;
    private Button currentTab, prev, next;
    private EditBox name, filter;
    private RoadWidth roadWidth = RoadWidth.STANDARD;
    private boolean importing, importError;
    private boolean ready, recording, navigating;

    // Match the entire displayed record and operation, even for roads whose endpoints coincide.
    record RowAction(Entry entry, String key) {
        Button findIn(Map<Button, RowAction> buttons) {
            for (var item : buttons.entrySet()) {
                if (equals(item.getValue())) return item.getKey();
            }
            return null;
        }
    }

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

    private EditBox input(EditBox box, int x, int y, int w, String hint) {
        if (box == null) {
            box = new EditBox(font, w, 18, text(hint));
            box.setMaxLength(Entry.NAME_LENGTH);
        }
        box.setRectangle(w, 18, left + x, top + y);
        // Refit the visible text after a resize without moving the caret or the selection.
        box.setCursorPosition(box.getCursorPosition());
        box.setHint(Component.literal(AtlasUi.fit(font, text(hint).getString(), box.getInnerWidth()))
                .withStyle(ChatFormatting.GRAY));
        return addRenderableWidget(box);
    }

    @Override protected void init() {
        revision = atlas.revision;
        ready = atlas.ready;
        recording = atlas.track != null;
        navigating = atlas.navigation != null;
        atlas.lastPanoramas = panoramas;
        wide = Math.min(width - 16, 410);
        visible = Math.clamp((height - LIST_TOP - FOOTER - 8) / ROW, 1, 9);
        left = (width - wide) / 2;
        top = (height - LIST_TOP - visible * ROW - FOOTER) / 2;
        actions.clear();
        int tabWidth = Math.min(98, (wide - 116) / 2);
        Button photos = button(0, 0, tabWidth, "panoramas", this::switchPage);
        Button roads = button(tabWidth + 4, 0, tabWidth, "navigation", this::switchPage);
        currentTab = panoramas ? photos : roads;
        currentTab.active = false;
        currentTab.setFGColor(panoramas ? AtlasUi.PHOTO : MapPaths.ROAD);
        if (importing) roads.active = false;

        int actionWidth = Math.min(98, (wide - 156) / 2);
        actionX = wide - 2 * actionWidth - 4;
        if (panoramas || !recording) name = input(name, 1, 27, actionX - 7, "name_hint");
        if (panoramas) {
            boolean available = ready && !importing;
            button(actionX, 26, actionWidth, "capture", () -> atlas.capture(this, label("photo"))).active = available;
            var choose = button(wide - actionWidth, 26, actionWidth, "import", this::chooseImage);
            choose.active = available;
            choose.setTooltip(Tooltip.create(text("import_help")));
        } else if (!recording) {
            var selector = AtlasUi.widthButton(actionWidth, roadWidth, value -> roadWidth = value);
            selector.setPosition(left + actionX, top + 26);
            addRenderableWidget(selector);
            button(wide - actionWidth, 26, actionWidth, "record", () -> {
                atlas.record(label("road"), roadWidth);
                minecraft.setScreen(null);
            }).active = ready;
        } else {
            button(actionX, 26, actionWidth, "save_road", () -> {
                atlas.finish(true);
                minecraft.setScreen(null);
            });
            button(wide - actionWidth, 26, actionWidth, "discard", () -> {
                if (atlas.track != null) confirm("discard_confirm", atlas.track.name(), () -> atlas.finish(false));
            });
        }
        int searchWidth = Math.max(164, wide / 2 - 5);
        filter = input(filter, wide - searchWidth - 1, 68, searchWidth, "filter");
        filter.setResponder(value -> {
            page = 0;
            populate();
        });
        int bottom = footerY();
        // Keep the two navigation toggles in place when a route starts or ends.
        int side = panoramas ? 84 : Math.min(84, (wide - 120) / 3);
        int extra = panoramas ? 0 : side + 4;
        if (panoramas) {
            button(0, bottom, side, "settings", () -> minecraft.setScreen(new SettingsScreen(this, atlas))).active = !importing;
        } else {
            if (navigating) button(wide - STOP_WIDTH, 47, STOP_WIDTH, "stop", () -> atlas.stop("stopped"));
            addRenderableWidget(SettingsScreen.voiceButton(atlas, left, top + bottom, side));
            addRenderableWidget(SettingsScreen.worldPathButton(left + extra, top + bottom, side));
        }
        pageCenter = (wide + extra) / 2;
        prev = button(pageCenter - 54, bottom, 22, "prev", () -> { page--; populate(); });
        next = button(pageCenter + 32, bottom, 22, "next", () -> { page++; populate(); });
        button(wide - side, bottom, side, "back", this::onClose);
        populate();
    }

    private int footerY() { return LIST_TOP + visible * ROW + FOOTER - 20; }

    private String label(String kind) {
        String value = Entry.clean(name.getValue());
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

    private Button rowButton(int x, int y, int width, String key, Entry entry, Runnable action) {
        Button button = button(x, y, width, key, () -> {
            if (minecraft.screen == this && atlas.isCurrent(entry)) action.run();
        });
        actions.put(button, new RowAction(entry, key));
        return button;
    }

    private void targetButton(int x, int y, int width, String key, Entry entry, Point target) {
        Button action = rowButton(x, y, width, key, entry, () -> {
            if (entry.panorama()) atlas.view(this, entry);
            else atlas.navigate(target, entry.name());
        });
        action.setTooltip(Tooltip.create(AtlasUi.entryInfo(entry, target.coords())));
    }

    private void populate() {
        if (actions.containsKey(getFocused())) setFocused(null);
        actions.keySet().forEach(this::removeWidget);
        actions.clear();
        String search = filter.getValue().strip().toLowerCase(Locale.ROOT);
        var matches = atlas.entries().stream()
                .filter(e -> e.panorama() == panoramas)
                .filter(e -> (e.name() + " " + e.author() + " " + e.first().coords() + " " + e.last().coords())
                        .toLowerCase(Locale.ROOT).contains(search))
                .sorted(Comparator.comparingLong(Entry::created).reversed()).toList();
        matching = matches.size();
        pages = Math.max(1, (matching + visible - 1) / visible);
        page = Math.clamp(page, 0, pages - 1);
        prev.active = page > 0;
        next.active = page + 1 < pages;
        rows = matches.subList(page * visible, Math.min(matches.size(), (page + 1) * visible));
        for (int i = 0; i < rows.size(); i++) {
            Entry e = rows.get(i);
            int y = LIST_TOP + 5 + i * ROW;
            if (panoramas) {
                targetButton(wide - 103, y, 74, "view", e, e.first());
            } else {
                targetButton(wide - 138, y, 53, "start", e, e.first());
                targetButton(wide - 82, y, 53, "end", e, e.last());
            }
            if (atlas.canDelete(e)) {
                Button delete = rowButton(wide - 25, y, 20, "remove", e, () -> {
                    if (atlas.canDelete(e)) confirm("delete_confirm", e.name(), () -> atlas.delete(e));
                });
                delete.setTooltip(Tooltip.create(text("delete")));
            }
        }
    }

    @Override public void mouseMoved(double x, double y) {
        // Vanilla changes input type on click only. Let hover take over without clearing keyboard focus.
        if (minecraft.getLastInputType().isKeyboard() && actions.containsKey(getFocused())) {
            minecraft.setLastInputType(InputType.MOUSE);
        }
    }

    @Override public void setTooltipForNextRenderPass(List<FormattedCharSequence> lines,
                                                      ClientTooltipPositioner positioner, boolean override) {
        super.setTooltipForNextRenderPass(lines, AtlasUi.boundedTooltip(positioner), override);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy < 0 && next.active) next.onPress();
        else if (dy > 0 && prev.active) prev.onPress();
        return true;
    }

    @Override public void tick() {
        if (atlas != ClientAtlas.current()) {
            minecraft.setScreen(null);
            return;
        }
        if (revision == atlas.revision) return;
        var focused = getFocused();
        var selected = actions.get(focused);
        if (ready != atlas.ready || !panoramas && (recording != (atlas.track != null)
                || navigating != (atlas.navigation != null))) {
            rebuildWidgets();
            // Keep a surviving input instead of accepting vanilla's automatic focus on the other tab.
            setFocused(children().contains(focused) ? focused : null);
        } else {
            // Catalog-only changes must not disturb the caret or selection in either input.
            revision = atlas.revision;
            populate();
        }
        if (selected != null) setFocused(selected.findIn(actions));
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.renderBackground(g, mouseX, mouseY, delta);
        AtlasUi.dimWorld(g);
        int right = left + wide;
        g.renderOutline(currentTab.getX() - 1, top - 1, currentTab.getWidth() + 2, 22, AtlasUi.TEXT);
        var mode = text(atlas.shared ? "shared" : "local");
        g.drawString(font, mode, right - font.width(mode), top + 6, AtlasUi.TEXT);
        if (!panoramas && atlas.track != null) {
            String label = AtlasUi.widthLabel(atlas.track.roadWidth()).getString() + " · " + atlas.track.name();
            var line = AtlasUi.progress(font, "recording", label, (int) atlas.track.length(), actionX - 6);
            g.drawString(font, line, left, top + 32, MapPaths.ROAD);
        }
        int statusWidth = !panoramas && navigating ? wide - STOP_WIDTH - 6 : wide;
        Component status;
        if (panoramas) status = text(importError ? "import_error" : importing ? "importing" : "import_hint");
        else if (atlas.navigation != null) status = AtlasUi.progress(font, "route_status",
                atlas.navigation.name(), atlas.navigation.distance(), statusWidth);
        else status = text(atlas.track == null ? "navigation_hint" : "record_hint");
        g.drawCenteredString(font, AtlasUi.fit(font, status.getString(), statusWidth),
                left + statusWidth / 2, top + 52, importError ? AtlasUi.WARNING : AtlasUi.TEXT);
        g.drawString(font, text(panoramas ? "photo_list" : "road_list", matching), left, top + 73, AtlasUi.TEXT);
        int listY = top + LIST_TOP;
        AtlasUi.panel(g, left, listY, wide, visible * ROW + 2);
        if (rows.isEmpty()) {
            String key = !atlas.ready ? "loading" : !filter.getValue().isBlank() ? "no_match" : panoramas ? "empty_photos" : "empty_roads";
            g.drawCenteredString(font, text(key), width / 2, listY - 3 + visible * ROW / 2, AtlasUi.SECONDARY);
        }
        for (int i = 0; i < rows.size(); i++) {
            Entry e = rows.get(i);
            int y = listY + 1 + i * ROW;
            int available = wide - (panoramas ? 115 : 150);
            boolean hover = mouseX > left && mouseX < right - 1 && mouseY >= y && mouseY < y + ROW;
            boolean focused = getFocused() instanceof Button b && b.getY() == y + 4;
            if (hover || focused) g.fill(left + 1, y, right - 1, y + ROW, 0xff606060);
            if (i > 0) g.hLine(left + 1, right - 2, y, 0xff323232);
            g.drawString(font, AtlasUi.fit(font, e.name(), available), left + 6, y + 4,
                    panoramas ? AtlasUi.PHOTO : MapPaths.ROAD);
            String value = e.panorama() ? e.first().coords()
                    : AtlasUi.widthLabel(e.roadWidth()).getString() + " · " + text("blocks", (int) e.length()).getString();
            String detail = AtlasUi.detail(font, e.author(), " · ", value, available);
            g.drawString(font, detail, left + 6, y + 16, hover || focused ? AtlasUi.TEXT : AtlasUi.SECONDARY);
            if (hover && mouseX < left + 6 + available && (!panoramas || font.width(e.name()) > available
                    || !detail.equals(e.author() + " · " + value))) {
                int tooltipWidth = width - 32;
                String coords = AtlasUi.rowCoordinates(font, e, tooltipWidth);
                setTooltipForNextRenderPass(font.split(AtlasUi.entryInfo(e, coords), tooltipWidth));
            }
        }
        g.drawCenteredString(font, (page + 1) + " / " + pages, left + pageCenter, top + footerY() + 6, AtlasUi.TEXT);
    }
}
