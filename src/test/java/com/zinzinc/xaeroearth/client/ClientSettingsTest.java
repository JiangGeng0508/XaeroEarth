package com.zinzinc.xaeroearth.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ClientSettingsTest {
    @TempDir Path game;

    @Test void panoramaOptionsDefaultToOnAndNavigationOptionsAreOptIn() {
        Path file = game.resolve("config/xaeroearth-client.json");
        var settings = new ClientSettings(file);
        assertTrue(settings.panoramaFilter());
        assertTrue(settings.panoramaInfo());
        assertFalse(settings.navigationVoice());
        assertFalse(settings.worldPath());
        assertFalse(Files.exists(file));

        settings.setPanoramaInfo(false);
        settings.setNavigationVoice(true);
        assertFalse(new ClientSettings(file).worldPath());
        settings.setWorldPath(true);
        settings = new ClientSettings(file);
        assertTrue(settings.panoramaFilter());
        assertFalse(settings.panoramaInfo());
        assertTrue(settings.navigationVoice());
        assertTrue(settings.worldPath());

        settings.setPanoramaFilter(false);
        settings.setPanoramaInfo(true);
        settings = new ClientSettings(file);
        assertFalse(settings.panoramaFilter());
        assertTrue(settings.panoramaInfo());
        assertTrue(settings.navigationVoice());
        settings.setNavigationVoice(false);
        settings = new ClientSettings(file);
        assertFalse(settings.navigationVoice());
        assertTrue(settings.worldPath());
        settings.setWorldPath(false);
        settings = new ClientSettings(file);
        assertFalse(settings.worldPath());
        assertFalse(settings.panoramaFilter());
        assertTrue(settings.panoramaInfo());
        assertFalse(Files.exists(file.resolveSibling("xaeroearth-client.json.tmp")));
    }

    @Test void missingOrInvalidFieldsKeepTheirOwnDefault() throws IOException {
        Path file = game.resolve("settings.json");
        Files.writeString(file, "{\"panoramaInfo\":false}");
        var settings = new ClientSettings(file);
        assertTrue(settings.panoramaFilter());
        assertFalse(settings.panoramaInfo());
        assertFalse(settings.navigationVoice());
        assertFalse(settings.worldPath());

        Files.writeString(file, """
                {"panoramaFilter":false,"panoramaInfo":"bad","navigationVoice":"true","worldPath":1}
                """);
        settings = new ClientSettings(file);
        assertFalse(settings.panoramaFilter());
        assertTrue(settings.panoramaInfo());
        assertFalse(settings.navigationVoice());
        assertFalse(settings.worldPath());
    }
}
