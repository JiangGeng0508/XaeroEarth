package com.zinzinc.xaeroearth.client;

import com.mojang.text2speech.Narrator;
import com.zinzinc.xaeroearth.XaeroEarth;
import com.zinzinc.xaeroearth.model.Navigation;
import com.zinzinc.xaeroearth.model.Point;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;

/** Owns a separate, lazy speech channel for this client level. */
final class NavigationVoice implements AutoCloseable {
    private static final SystemToast.SystemToastId UNAVAILABLE = new SystemToast.SystemToastId();
    private final ClientSettings settings;
    private final Supplier<Narrator> factory;
    private final Runnable onUnavailable;
    private Narrator narrator;
    private boolean unavailable;
    private Navigation.Instruction lastInstruction;
    private Point lastTurn;
    private int lastTurnIn;

    NavigationVoice() {
        this(ClientSettings.current(), Narrator::getNarrator,
                () -> SystemToast.addOrUpdate(Minecraft.getInstance().getToasts(), UNAVAILABLE,
                        text("setting_voice"), text("voice_unavailable")));
    }

    NavigationVoice(ClientSettings settings, Supplier<Narrator> factory, Runnable onUnavailable) {
        this.settings = settings;
        this.factory = factory;
        this.onUnavailable = onUnavailable;
    }

    boolean enabled() { return settings.navigationVoice(); }

    void setEnabled(boolean enabled, Navigation navigation) {
        settings.setNavigationVoice(enabled);
        if (!enabled) close();
        else if (navigation == null) speak(text("voice_enabled"));
        else start(navigation);
    }

    void start(Navigation navigation) {
        lastInstruction = null;
        update(navigation);
    }

    void update(Navigation navigation) {
        if (!enabled() || unavailable) return;
        Navigation.Instruction instruction = navigation.instruction();
        int turnIn = navigation.turnIn();
        // Compare with the last spoken distance. Stepping back across a threshold shouldn't repeat it.
        if (instruction == lastInstruction && Objects.equals(navigation.turn(), lastTurn)
                && turnBucket(turnIn) >= turnBucket(lastTurnIn)) return;
        // Keep the last spoken corner through a short step back across it.
        if (lastInstruction != null && lastTurn != null && lastTurnIn <= 1
                && instruction == Navigation.Instruction.STRAIGHT) return;
        lastInstruction = instruction;
        lastTurn = navigation.turn();
        lastTurnIn = turnIn;
        switch (instruction) {
            case JOIN -> speak(text("nav.join"));
            case STRAIGHT -> speak(text("nav.straight"));
            case TURN_AROUND -> speak(text("nav.turn_around"));
            case LEFT -> speak(turnIn <= 1 ? text("voice_left_now") : text("nav.left", turnIn));
            case RIGHT -> speak(turnIn <= 1 ? text("voice_right_now") : text("nav.right", turnIn));
            case EXIT -> speak(text("voice_exit"));
            case ARRIVED, DISCONNECTED -> { } // Announced once by stopped(), with the overlay text.
        }
    }

    void stopped(Component message) {
        lastInstruction = null;
        speak(message);
    }

    static int turnBucket(int distance) {
        if (distance <= 0) return 0;
        if (distance == 1) return 1;
        if (distance <= 5) return 5;
        if (distance <= 10) return 10;
        if (distance <= 25) return 25;
        if (distance <= 50) return 50;
        if (distance <= 100) return 100;
        return 101;
    }

    private void speak(Component message) {
        if (!enabled() || unavailable) return;
        try {
            if (narrator == null) narrator = factory.get();
            if (narrator.active()) {
                narrator.clear();
                narrator.say(message.getString(), true);
                return;
            }
        } catch (RuntimeException | LinkageError error) {
            XaeroEarth.LOGGER.warn("Unable to speak navigation instruction", error);
        }
        // Retry only after an explicit toggle or a level change.
        unavailable = true;
        onUnavailable.run();
    }

    @Override public void close() {
        lastInstruction = null;
        unavailable = false;
        if (narrator == null) return;
        try {
            try {
                narrator.clear();
            } finally {
                narrator.destroy();
            }
        } catch (RuntimeException | LinkageError error) {
            XaeroEarth.LOGGER.debug("Could not close navigation voice", error);
        } finally {
            narrator = null;
        }
    }
}
