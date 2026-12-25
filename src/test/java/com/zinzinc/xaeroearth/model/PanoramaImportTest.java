package com.zinzinc.xaeroearth.model;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class PanoramaImportTest {
    @TempDir Path folder;
    private static final int S = Photos.SIDE;

    // Encode each ray as its (west, down, south) unit vector to check orientation without fixtures.
    private static BufferedImage sphere() {
        var image = new BufferedImage(720, 360, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 360; y++) {
            double tilt = Math.toRadians((y + 0.5) / 2 - 90);
            for (int x = 0; x < 720; x++) {
                double yaw = Math.toRadians((x + 0.5) / 2 - 180);
                image.setRGB(x, y, color(Math.sin(yaw) * Math.cos(tilt), Math.sin(tilt), Math.cos(yaw) * Math.cos(tilt)));
            }
        }
        return image;
    }

    private static int color(double x, double y, double z) {
        double s = 125 / Math.sqrt(x * x + y * y + z * z);
        return (int) (128 + s * x) << 16 | (int) (128 + s * y) << 8 | (int) (128 + s * z);
    }

    private static void check(BufferedImage image, int x, int y, int expected) {
        int actual = image.getRGB(x, y);
        for (int shift = 0; shift <= 16; shift += 8) {
            assertEquals((expected >> shift) & 255, (actual >> shift) & 255, 4, "pixel " + x + ", " + y);
        }
    }

    @Test void pngFacesAndPolarEdgesMatchCameraSpace() throws IOException {
        var file = folder.resolve("测试.png");
        assertTrue(ImageIO.write(sphere(), "png", file.toFile()));
        var atlas = PanoramaImport.read(file, 0);
        assertEquals(Photos.WIDTH, atlas.getWidth());
        assertEquals(Photos.HEIGHT, atlas.getHeight());
        check(atlas, S/2, S/2, color(0, 0, 1));
        check(atlas, S + S/2, S/2, color(1, 0, 0));
        check(atlas, 2*S + S/2, S/2, color(0, 0, -1));
        check(atlas, S/2, S + S/2, color(-1, 0, 0));
        check(atlas, S + S/2, S + S/2, color(0, -1, 0));
        check(atlas, 2*S + S/2, S + S/2, color(0, 1, 0));
        check(atlas, S, S, color(-1, -1, -1));
        check(atlas, 2*S - 1, 2*S - 1, color(1, -1, 1));
        check(atlas, 2*S, S, color(-1, 1, 1));
        check(atlas, 3*S - 1, 2*S - 1, color(1, 1, -1));
        assertNotNull(Photos.decode(Photos.encode(atlas)));
    }

    @Test void alignsCenterWithPlayerYawAndWrapsAtSeam() throws IOException {
        var file = folder.resolve("view.jpg");
        assertTrue(ImageIO.write(sphere(), "jpeg", file.toFile()));
        var atlas = PanoramaImport.read(file, -270);
        check(atlas, S + S/2, S/2, color(0, 0, 1));
        check(atlas, S/2, S/2, color(-1, 0, 0));
        check(atlas, S/2, S + S/2, color(0, 0, -1));
    }

    @Test void transparentSourceDoesNotRevealHiddenColors() {
        var source = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, 0x00ff0000);
        source.setRGB(1, 0, 0x0000ff00);
        var image = PanoramaImport.project(source, 0);
        assertEquals(0xff000000, image.getRGB(S/2, S/2));
    }

    @Test void rejectsMalformedOversizedAndNonPanoramicImages() throws IOException {
        var file = folder.resolve("invalid.jpg");
        Files.write(file, new byte[]{1, 2, 3});
        assertThrows(IOException.class, () -> PanoramaImport.read(file, 0));
        assertThrows(IOException.class, () -> PanoramaImport.read(folder, 0));
        ImageIO.write(new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB), "jpeg", file.toFile());
        assertThrows(IOException.class, () -> PanoramaImport.read(file, 0));
        ImageIO.write(new BufferedImage(2, 1, BufferedImage.TYPE_INT_RGB), "png", file.toFile());
        try (var stream = new java.io.RandomAccessFile(file.toFile(), "rw")) {
            stream.setLength(PanoramaImport.MAX_FILE_BYTES + 1);
        }
        assertThrows(IOException.class, () -> PanoramaImport.read(file, 0));
    }
}
