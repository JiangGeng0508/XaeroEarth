package com.zinzinc.xaeroearth.model;

/** Map line widths in GUI units. The IDs are shared by saved roads and network packets. */
public enum RoadWidth {
    NARROW(1, 1.0f), STANDARD(0, 1.7f), WIDE(2, 3.4f);

    private final int id;
    private final float stroke;

    RoadWidth(int id, float stroke) {
        this.id = id;
        this.stroke = stroke;
    }

    public int id() { return id; }
    public float stroke() { return stroke; }

    public static RoadWidth fromId(int id) {
        return switch (id) {
            case 0 -> STANDARD;
            case 1 -> NARROW;
            case 2 -> WIDE;
            default -> throw new IllegalArgumentException("Unknown road width: " + id);
        };
    }
}
