package com.zinzinc.xaeroearth.net;

import com.zinzinc.xaeroearth.XaeroEarth;
import com.zinzinc.xaeroearth.client.ClientAtlas;
import com.zinzinc.xaeroearth.model.AtlasStore;
import com.zinzinc.xaeroearth.model.DrawnRoad;
import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.PhotoTransfer;
import com.zinzinc.xaeroearth.model.Point;
import com.zinzinc.xaeroearth.server.AtlasServer;
import io.netty.buffer.ByteBufInputStream;
import io.netty.buffer.ByteBufOutputStream;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.DirectionalPayloadHandler;

public final class Packets {
    public static final UUID NONE = new UUID(0, 0);
    public enum Op { SYNC, START, SAVE, CANCEL, OPEN, DELETE }
    public enum State { START, SAMPLE, STOP }

    private Packets() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        // Keep client references inside the handler bodies so a dedicated server never loads client classes.
        var registrar = event.registrar("1").optional();
        registrar.playToServer(Command.TYPE, Command.CODEC,
                (msg, ctx) -> AtlasServer.command((ServerPlayer) ctx.player(), msg));
        registrar.playToServer(DrawRoad.TYPE, DrawRoad.CODEC,
                (msg, ctx) -> AtlasServer.draw((ServerPlayer) ctx.player(), msg));
        registrar.playToClient(Catalog.TYPE, Catalog.CODEC,
                (msg, ctx) -> ClientAtlas.receive(msg));
        registrar.playToClient(Survey.TYPE, Survey.CODEC,
                (msg, ctx) -> ClientAtlas.receive(msg));
        registrar.playBidirectional(Part.TYPE, Part.CODEC,
                new DirectionalPayloadHandler<>((msg, ctx) -> ClientAtlas.receive(msg),
                        (msg, ctx) -> AtlasServer.upload((ServerPlayer) ctx.player(), msg)));
    }

    private static <T extends CustomPacketPayload> Type<T> packet(String name) {
        return new Type<>(ResourceLocation.fromNamespaceAndPath(XaeroEarth.MODID, name));
    }

    public static Point point(BlockPos p) {
        return new Point(p.getX(), p.getY(), p.getZ());
    }

    private static void writePoint(FriendlyByteBuf buf, Point p) {
        buf.writeInt(p.x()).writeInt(p.y()).writeInt(p.z());
    }

    private static Point readPoint(FriendlyByteBuf buf) {
        return new Point(buf.readInt(), buf.readInt(), buf.readInt());
    }

    public record Command(ResourceLocation dimension, Op op, UUID id, String name) implements CustomPacketPayload {
        public static final Type<Command> TYPE = packet("command");
        static final StreamCodec<FriendlyByteBuf, Command> CODEC = StreamCodec.ofMember(Command::write, Command::read);
        @Override public Type<Command> type() { return TYPE; }

        private void write(FriendlyByteBuf buf) {
            buf.writeResourceLocation(dimension);
            buf.writeEnum(op);
            buf.writeUUID(id);
            buf.writeUtf(name, Entry.NAME_LENGTH);
        }

        private static Command read(FriendlyByteBuf buf) {
            return new Command(buf.readResourceLocation(), buf.readEnum(Op.class), buf.readUUID(), buf.readUtf(Entry.NAME_LENGTH));
        }
    }

    public record DrawRoad(ResourceLocation dimension, String name, List<Point> vertices) implements CustomPacketPayload {
        public static final Type<DrawRoad> TYPE = packet("draw_road");
        static final StreamCodec<FriendlyByteBuf, DrawRoad> CODEC = StreamCodec.ofMember(DrawRoad::write, DrawRoad::read);
        @Override public Type<DrawRoad> type() { return TYPE; }

        private void write(FriendlyByteBuf buf) {
            buf.writeResourceLocation(dimension);
            buf.writeUtf(name, Entry.NAME_LENGTH);
            buf.writeVarInt(vertices.size());
            for (Point p : vertices) writePoint(buf, p);
        }

        private static DrawRoad read(FriendlyByteBuf buf) {
            var dim = buf.readResourceLocation();
            String name = buf.readUtf(Entry.NAME_LENGTH);
            int count = buf.readVarInt();
            if (count < 2 || count > DrawnRoad.MAX_VERTICES) throw new DecoderException("Invalid road vertex count");
            var vertices = new ArrayList<Point>(count);
            for (int i = 0; i < count; i++) vertices.add(readPoint(buf));
            return new DrawRoad(dim, name, List.copyOf(vertices));
        }
    }

    /** Full snapshot on entry, then only additions and removals. Image data is always requested separately. */
    public record Catalog(ResourceLocation dimension, boolean reset, boolean operator, UUID removed,
                          List<Entry> entries) implements CustomPacketPayload {
        public static final Type<Catalog> TYPE = packet("catalog");
        static final StreamCodec<FriendlyByteBuf, Catalog> CODEC = StreamCodec.ofMember(Catalog::write, Catalog::read);
        @Override public Type<Catalog> type() { return TYPE; }

        private void write(FriendlyByteBuf buf) {
            buf.writeResourceLocation(dimension);
            buf.writeBoolean(reset);
            buf.writeBoolean(operator);
            buf.writeUUID(removed);
            buf.writeVarInt(entries.size());
            try (var out = new ByteBufOutputStream(buf)) {
                for (Entry entry : entries) entry.write(out);
            } catch (IOException e) {
                throw new EncoderException(e);
            }
        }

        private static Catalog read(FriendlyByteBuf buf) {
            ResourceLocation dim = buf.readResourceLocation();
            boolean reset = buf.readBoolean(), operator = buf.readBoolean();
            UUID removed = buf.readUUID();
            int count = buf.readVarInt();
            if (count < 0 || count > AtlasStore.MAX_ENTRIES) throw new DecoderException("Invalid catalog length");
            List<Entry> list = new ArrayList<>(count);
            try (var input = new ByteBufInputStream(buf)) {
                int total = 0;
                for (int i = 0; i < count; i++) {
                    Entry entry = Entry.read(input);
                    total += entry.points().size();
                    if (total > AtlasStore.MAX_SAMPLES) throw new DecoderException("Too many samples");
                    list.add(entry);
                }
            } catch (IOException e) {
                throw new DecoderException(e);
            }
            return new Catalog(dim, reset, operator, removed, list);
        }
    }

    public record Survey(ResourceLocation dimension, State state, Point point, String name) implements CustomPacketPayload {
        public static final Type<Survey> TYPE = packet("survey");
        static final StreamCodec<FriendlyByteBuf, Survey> CODEC = StreamCodec.ofMember(Survey::write, Survey::read);
        @Override public Type<Survey> type() { return TYPE; }

        private void write(FriendlyByteBuf buf) {
            buf.writeResourceLocation(dimension);
            buf.writeEnum(state);
            writePoint(buf, point);
            buf.writeUtf(name, Entry.NAME_LENGTH);
        }

        private static Survey read(FriendlyByteBuf buf) {
            return new Survey(buf.readResourceLocation(), buf.readEnum(State.class), readPoint(buf), buf.readUtf(Entry.NAME_LENGTH));
        }
    }

    public record Part(ResourceLocation dimension, UUID id, Point point, String name, int size,
                       int offset, byte[] data) implements CustomPacketPayload {
        public static final Type<Part> TYPE = packet("image");
        static final StreamCodec<FriendlyByteBuf, Part> CODEC = StreamCodec.ofMember(Part::write, Part::read);
        @Override public Type<Part> type() { return TYPE; }

        private void write(FriendlyByteBuf buf) {
            buf.writeResourceLocation(dimension);
            buf.writeUUID(id);
            writePoint(buf, point);
            buf.writeUtf(name, Entry.NAME_LENGTH);
            buf.writeVarInt(size);
            buf.writeVarInt(offset);
            buf.writeByteArray(data);
        }

        private static Part read(FriendlyByteBuf buf) {
            return new Part(buf.readResourceLocation(), buf.readUUID(), readPoint(buf), buf.readUtf(Entry.NAME_LENGTH),
                    buf.readVarInt(), buf.readVarInt(), buf.readByteArray(PhotoTransfer.CHUNK));
        }
    }

    public static void sendPhoto(ResourceLocation dim, UUID id, Point point, String name, byte[] bytes, Consumer<Part> send) {
        for (int offset = 0; offset < bytes.length; offset += PhotoTransfer.CHUNK) {
            var part = Arrays.copyOfRange(bytes, offset, Math.min(bytes.length, offset + PhotoTransfer.CHUNK));
            send.accept(new Part(dim, id, point, name, bytes.length, offset, part));
        }
    }
}
