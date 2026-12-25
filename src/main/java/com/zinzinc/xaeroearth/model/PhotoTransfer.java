package com.zinzinc.xaeroearth.model;

import java.io.ByteArrayOutputStream;
import java.util.UUID;

/** One bounded, sequential transfer per peer. Never allocate the declared size up front. */
public final class PhotoTransfer {
    public static final int CHUNK = 24 * 1024;
    public static final int UPLOAD_COOLDOWN = 60;
    public static final int OPEN_COOLDOWN = 10;
    private final ByteArrayOutputStream data = new ByteArrayOutputStream();
    private final UUID id;
    private final int size;
    private final long started;
    private final Point anchor;
    private final String name;

    public PhotoTransfer(UUID id, int size, Point anchor, String name, long now) {
        if (size < 1 || size > Photos.MAX_BYTES) throw new IllegalArgumentException("Bad transfer size");
        this.id = id;
        this.size = size;
        this.anchor = anchor;
        this.name = Entry.clean(name);
        this.started = now;
    }

    public boolean accept(UUID id, int size, int offset, byte[] chunk) {
        if (!this.id.equals(id) || this.size != size || data.size() != offset ||
                chunk.length == 0 || chunk.length != Math.min(CHUNK, size - offset)) return false;
        data.writeBytes(chunk);
        return true;
    }

    public boolean expired(long now) { return now - started > 600; }
    public boolean complete() { return data.size() == size; }
    public Point anchor() { return anchor; }
    public String name() { return name; }

    public byte[] bytes() {
        if (!complete()) throw new IllegalStateException("Incomplete image");
        return data.toByteArray();
    }
}
