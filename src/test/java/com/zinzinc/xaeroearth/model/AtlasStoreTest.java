package com.zinzinc.xaeroearth.model;

import java.awt.image.BufferedImage;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AtlasStoreTest {
    @TempDir Path folder;
    private final UUID owner = UUID.randomUUID();
    private final Point start = new Point(-23, 70, 90);

    @Test void reloadsRoadAndPhotoAndEnforcesOwnership() throws IOException {
        var store = new AtlasStore(folder);
        var road = Entry.create(owner, "Kuro", "林间小道", List.of(start, new Point(-25, 71, 90)));
        var photo = Entry.create(owner, "Kuro", "West", List.of(start));
        byte[] image = Photos.encode(new BufferedImage(Photos.WIDTH, Photos.HEIGHT, BufferedImage.TYPE_INT_RGB));
        store.add(road, new byte[0]);
        store.add(photo, image);
        assertThrows(IOException.class, () -> store.add(road, new byte[0]));
        var reload = new AtlasStore(folder);
        assertEquals(road, reload.get(road.id()));
        assertEquals(photo, reload.get(photo.id()));
        assertArrayEquals(image, reload.image(photo.id()));
        assertThrows(IOException.class, () -> reload.image(road.id()));
        assertEquals(Photos.WIDTH, Photos.decode(reload.image(photo.id())).getWidth());
        assertFalse(reload.remove(photo.id(), UUID.randomUUID(), false));
        assertTrue(reload.remove(photo.id(), owner, false));
        assertTrue(reload.remove(road.id(), UUID.randomUUID(), true));
        assertTrue(new AtlasStore(folder).entries().isEmpty());
    }

    @Test void rejectsBadFilesAndIsolatesDimensions() throws IOException {
        var store = new AtlasStore(folder);
        var road = Entry.create(owner, "Player", "Trip", List.of(start, new Point(0, 64, 0)));
        store.add(road, new byte[0]);
        Files.write(folder.resolve("bad.xea"), new byte[1]);
        assertEquals(1, new AtlasStore(folder).entries().size());
        assertTrue(new AtlasStore(folder.resolve("nether")).entries().isEmpty());
        assertThrows(IOException.class, () -> Photos.decode(new byte[12]));
        assertThrows(IOException.class, () -> Photos.encode(new BufferedImage(2, 3, BufferedImage.TYPE_INT_RGB)));
    }

    @Test void oldRoadsKeepTheirOriginalStrokeAlongsideNewWidthsAndPhotos() throws IOException {
        var points = List.of(start, new Point(-25, 71, 90));
        var legacy = Entry.create(owner, "Kuro", "旧路", points);
        var photo = Entry.create(owner, "Kuro", "View", List.of(start));
        byte[] image = {12, 34, 56};
        writeVersionOne(legacy, new byte[0]);
        writeVersionOne(photo, image);
        var store = new AtlasStore(folder);
        assertEquals(RoadWidth.STANDARD, store.get(legacy.id()).roadWidth());
        assertArrayEquals(image, store.image(photo.id()));
        for (RoadWidth width : RoadWidth.values()) {
            var road = Entry.create(owner, "Kuro", "Road", points, width);
            store.add(road, new byte[0]);
        }
        var reopened = new AtlasStore(folder);
        assertEquals(5, reopened.entries().size());
        for (Entry entry : store.entries()) assertEquals(entry, reopened.get(entry.id()));
        assertArrayEquals(image, reopened.image(photo.id()));
    }

    // The original format has no width byte between the points and image size.
    private void writeVersionOne(Entry entry, byte[] image) throws IOException {
        try (var out = new DataOutputStream(Files.newOutputStream(folder.resolve(entry.id() + ".xea")))) {
            out.writeInt(0x58454101);
            for (UUID uuid : List.of(entry.id(), entry.owner())) {
                out.writeLong(uuid.getMostSignificantBits());
                out.writeLong(uuid.getLeastSignificantBits());
            }
            out.writeUTF(entry.author());
            out.writeUTF(entry.name());
            out.writeLong(entry.created());
            out.writeInt(entry.points().size());
            for (var point : entry.points()) {
                out.writeInt(point.x());
                out.writeInt(point.y());
                out.writeInt(point.z());
            }
            out.writeInt(image.length);
            out.write(image);
        }
    }

    @Test void boundsChunksAndRejectsMixedOrOutOfOrderTransfers() {
        var id = UUID.randomUUID();
        byte[] data = new byte[PhotoTransfer.CHUNK + 4];
        Arrays.fill(data, (byte) 11);
        var transfer = new PhotoTransfer(id, data.length, start, "View", 10);
        byte[] first = Arrays.copyOf(data, PhotoTransfer.CHUNK);
        assertFalse(transfer.accept(UUID.randomUUID(), data.length, 0, first));
        assertFalse(transfer.accept(id, data.length, 1, first));
        assertThrows(IllegalStateException.class, transfer::bytes);
        assertTrue(transfer.accept(id, data.length, 0, first));
        assertFalse(transfer.accept(id, data.length, 0, first));
        assertTrue(transfer.accept(id, data.length, first.length, Arrays.copyOfRange(data, first.length, data.length)));
        assertTrue(transfer.complete());
        assertArrayEquals(data, transfer.bytes());
        assertTrue(transfer.expired(611));
        assertThrows(IllegalArgumentException.class, () -> new PhotoTransfer(id, Photos.MAX_BYTES + 1, start, "", 0));
    }

    @Test void sampleBudgetIsRecoveredAfterDeletingARoad() throws IOException {
        var store = new AtlasStore(folder);
        var path = java.util.Collections.nCopies(Entry.MAX_POINTS, start);
        for (int i = 0; i < AtlasStore.MAX_SAMPLES / Entry.MAX_POINTS; i++) {
            store.add(Entry.create(owner, "Tester", "Road " + i, path), new byte[0]);
        }
        var next = Entry.create(owner, "Tester", "More", path);
        assertFalse(store.fits(next));
        assertTrue(store.remove(store.entries().iterator().next().id(), owner, false));
        assertTrue(store.fits(next));
    }

    @Test void expiredAndOversizedTransfersDoNotReturnPartialData() {
        byte[] bytes = new byte[PhotoTransfer.CHUNK + 1];
        var transfer = new PhotoTransfer(owner, bytes.length, start, "late", 2);
        assertFalse(transfer.accept(owner, bytes.length, 0, bytes));
        assertFalse(transfer.expired(602));
        assertTrue(transfer.expired(603));
        assertThrows(IllegalStateException.class, transfer::bytes);
    }
}
