package com.zinzinc.xaeroearth.model;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** A single point anchors a panorama. Two or more ordered points form a bidirectional road. */
public record Entry(UUID id, UUID owner, String author, String name, long created, List<Point> points,
                    RoadWidth roadWidth) {
    public static final int NAME_LENGTH = 32;
    public static final int MAX_POINTS = 4096;

    public Entry {
        Objects.requireNonNull(id);
        Objects.requireNonNull(owner);
        Objects.requireNonNull(roadWidth);
        author = clean(author);
        name = clean(name);
        points = List.copyOf(points);
        if (points.isEmpty() || points.size() > MAX_POINTS) throw new IllegalArgumentException("Invalid path length");
        if (points.size() == 1 && roadWidth != RoadWidth.STANDARD) throw new IllegalArgumentException("Width on panorama");
    }

    public Entry(UUID id, UUID owner, String author, String name, long created, List<Point> points) {
        this(id, owner, author, name, created, points, RoadWidth.STANDARD);
    }

    public static Entry create(UUID owner, String author, String name, List<Point> points) {
        return create(owner, author, name, points, RoadWidth.STANDARD);
    }

    public static Entry create(UUID owner, String author, String name, List<Point> points, RoadWidth width) {
        return new Entry(UUID.randomUUID(), owner, author, name, System.currentTimeMillis(), points, width);
    }

    public static String clean(String value) {
        String text = value.replaceAll("[\\p{Cc}\\p{Cf}§]", "").strip();
        int end = Math.min(text.length(), NAME_LENGTH);
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end);
    }

    public boolean panorama() {
        return points.size() == 1;
    }

    public Point first() {
        return points.getFirst();
    }

    public Point last() {
        return points.getLast();
    }

    public double length() {
        double length = 0;
        for (int i = 1; i < points.size(); i++) length += points.get(i - 1).distance(points.get(i));
        return length;
    }

    public void write(DataOutput output) throws IOException {
        output.writeLong(id.getMostSignificantBits());
        output.writeLong(id.getLeastSignificantBits());
        output.writeLong(owner.getMostSignificantBits());
        output.writeLong(owner.getLeastSignificantBits());
        output.writeUTF(author);
        output.writeUTF(name);
        output.writeLong(created);
        output.writeInt(points.size());
        for (Point point : points) {
            output.writeInt(point.x());
            output.writeInt(point.y());
            output.writeInt(point.z());
        }
        if (!panorama()) output.writeByte(roadWidth.id());
    }

    public static Entry read(DataInput input) throws IOException {
        return read(input, true);
    }

    static Entry read(DataInput input, boolean hasRoadWidth) throws IOException {
        UUID id = new UUID(input.readLong(), input.readLong());
        UUID owner = new UUID(input.readLong(), input.readLong());
        String author = input.readUTF(), name = input.readUTF();
        long created = input.readLong();
        int count = input.readInt();
        if (count < 1 || count > MAX_POINTS || author.length() > NAME_LENGTH || name.length() > NAME_LENGTH) {
            throw new IOException("Bad entry header");
        }
        List<Point> points = new ArrayList<>(count);
        for (int i = 0; i < count; i++) points.add(new Point(input.readInt(), input.readInt(), input.readInt()));
        RoadWidth width = hasRoadWidth && count > 1 ? RoadWidth.fromId(input.readUnsignedByte()) : RoadWidth.STANDARD;
        return new Entry(id, owner, author, name, created, points, width);
    }
}
