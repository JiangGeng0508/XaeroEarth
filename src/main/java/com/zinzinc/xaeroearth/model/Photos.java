package com.zinzinc.xaeroearth.model;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** A single six-face atlas. Face order is south, west, north, east, sky, ground. */
public final class Photos {
    public static final int SIDE = 512;
    public static final int WIDTH = SIDE * 3;
    public static final int HEIGHT = SIDE * 2;
    public static final int MAX_BYTES = 2 * 1024 * 1024;

    private Photos() {}

    public static byte[] encode(BufferedImage image) throws IOException {
        checkSize(image.getWidth(), image.getHeight());
        var out = new ByteArrayOutputStream();
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (var stream = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(stream);
            var params = writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(0.92f);
            writer.write(null, new IIOImage(image, null, null), params);
        } finally {
            writer.dispose();
        }
        if (out.size() > MAX_BYTES) throw new IOException("Image too large");
        return out.toByteArray();
    }

    public static BufferedImage decode(byte[] data) throws IOException {
        if (data.length == 0 || data.length > MAX_BYTES) throw new IOException("Invalid image length");
        var reader = ImageIO.getImageReadersByFormatName("jpeg").next();
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            reader.setInput(stream, true, true);
            checkSize(reader.getWidth(0), reader.getHeight(0));
            return reader.read(0);
        } finally {
            reader.dispose();
        }
    }

    private static void checkSize(int width, int height) throws IOException {
        if (width != WIDTH || height != HEIGHT) throw new IOException("Unexpected image dimensions");
    }
}
