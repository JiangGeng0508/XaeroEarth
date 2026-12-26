package com.zinzinc.xaeroearth.model;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A directory belongs to exactly one world and dimension. Each file has a small metadata
 * header followed by an optional JPEG. Opening a map never loads the images into memory.
 */
public final class AtlasStore {
    private static final int MAGIC_V1 = 0x58454101;
    private static final int MAGIC = 0x58454102; // XEA, format version 2 adds road widths
    public static final int MAX_ENTRIES = 1024;
    public static final int MAX_SAMPLES = 60_000;
    private static final System.Logger LOG = System.getLogger(AtlasStore.class.getName());

    private final Path directory;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    private int samples;

    public AtlasStore(Path directory) throws IOException {
        this.directory = directory;
        if (!Files.isDirectory(directory)) return;
        try (var files = Files.newDirectoryStream(directory, "*.xea")) {
            for (Path file : files) {
                try (var in = open(file)) {
                    Entry entry = readHeader(in);
                    int size = in.readInt();
                    if (!file.equals(path(entry.id())) || size < 0 || size > Photos.MAX_BYTES ||
                            entry.panorama() != (size > 0) || in.available() != size || !fits(entry)) {
                        throw new IOException("Invalid or oversized entry");
                    }
                    index(entry);
                } catch (IOException | IllegalArgumentException e) {
                    LOG.log(System.Logger.Level.WARNING, "Skipping invalid atlas file " + file, e);
                }
            }
        }
    }

    private static DataInputStream open(Path file) throws IOException {
        return new DataInputStream(new BufferedInputStream(Files.newInputStream(file)));
    }

    private static Entry readHeader(DataInputStream in) throws IOException {
        return switch (in.readInt()) {
            case MAGIC_V1 -> Entry.read(in, false);
            case MAGIC -> Entry.read(in);
            default -> throw new IOException("Unknown atlas version");
        };
    }

    private Path path(UUID id) {
        return directory.resolve(id + ".xea");
    }

    public Collection<Entry> entries() {
        return Collections.unmodifiableCollection(entries.values());
    }

    public Entry get(UUID id) {
        return entries.get(id);
    }

    public boolean fits(Entry entry) {
        return !entries.containsKey(entry.id()) && entries.size() < MAX_ENTRIES &&
                samples + entry.points().size() <= MAX_SAMPLES;
    }

    private void index(Entry entry) {
        entries.put(entry.id(), entry);
        samples += entry.points().size();
    }

    public void add(Entry entry, byte[] image) throws IOException {
        if (!fits(entry) || entry.panorama() != (image.length > 0) || image.length > Photos.MAX_BYTES) {
            throw new IOException("Invalid entry or atlas full");
        }
        Files.createDirectories(directory);
        Path tmp = Files.createTempFile(directory, "pending-", ".tmp");
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                out.writeInt(MAGIC);
                entry.write(out);
                out.writeInt(image.length);
                out.write(image);
            }
            try {
                Files.move(tmp, path(entry.id()), StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, path(entry.id()));
            }
            index(entry);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    public byte[] image(UUID id) throws IOException {
        Entry entry = entries.get(id);
        if (entry == null || !entry.panorama()) throw new IOException("Missing panorama");
        try (var in = open(path(id))) {
            if (!entry.equals(readHeader(in))) throw new IOException("Changed header");
            int size = in.readInt();
            if (size <= 0 || size > Photos.MAX_BYTES) throw new IOException("Bad image length");
            byte[] data = new byte[size];
            in.readFully(data);
            return data;
        }
    }

    public boolean remove(UUID id, UUID actor, boolean operator) throws IOException {
        Entry entry = entries.get(id);
        if (entry == null || !operator && !entry.owner().equals(actor)) return false;
        Files.delete(path(id));
        entries.remove(id);
        samples -= entry.points().size();
        return true;
    }
}
