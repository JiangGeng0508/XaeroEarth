package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.XaeroEarth;
import com.zinzinc.xaeroearth.model.AtlasStore;
import com.zinzinc.xaeroearth.model.DrawnRoad;
import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.Navigation;
import com.zinzinc.xaeroearth.model.PhotoTransfer;
import com.zinzinc.xaeroearth.model.Photos;
import com.zinzinc.xaeroearth.model.Point;
import com.zinzinc.xaeroearth.model.RoadGraph;
import com.zinzinc.xaeroearth.model.RoadWidth;
import com.zinzinc.xaeroearth.model.Track;
import com.zinzinc.xaeroearth.net.Packets;
import com.zinzinc.xaeroearth.net.Packets.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ClientAtlas {
    private static ClientAtlas current;
    private final Minecraft mc = Minecraft.getInstance();
    private final ClientLevel level;
    final ResourceLocation dimension;
    final boolean shared;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    private AtlasStore local;
    private RoadGraph graph;
    private List<RoadSection> roadSections;
    private PhotoTransfer download;
    private boolean operator;
    private int ticks, nextUpload, nextOpen;
    private UUID pendingView;
    private int samples;
    private final XaeroTargetPoint xaeroTarget = new XaeroTargetPoint();
    final NavigationVoice voice = new NavigationVoice();
    int revision;
    boolean ready;
    boolean lastPanoramas = true;
    Track track;
    Navigation navigation;

    private ClientAtlas(ClientLevel level) {
        this.level = level;
        dimension = level.dimension().location();
        shared = mc.isLocalServer() || mc.getConnection().hasChannel(Command.TYPE);
        if (shared) {
            command(Op.SYNC, Packets.NONE, "");
        } else {
            // Do not send any custom payloads to a server that has not negotiated this channel.
            var server = mc.getCurrentServer();
            String address = server != null ? server.ip : mc.getConnection().getConnection().getRemoteAddress().toString();
            String world = UUID.nameUUIDFromBytes(address.getBytes(StandardCharsets.UTF_8)).toString();
            String dim = UUID.nameUUIDFromBytes(dimension.toString().getBytes(StandardCharsets.UTF_8)).toString();
            var folder = mc.gameDirectory.toPath().resolve(XaeroEarth.MODID).resolve(world).resolve(dim);
            try {
                local = new AtlasStore(folder);
                for (Entry entry : local.entries()) entries.put(entry.id(), entry);
                countSamples();
                ready = true;
            } catch (IOException e) {
                storageFailure(e);
            }
        }
    }

    public static ClientAtlas current() { return current; }

    public static void reset() {
        if (current == null) return;
        current.xaeroTarget.clear();
        current.voice.close();
        current = null;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getConnection() == null) {
            reset();
            return;
        }
        if (current == null || current.level != mc.level) {
            reset();
            current = new ClientAtlas(mc.level);
        }
        current.advance();
    }

    private void advance() {
        ticks++;
        if (shared && !ready && ticks % 100 == 0) command(Op.SYNC, Packets.NONE, "");
        if (!shared && track != null) {
            if (!mc.player.isAlive()) {
                track = null;
                notice("cancelled");
                revision++;
            } else sample(false);
        }
        if (navigation != null) {
            navigation.update(position());
            if (navigation.instruction() == Navigation.Instruction.ARRIVED) stop("arrived");
            else if (navigation.instruction() == Navigation.Instruction.DISCONNECTED) stop("disconnected");
            else voice.update(navigation);
        }
        if (download != null && download.expired(ticks)) download = null;
        if (pendingView != null && ticks >= nextOpen) {
            if (mc.screen instanceof PanoramaScreen viewer && viewer.expects(pendingView)) {
                command(Op.OPEN, pendingView, "");
                nextOpen = ticks + PhotoTransfer.OPEN_COOLDOWN;
            }
            pendingView = null;
        }
    }

    private static boolean active(ResourceLocation dimension) {
        return current != null && current.level == current.mc.level && current.dimension.equals(dimension);
    }

    public static void receive(Catalog message) {
        if (!active(message.dimension())) return;
        var atlas = current;
        boolean roadsChanged = message.reset();
        if (message.reset()) atlas.entries.clear();
        atlas.operator = message.operator();
        Entry removed = atlas.entries.remove(message.removed());
        if (removed != null && !removed.panorama()) roadsChanged = true;
        for (Entry entry : message.entries()) {
            Entry previous = atlas.entries.put(entry.id(), entry);
            if (!entry.panorama() || previous != null && !previous.panorama()) roadsChanged = true;
        }
        atlas.ready = true;
        atlas.changed(roadsChanged);
    }

    private void changed(boolean roadsChanged) {
        revision++;
        countSamples();
        if (!roadsChanged) return;
        graph = null;
        roadSections = null;
        if (navigation != null) {
            xaeroTarget.clear();
            navigation = new Navigation(graph(), position(), navigation.destination(), navigation.name());
            setXaeroTarget();
        }
    }

    private void countSamples() {
        samples = entries.values().stream().mapToInt(e -> e.points().size()).sum();
    }

    public static void receive(Survey message) {
        if (!active(message.dimension())) return;
        switch (message.state()) {
            case START -> current.track = new Track(message.name(), message.point(), message.roadWidth());
            case SAMPLE -> {
                if (current.track != null) current.track.sample(message.point(), true);
            }
            case STOP -> current.track = null;
        }
        if (message.state() != State.SAMPLE) current.revision++;
    }

    public static void receive(Part part) {
        if (!active(part.dimension()) || !(current.mc.screen instanceof PanoramaScreen viewer)
                || !viewer.expects(part.id())) return;
        if (part.offset() == 0 && part.size() > 0 && part.size() <= Photos.MAX_BYTES) {
            current.download = new PhotoTransfer(part.id(), part.size(), part.point(), part.name(), current.ticks);
        }
        var transfer = current.download;
        if (transfer == null || !transfer.accept(part.id(), part.size(), part.offset(), part.data())) {
            current.download = null;
            viewer.failed();
        } else if (transfer.complete()) {
            current.download = null;
            viewer.decode(transfer.bytes());
        }
    }

    private void command(Op op, UUID id, String name) {
        PacketDistributor.sendToServer(new Command(dimension, op, id, Entry.clean(name)));
    }

    Point position() { return Packets.point(mc.player.blockPosition()); }
    Collection<Entry> entries() { return entries.values(); }

    boolean isCurrent() {
        return this == current && mc.level == level && mc.player != null;
    }

    // A catalog update can arrive while a list, context menu or confirmation is open.
    boolean isCurrent(Entry entry) {
        return isCurrent() && entry.equals(entries.get(entry.id()));
    }

    List<RoadSection> roadSections() {
        if (roadSections == null) roadSections = RoadSection.split(entries.values());
        return roadSections;
    }

    boolean canDelete(Entry entry) { return operator || entry.owner().equals(mc.player.getUUID()); }

    static Component text(String key, Object... args) {
        return Component.translatable("xaeroearth." + key, args);
    }

    void notice(String key) {
        if (mc.player != null) mc.player.displayClientMessage(text(key), true);
    }

    private void storageFailure(IOException e) {
        XaeroEarth.LOGGER.error("Local atlas operation failed", e);
        notice("io_error");
    }

    public void open(Screen parent) {
        mc.setScreen(new AtlasScreen(this, parent, lastPanoramas && track == null && navigation == null));
    }

    public void view(Screen parent, Entry entry) {
        var viewer = new PanoramaScreen(this, parent, entry, null);
        mc.setScreen(viewer);
        download = null;
        // Quickly backing out of one view and opening another must not trip the server cooldown.
        if (shared) pendingView = entry.id();
        else {
            try {
                viewer.decode(local.image(entry.id()));
            } catch (IOException e) {
                viewer.failed();
                storageFailure(e);
            }
        }
    }

    Entry preview(String name) {
        return Entry.create(mc.player.getUUID(), mc.player.getGameProfile().getName(), name, List.of(position()));
    }

    void capture(Screen parent, String name) {
        if (mc.getCameraEntity() != mc.player || !mc.player.isAlive() || mc.player.isSleeping()) {
            notice("camera_error");
            return;
        }
        Entry preview = preview(name);
        mc.setScreen(null);
        try {
            mc.setScreen(new PanoramaScreen(this, parent, preview, Capture.take(mc)));
        } catch (RuntimeException e) {
            XaeroEarth.LOGGER.error("Could not capture panorama", e);
            notice("camera_error");
        }
    }

    String uploadBlocker(Entry preview) {
        if (this != current || mc.level != level || mc.player == null || !mc.player.isAlive()
                || preview.first().squared(position()) > 4) return "moved";
        if (entries.size() >= AtlasStore.MAX_ENTRIES || samples >= AtlasStore.MAX_SAMPLES) return "full";
        if (ticks < nextUpload) return "wait";
        return null;
    }

    boolean upload(Entry preview, byte[] data) {
        if (data == null || uploadBlocker(preview) != null) return false;
        if (shared) {
            Packets.sendPhoto(dimension, preview.id(), preview.first(), preview.name(), data, PacketDistributor::sendToServer);
            nextUpload = ticks + PhotoTransfer.UPLOAD_COOLDOWN;
            notice("uploading");
            return true;
        }
        return saveLocal(preview, data);
    }

    void delete(Entry entry) {
        if (!isCurrent(entry) || !canDelete(entry)) return;
        if (shared) command(Op.DELETE, entry.id(), "");
        else {
            try {
                if (local.remove(entry.id(), mc.player.getUUID(), false)) {
                    entries.remove(entry.id());
                    changed(!entry.panorama());
                    notice("deleted");
                }
            } catch (IOException e) {
                storageFailure(e);
            }
        }
    }

    private boolean saveLocal(Entry entry, byte[] data) {
        if (!local.fits(entry)) {
            notice("full");
            return false;
        }
        try {
            local.add(entry, data);
            entries.put(entry.id(), entry);
            changed(!entry.panorama());
            notice("saved");
            return true;
        } catch (IOException e) {
            storageFailure(e);
            return false;
        }
    }

    boolean canDraw() {
        return isCurrent() && ready && mc.player.isAlive()
                && (!shared || mc.isLocalServer() || mc.getConnection().hasChannel(DrawRoad.TYPE));
    }

    boolean saveDrawing(String name, List<Point> vertices, RoadWidth width) {
        if (!canDraw()) return false;
        var points = DrawnRoad.sample(vertices);
        if (points.isEmpty() || vertices.stream().anyMatch(p -> level.isOutsideBuildHeight(p.y()))) return false;
        if (entries.size() >= AtlasStore.MAX_ENTRIES || samples + points.size() > AtlasStore.MAX_SAMPLES) {
            notice("full");
            return false;
        }
        if (shared) {
            PacketDistributor.sendToServer(new DrawRoad(dimension, Entry.clean(name), List.copyOf(vertices), width));
            return true;
        }
        return saveLocal(Entry.create(mc.player.getUUID(), mc.player.getGameProfile().getName(), name, points, width),
                new byte[0]);
    }

    void record(String name, RoadWidth width) {
        if (shared) PacketDistributor.sendToServer(new Command(dimension, Op.START, Packets.NONE, Entry.clean(name), width));
        else track = new Track(name, position(), width);
    }

    private void sample(boolean finish) {
        switch (track.sample(position(), finish)) {
            case JUMP -> {
                track = null;
                notice("jump");
                revision++;
            }
            case FULL -> {
                if (!finish && ticks % 100 == 0) notice("track_full");
            }
            default -> {}
        }
    }

    void finish(boolean save) {
        if (shared) command(save ? Op.SAVE : Op.CANCEL, Packets.NONE, "");
        else if (!save) {
            track = null;
            notice("cancelled");
        } else if (track != null) {
            sample(true);
            if (track == null) return;
            if (track.points().size() < 2) {
                notice("too_short");
                return;
            }
            var road = Entry.create(mc.player.getUUID(), mc.player.getGameProfile().getName(), track.name(),
                    track.points(), track.roadWidth());
            if (saveLocal(road, new byte[0])) track = null;
        }
    }

    private RoadGraph graph() {
        if (graph == null) graph = new RoadGraph(entries.values());
        return graph;
    }

    public void navigateMap(int x, int y, int z) {
        if (Math.abs((long) x) > 30_000_000 || Math.abs((long) z) > 30_000_000) return;
        Point target = Math.abs((long) y) > 4096 ? graph().destinationAt(x, z, position().y()) : new Point(x, y, z);
        navigate(target, x + ", " + z);
    }

    void navigate(Point destination, String name) {
        mc.setScreen(null);
        xaeroTarget.clear();
        if (graph().isEmpty()) {
            notice("no_roads");
            return;
        }
        navigation = new Navigation(graph(), position(), destination, name);
        setXaeroTarget();
        voice.start(navigation);
    }

    private void setXaeroTarget() {
        if (navigation != null && navigation.instruction() != Navigation.Instruction.ARRIVED
                && navigation.instruction() != Navigation.Instruction.DISCONNECTED) {
            xaeroTarget.set(navigation.destination(), navigation.name());
        }
    }

    void stop(String key) {
        xaeroTarget.clear();
        navigation = null;
        revision++;
        // displayClientMessage also forwards overlays to the global narrator.
        Component message = text(key);
        mc.gui.setOverlayMessage(message, false);
        voice.stopped(message);
    }
}
