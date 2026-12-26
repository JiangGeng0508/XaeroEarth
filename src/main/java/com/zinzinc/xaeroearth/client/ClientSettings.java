package com.zinzinc.xaeroearth.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.zinzinc.xaeroearth.XaeroEarth;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.client.Minecraft;

/** Small client-only settings file for options that do not belong to a world or server. */
final class ClientSettings {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static class Holder {
        static final ClientSettings INSTANCE = new ClientSettings(Minecraft.getInstance().gameDirectory.toPath()
                .resolve("config").resolve("xaeroearth-client.json"));
    }

    private final Path path;
    private boolean panoramaFilter = true;
    private boolean panoramaInfo = true;
    private boolean navigationVoice;
    private boolean worldPath;

    ClientSettings(Path path) {
        this.path = path;
        if (!Files.isRegularFile(path)) return;
        try {
            var object = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            panoramaFilter = readOption(object, "panoramaFilter", panoramaFilter);
            panoramaInfo = readOption(object, "panoramaInfo", panoramaInfo);
            navigationVoice = readOption(object, "navigationVoice", navigationVoice);
            worldPath = readOption(object, "worldPath", worldPath);
        } catch (IOException | JsonParseException | IllegalStateException e) {
            XaeroEarth.LOGGER.warn("Could not read XaeroEarth client settings", e);
        }
    }

    private static boolean readOption(JsonObject object, String key, boolean fallback) {
        var value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) return fallback;
        return value.getAsBoolean();
    }

    static ClientSettings current() { return Holder.INSTANCE; }

    boolean panoramaFilter() { return panoramaFilter; }
    boolean panoramaInfo() { return panoramaInfo; }
    boolean navigationVoice() { return navigationVoice; }
    boolean worldPath() { return worldPath; }

    void setPanoramaFilter(boolean enabled) {
        panoramaFilter = enabled;
        save();
    }

    void setPanoramaInfo(boolean enabled) {
        panoramaInfo = enabled;
        save();
    }

    void setNavigationVoice(boolean enabled) {
        navigationVoice = enabled;
        save();
    }

    void setWorldPath(boolean enabled) {
        worldPath = enabled;
        save();
    }

    private void save() {
        try {
            Files.createDirectories(path.getParent());
            var object = new JsonObject();
            object.addProperty("panoramaFilter", panoramaFilter);
            object.addProperty("panoramaInfo", panoramaInfo);
            object.addProperty("navigationVoice", navigationVoice);
            object.addProperty("worldPath", worldPath);
            Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temporary, JSON.toJson(object), StandardCharsets.UTF_8);
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException atomicUnsupported) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            XaeroEarth.LOGGER.warn("Could not save XaeroEarth client settings", e);
        }
    }
}
