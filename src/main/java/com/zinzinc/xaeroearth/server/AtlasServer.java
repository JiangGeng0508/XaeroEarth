package com.zinzinc.xaeroearth.server;

import com.zinzinc.xaeroearth.XaeroEarth;
import com.zinzinc.xaeroearth.model.AtlasStore;
import com.zinzinc.xaeroearth.model.DrawnRoad;
import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.PhotoTransfer;
import com.zinzinc.xaeroearth.model.Photos;
import com.zinzinc.xaeroearth.model.Point;
import com.zinzinc.xaeroearth.model.RoadWidth;
import com.zinzinc.xaeroearth.model.Track;
import com.zinzinc.xaeroearth.net.Packets;
import com.zinzinc.xaeroearth.net.Packets.*;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class AtlasServer {
    // All state is confined to the server thread. Only JPEG validation runs on a worker.
    private static final Map<ServerLevel, AtlasStore> STORES = new HashMap<>();
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private static final class Session {
        final ServerLevel level;
        final AtlasStore store;
        long nextSync, nextOpen, nextUpload, nextDraw;
        Track track;
        PhotoTransfer transfer;
        boolean validating;

        Session(ServerLevel level, AtlasStore store) {
            this.level = level;
            this.store = store;
        }
    }

    private AtlasServer() {}

    private static ResourceLocation dimension(ServerPlayer player) {
        return player.level().dimension().location();
    }

    private static Point position(ServerPlayer player) {
        return Packets.point(player.blockPosition());
    }

    private static void notice(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("xaeroearth." + key), true);
    }

    private static Session subscribe(ServerPlayer player) throws IOException {
        var level = player.serverLevel();
        Session session = SESSIONS.get(player.getUUID());
        if (session != null && session.level == level) return session;
        var store = STORES.get(level);
        if (store == null) {
            var root = level.getServer().getWorldPath(LevelResource.ROOT);
            var folder = DimensionType.getStorageFolder(level.dimension(), root);
            store = new AtlasStore(folder.resolve("data").resolve(XaeroEarth.MODID));
            STORES.put(level, store);
        }
        session = new Session(level, store);
        SESSIONS.put(player.getUUID(), session);
        return session;
    }

    private static void broadcast(ServerLevel level, UUID removed, List<Entry> added) {
        for (ServerPlayer other : level.players()) {
            Session s = SESSIONS.get(other.getUUID());
            if (s != null && s.level == level) {
                PacketDistributor.sendToPlayer(other, new Catalog(dimension(other), false, other.hasPermissions(2), removed, added));
            }
        }
    }

    public static void command(ServerPlayer player, Command message) {
        if (!dimension(player).equals(message.dimension())) return;
        try {
            Session session = subscribe(player);
            long now = session.level.getGameTime();
            switch (message.op()) {
                case SYNC -> {
                    if (now < session.nextSync) return;
                    session.nextSync = now + 20;
                    PacketDistributor.sendToPlayer(player, new Catalog(dimension(player), true, player.hasPermissions(2),
                            Packets.NONE, List.copyOf(session.store.entries())));
                }
                case START -> {
                    if (session.track != null || !player.isAlive()) return;
                    session.track = new Track(message.name(), position(player), message.roadWidth());
                    PacketDistributor.sendToPlayer(player, new Survey(dimension(player), State.START,
                            position(player), session.track.name(), session.track.roadWidth()));
                }
                case CANCEL -> stop(player, session, "cancelled");
                case SAVE -> {
                    if (session.track == null || !sample(player, session, true)) return;
                    if (session.track.points().size() < 2) {
                        notice(player, "too_short");
                        return;
                    }
                    if (publish(player, session, session.track.name(), session.track.points(),
                            session.track.roadWidth(), new byte[0])) {
                        stop(player, session, "saved");
                    }
                }
                case DELETE -> {
                    if (session.store.remove(message.id(), player.getUUID(), player.hasPermissions(2))) {
                        broadcast(session.level, message.id(), List.of());
                        notice(player, "deleted");
                    } else notice(player, "denied");
                }
                case OPEN -> {
                    if (now < session.nextOpen) {
                        notice(player, "wait");
                        return;
                    }
                    session.nextOpen = now + PhotoTransfer.OPEN_COOLDOWN;
                    var entry = session.store.get(message.id());
                    if (entry == null || !entry.panorama()) {
                        notice(player, "missing");
                        return;
                    }
                    Packets.sendPhoto(dimension(player), entry.id(), entry.first(), entry.name(),
                            session.store.image(entry.id()), part -> PacketDistributor.sendToPlayer(player, part));
                }
            }
        } catch (IOException e) {
            XaeroEarth.LOGGER.error("Atlas storage failed", e);
            notice(player, "io_error");
        }
    }

    private static boolean publish(ServerPlayer player, Session session, String name, List<Point> points,
                                   RoadWidth width, byte[] image) throws IOException {
        Entry entry = Entry.create(player.getUUID(), player.getGameProfile().getName(), name, points, width);
        if (!session.store.fits(entry)) {
            notice(player, "full");
            return false;
        }
        session.store.add(entry, image);
        broadcast(session.level, Packets.NONE, List.of(entry));
        return true;
    }

    public static void draw(ServerPlayer player, DrawRoad message) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || session.level != player.level() || !player.isAlive()
                || !dimension(player).equals(message.dimension())) return;
        long now = session.level.getGameTime();
        if (now < session.nextDraw) {
            notice(player, "wait");
            return;
        }
        session.nextDraw = now + 10;
        var points = DrawnRoad.sample(message.vertices());
        if (points.isEmpty() || message.vertices().stream().anyMatch(p -> session.level.isOutsideBuildHeight(p.y()))) {
            notice(player, "invalid_road");
            return;
        }
        try {
            if (publish(player, session, message.name(), points, message.roadWidth(), new byte[0])) notice(player, "saved");
        } catch (IOException e) {
            XaeroEarth.LOGGER.error("Could not save drawn road", e);
            notice(player, "io_error");
        }
    }

    public static void upload(ServerPlayer player, Part part) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || session.level != player.level() || !dimension(player).equals(part.dimension())
                || session.validating || !player.isAlive()) return;
        long now = session.level.getGameTime();
        if (part.offset() == 0) {
            if (now < session.nextUpload) {
                notice(player, "wait");
                return;
            }
            session.nextUpload = now + PhotoTransfer.UPLOAD_COOLDOWN;
            session.transfer = null;
            if (part.size() < 1 || part.size() > Photos.MAX_BYTES) return;
            Point anchor = position(player);
            if (anchor.squared(part.point()) > 4) {
                notice(player, "moved");
                return;
            }
            // Use the actual server position. The submitted coordinate only checks for movement since capture.
            session.transfer = new PhotoTransfer(part.id(), part.size(), anchor, part.name(), now);
        }
        PhotoTransfer transfer = session.transfer;
        if (transfer == null) return;
        if (transfer.expired(now) || !transfer.accept(part.id(), part.size(), part.offset(), part.data())) {
            session.transfer = null;
            notice(player, "invalid");
            return;
        }
        if (!transfer.complete()) return;
        session.transfer = null;
        session.validating = true;
        byte[] data = transfer.bytes();
        CompletableFuture.runAsync(() -> {
            try {
                Photos.decode(data);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, Util.backgroundExecutor()).whenCompleteAsync((ignored, error) -> {
            session.validating = false;
            if (SESSIONS.get(player.getUUID()) != session || player.level() != session.level) return;
            if (error != null) {
                notice(player, "invalid");
                return;
            }
            try {
                if (publish(player, session, transfer.name(), List.of(transfer.anchor()), RoadWidth.STANDARD, data)) {
                    notice(player, "uploaded");
                }
            } catch (IOException e) {
                XaeroEarth.LOGGER.error("Could not save panorama", e);
                notice(player, "io_error");
            }
        }, session.level.getServer());
    }

    private static void survey(ServerPlayer player, State state, String name) {
        PacketDistributor.sendToPlayer(player, new Survey(dimension(player), state, position(player), name));
    }

    private static void stop(ServerPlayer player, Session session, String key) {
        session.track = null;
        survey(player, State.STOP, "");
        notice(player, key);
    }

    private static boolean sample(ServerPlayer player, Session session, boolean finish) {
        switch (session.track.sample(position(player), finish)) {
            case ADDED -> survey(player, State.SAMPLE, "");
            case JUMP -> {
                stop(player, session, "jump");
                return false;
            }
            case FULL -> {
                if (!finish && player.tickCount % 100 == 0) notice(player, "track_full");
            }
            default -> {}
        }
        return true;
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) return;
        if (session.level != player.level()) {
            SESSIONS.remove(player.getUUID());
            return;
        }
        if (session.transfer != null && session.transfer.expired(session.level.getGameTime())) session.transfer = null;
        if (session.track != null) {
            if (player.isAlive()) sample(player, session, false);
            else stop(player, session, "cancelled");
        }
    }

    @SubscribeEvent
    public static void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        SESSIONS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        SESSIONS.clear();
        STORES.clear();
    }
}
