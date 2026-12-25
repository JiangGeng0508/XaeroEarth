package com.zinzinc.xaeroearth.model;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageInputStream;

/** Convert a user-selected, full-sphere equirectangular picture to the regular six-face atlas. */
public final class PanoramaImport {
    static final int MAX_FILE_BYTES = 32 * 1024 * 1024;
    static final int MAX_WIDTH = 8192;

    private PanoramaImport() {}

    public static BufferedImage read(Path path, float centerYaw) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > MAX_FILE_BYTES) {
            throw new IOException("Invalid panorama file or file too large");
        }
        BufferedImage source;
        try (var input = new FileImageInputStream(path.toFile())) {
            int signature = input.readUnsignedShort();
            String format = switch (signature) {
                case 0xffd8 -> "jpeg";
                case 0x8950 -> "png";
                default -> throw new IOException("Expected JPEG or PNG");
            };
            input.seek(0);
            var reader = ImageIO.getImageReadersByFormatName(format).next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width > MAX_WIDTH || width != height * 2L) throw new IOException("Expected a 2:1 panorama");
                // Bound the decoder's output even when the input is an 8K photograph.
                int step = Math.max(1, width / (4 * Photos.SIDE));
                var params = reader.getDefaultReadParam();
                params.setSourceSubsampling(step, step, 0, 0);
                source = reader.read(0, params);
            } finally {
                reader.dispose();
            }
        }
        return project(source, centerYaw);
    }

    static BufferedImage project(BufferedImage source, float centerYaw) {
        int width = source.getWidth(), height = source.getHeight();
        int[] rgb = source.getRGB(0, 0, width, height, null, 0, width);
        // Flatten transparency onto black so hidden RGB in transparent pixels cannot be shared.
        if (source.getColorModel().hasAlpha()) {
            for (int i = 0; i < rgb.length; i++) rgb[i] = blend(0, rgb[i], (rgb[i] >>> 24) / 255.0);
        }
        var result = new BufferedImage(Photos.WIDTH, Photos.HEIGHT, BufferedImage.TYPE_INT_RGB);
        double center = 0.5 - Math.IEEEremainder(centerYaw, 360) / 360;
        int side = Photos.SIDE;
        for (int y = 0; y < side; y++) {
            double v = (2 * y + 1.0) / side - 1;
            for (int x = 0; x < side; x++) {
                double u = (2 * x + 1.0) / side - 1;
                // Same orientation as Capture and PanoramaTexture. Positive yaw turns south to west.
                double longitude = center + Math.atan(u) / (2 * Math.PI);
                double latitude = 0.5 + Math.atan2(v, Math.sqrt(1 + u * u)) / Math.PI;
                for (int face = 0; face < 4; face++) {
                    result.setRGB(x + (face % 3) * side, y + (face / 3) * side,
                            sample(rgb, width, height, longitude + 0.25 * face, latitude));
                }
                double pole = Math.atan(Math.sqrt(u * u + v * v)) / Math.PI;
                result.setRGB(x + side, y + side,
                        sample(rgb, width, height, center + Math.atan2(u, v) / (2 * Math.PI), pole));
                result.setRGB(x + 2 * side, y + side,
                        sample(rgb, width, height, center + Math.atan2(u, -v) / (2 * Math.PI), 1 - pole));
            }
        }
        return result;
    }

    // Bilinear sampling wraps across the longitude seam and clamps at the poles.
    private static int sample(int[] rgb, int width, int height, double u, double v) {
        double x = (u - Math.floor(u)) * width - 0.5;
        double y = Math.clamp(v * height - 0.5, 0, height - 1);
        int column = (int) Math.floor(x);
        int left = column < 0 ? width - 1 : column;
        int right = left + 1 == width ? 0 : left + 1;
        int row = (int) y, top = row * width, bottom = Math.min(row + 1, height - 1) * width;
        return blend(blend(rgb[top + left], rgb[top + right], x - column),
                blend(rgb[bottom + left], rgb[bottom + right], x - column), y - row);
    }

    private static int blend(int a, int b, double t) {
        int r = (int) Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = (int) Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        int blue = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | blue;
    }
}
