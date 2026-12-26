package com.zinzinc.xaeroearth.net;

import com.zinzinc.xaeroearth.model.*;
import com.zinzinc.xaeroearth.net.Packets.*;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PacketCodecTest {
    private final ResourceLocation dim = ResourceLocation.fromNamespaceAndPath("test", "world");
    private final Point anchor = new Point(123, -60, -456);
    private final UUID id = UUID.randomUUID();
    private final String name = "景".repeat(Entry.NAME_LENGTH);

    private <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T packet, int limit) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, packet);
            assertTrue(buf.readableBytes() < limit);
            T decoded = codec.decode(buf);
            assertEquals(0, buf.readableBytes());
            return decoded;
        } finally {
            buf.release();
        }
    }

    @Test void recordingRequestsAndServerSamplesKeepIdentityAndDimension() {
        for (Op op : Op.values()) {
            var cmd = new Command(dim, op, id, name);
            assertEquals(cmd, roundTrip(Command.CODEC, cmd, 32767));
        }
        for (State state : State.values()) {
            var sample = new Survey(dim, state, anchor, name);
            assertEquals(sample, roundTrip(Survey.CODEC, sample, 1048576));
        }
    }

    @Test void drawingPacketIsBoundedAndKeepsItsVertices() {
        var vertices = Collections.nCopies(DrawnRoad.MAX_VERTICES, anchor);
        var draw = new DrawRoad(dim, name, vertices);
        assertEquals(draw, roundTrip(DrawRoad.CODEC, draw, 32767));
        var oversized = new DrawRoad(dim, name, Collections.nCopies(DrawnRoad.MAX_VERTICES + 1, anchor));
        assertThrows(DecoderException.class, () -> roundTrip(DrawRoad.CODEC, oversized, 32767));
        assertThrows(DecoderException.class, () -> roundTrip(DrawRoad.CODEC, new DrawRoad(dim, name, List.of(anchor)), 32767));
    }

    @Test void widthsSurviveRecordingDrawingAndMixedCatalogs() {
        var entries = new ArrayList<Entry>();
        entries.add(Entry.create(id, "Dev", name, List.of(anchor)));
        for (RoadWidth width : RoadWidth.values()) {
            var start = roundTrip(Command.CODEC, new Command(dim, Op.START, id, name, width), 32767);
            var track = new Track(start.name(), anchor, start.roadWidth());
            var reply = new Survey(dim, State.START, anchor, track.name(), track.roadWidth());
            assertEquals(width, roundTrip(Survey.CODEC, reply, 1048576).roadWidth());
            track.sample(new Point(123, -60, -450), true);
            var draw = new DrawRoad(dim, name, track.points(), width);
            assertEquals(draw, roundTrip(DrawRoad.CODEC, draw, 32767));
            entries.add(Entry.create(id, "Dev", name, track.points(), track.roadWidth()));
        }
        var catalog = new Catalog(dim, true, false, Packets.NONE, entries);
        assertEquals(catalog, roundTrip(Catalog.CODEC, catalog, 1048576));
    }

    @Test void rejectsUnknownRoadWidth() {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            Command.CODEC.encode(buf, new Command(dim, Op.START, id, name));
            buf.setByte(buf.writerIndex() - 1, 255);
            assertThrows(DecoderException.class, () -> Command.CODEC.decode(buf));
        } finally {
            buf.release();
        }
    }

    @Test void maximumAtlasSnapshotFitsClientboundPayloadAndPreservesAllCoordinates() {
        var entries = new ArrayList<Entry>();
        int left = AtlasStore.MAX_SAMPLES;
        for (int i = 0; i < AtlasStore.MAX_ENTRIES; i++) {
            int count = Math.min(Entry.MAX_POINTS, left - (AtlasStore.MAX_ENTRIES - i - 1));
            entries.add(Entry.create(id, name, name, Collections.nCopies(count, anchor)));
            left -= count;
        }
        assertEquals(0, left);
        var catalog = new Catalog(dim, true, false, Packets.NONE, entries);
        assertEquals(catalog, roundTrip(Catalog.CODEC, catalog, 1048576));
        var delete = new Catalog(dim, false, true, id, List.of());
        assertEquals(delete, roundTrip(Catalog.CODEC, delete, 1048576));
    }

    @Test void maximumPhotoSurvivesServerboundFramingAndReassembly() {
        var bytes = new byte[Photos.MAX_BYTES];
        new Random(42).nextBytes(bytes);
        var transfer = new PhotoTransfer(id, bytes.length, anchor, name, 0);
        Packets.sendPhoto(dim, id, anchor, name, bytes, original -> {
            var part = roundTrip(Part.CODEC, original, 32767);
            assertEquals(dim, part.dimension());
            assertEquals(anchor, part.point());
            assertEquals(name, part.name());
            assertTrue(transfer.accept(part.id(), part.size(), part.offset(), part.data()));
        });
        assertArrayEquals(bytes, transfer.bytes());
    }

    @Test void oversizedCatalogAndPartAreRejectedByWireReader() {
        var bad = new Part(dim, id, anchor, name, Photos.MAX_BYTES, 0, new byte[PhotoTransfer.CHUNK + 1]);
        assertThrows(DecoderException.class, () -> roundTrip(Part.CODEC, bad, 32767));
        var entry = Entry.create(id, "Dev", name, List.of(anchor));
        var many = new Catalog(dim, false, false, id, Collections.nCopies(AtlasStore.MAX_ENTRIES + 1, entry));
        assertThrows(DecoderException.class, () -> roundTrip(Catalog.CODEC, many, 1048576));
    }
}
