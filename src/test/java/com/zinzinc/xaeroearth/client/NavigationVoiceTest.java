package com.zinzinc.xaeroearth.client;

import com.mojang.text2speech.Narrator;
import com.zinzinc.xaeroearth.model.Entry;
import com.zinzinc.xaeroearth.model.Navigation;
import com.zinzinc.xaeroearth.model.Point;
import com.zinzinc.xaeroearth.model.RoadGraph;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static com.zinzinc.xaeroearth.client.ClientAtlas.text;
import static org.junit.jupiter.api.Assertions.*;

class NavigationVoiceTest {
    @TempDir Path game;
    private final List<String> spoken = new ArrayList<>();
    private int created, cleared, destroyed, warnings;

    private class TestNarrator implements Narrator {
        TestNarrator() { created++; }
        @Override public void say(String message, boolean interrupt) {
            assertTrue(interrupt);
            spoken.add(message);
        }
        @Override public void clear() { cleared++; }
        @Override public void destroy() { destroyed++; }
    }

    private ClientSettings settings() { return new ClientSettings(game.resolve("settings.json")); }
    private static Point p(int x, int z) { return new Point(x, 64, z); }

    private static Navigation route(Point... points) {
        var road = Entry.create(UUID.randomUUID(), "Test", "Road", List.of(points));
        return new Navigation(new RoadGraph(List.of(road)), road.first(), road.last(), "Route");
    }

    @Test void midRouteToggleSpeaksTheCurrentCueAndReleasesOnlyItsOwnChannel() {
        var voice = new NavigationVoice(settings(), TestNarrator::new, () -> fail("Unexpected warning"));
        var nav = route(p(0, 0), p(0, 40), p(40, 40));
        voice.start(nav);
        voice.update(nav);
        voice.stopped(Component.literal("Stop"));
        assertEquals(0, created);

        nav.update(p(0, 28));
        voice.setEnabled(true, nav);
        voice.update(nav);
        assertEquals(List.of("Turn left in 12 blocks"), spoken);
        assertTrue(settings().navigationVoice());
        int beforeMute = cleared;
        voice.setEnabled(false, nav);
        assertTrue(cleared > beforeMute);
        assertEquals(1, destroyed);
        assertFalse(settings().navigationVoice());
        nav.update(p(0, 35));
        voice.update(nav);
        voice.stopped(Component.literal("Muted"));
        assertEquals(1, spoken.size());
        assertEquals(1, created);

        voice.setEnabled(true, nav);
        voice.stopped(Component.literal("Stop"));
        assertEquals(List.of("Turn left in 12 blocks", "Turn left in 5 blocks", "Stop"), spoken);
        assertEquals(2, created);
        voice.close();
        voice.close();
        assertEquals(2, destroyed);
        assertTrue(settings().navigationVoice());
    }

    @Test void backingUpDoesNotRepeatACueButTwoSuccessiveLeftTurnsBothSpeak() {
        var settings = settings();
        settings.setNavigationVoice(true);
        try (var voice = new NavigationVoice(settings, TestNarrator::new, () -> fail("Unexpected warning"))) {
            var nav = route(p(0, 0), p(0, 20), p(20, 20), p(20, 0));
            voice.start(nav);
            for (int z : new int[]{1, 10, 9, 10, 15, 14, 15, 20}) {
                nav.update(p(0, z));
                voice.update(nav);
            }
            assertEquals(Navigation.Instruction.LEFT, nav.instruction());
            assertEquals(p(20, 20), nav.turn());
            assertEquals(List.of("Turn left in 20 blocks", "Turn left in 10 blocks",
                    "Turn left in 5 blocks", "Turn left in 20 blocks"), spoken);
            assertEquals(1, created);
        }
    }

    @Test void walkingThroughTheFiveBlockReminderStillAnnouncesTheTurnOnceAtOneBlock() {
        for (int side : new int[]{-1, 1}) {
            spoken.clear();
            var nav = route(p(0, 0), p(0, 20), p(side * 30, 20));
            try (var voice = new NavigationVoice(settings(), TestNarrator::new, () -> fail("Unexpected warning"))) {
                nav.update(p(0, 15));
                voice.setEnabled(true, nav);
                for (int z : new int[]{16, 17, 18, 19, 18, 19, 20}) {
                    nav.update(p(0, z));
                    voice.update(nav);
                }
                String direction = side == 1 ? "left" : "right";
                assertEquals(List.of("Turn " + direction + " in 5 blocks", "Turn " + direction + " now"), spoken);
            }
        }
    }

    @Test void fastApproachSpeaksAnImmediateTurnAndUsesAFullExitSentence() {
        var road = Entry.create(UUID.randomUUID(), "Test", "Road", List.of(p(0, 0), p(0, 20), p(-30, 20)));
        var nav = new Navigation(new RoadGraph(List.of(road)), road.first(), p(-40, 20), "Route");
        try (var voice = new NavigationVoice(settings(), TestNarrator::new, () -> fail("Unexpected warning"))) {
            voice.setEnabled(true, nav);
            nav.update(p(0, 19));
            voice.update(nav);
            nav.update(p(-30, 20));
            voice.update(nav);
            assertEquals(List.of("Turn right in 20 blocks", "Turn right now",
                    "Leave the road and head to your destination."), spoken);
        }
    }

    @Test void wrongWayWarnsOnceAndResumesTheUpcomingTurnAfterRecovery() {
        var nav = route(p(0, 0), p(0, 10), p(0, 20), p(0, 30), p(20, 30));
        nav.update(p(0, 20));
        try (var voice = new NavigationVoice(settings(), TestNarrator::new, () -> fail("Unexpected warning"))) {
            voice.setEnabled(true, nav);
            for (int z : new int[]{19, 18, 16, 15, 14, 15, 14, 16, 17}) {
                nav.update(p(0, z));
                voice.update(nav);
            }
            assertEquals(List.of("Turn left in 10 blocks", "Wrong way. Turn around.", "Turn left in 14 blocks"), spoken);
        }
    }

    @Test void pacingAcrossTheAnnouncementBoundaryAndCornerDoesNotRepeatTheSameTurn() {
        var nav = route(p(0, 0), p(0, 30), p(20, 30));
        try (var voice = new NavigationVoice(settings(), TestNarrator::new, () -> fail("Unexpected warning"))) {
            voice.setEnabled(true, nav);
            for (int z : new int[]{6, 5, 6, 5, 6, 29, 30, 29, 30}) {
                nav.update(p(0, z));
                voice.update(nav);
            }
            assertEquals(List.of("Follow the road", "Turn left in 24 blocks", "Turn left now"), spoken);
        }
    }

    @Test void changingTheDestinationDuringATurnAnnouncesTheNewRoute() {
        try (var voice = new NavigationVoice(settings(), TestNarrator::new, () -> fail("Unexpected warning"))) {
            var first = route(p(0, 0), p(0, 20), p(30, 20));
            first.update(p(0, 19));
            voice.setEnabled(true, first);
            voice.start(route(p(0, 19), p(0, 50)));
            assertEquals(List.of("Turn left now", "Follow the road"), spoken);
        }
    }

    @Test void idleConfirmationAndTerminalNoticesAreSpokenOnce() {
        try (var voice = new NavigationVoice(settings(), TestNarrator::new, () -> fail("Unexpected warning"))) {
            voice.setEnabled(true, null);
            var nav = route(p(0, 0), p(0, 40));
            voice.start(nav);
            voice.update(nav);
            nav.update(p(0, 40));
            voice.update(nav);
            voice.stopped(text("arrived"));
            voice.start(new Navigation(new RoadGraph(List.of()), p(0, 0), p(0, 10), "Missing"));
            voice.stopped(text("disconnected"));
            assertEquals(List.of("Voice guidance is on", "Follow the road", "You have arrived",
                    "No connected route. Record the missing road first."), spoken);
        }
    }

    @Test void unavailableBackendWarnsOnceAndCanBeRetriedByToggling() {
        try (var voice = new NavigationVoice(settings(), () -> warnings == 0 ? Narrator.EMPTY : new TestNarrator(),
                () -> warnings++)) {
            var nav = route(p(0, 0), p(0, 40));
            voice.setEnabled(true, null);
            voice.start(nav);
            voice.stopped(text("stopped"));
            assertEquals(1, warnings);
            assertEquals(0, created);
            voice.setEnabled(false, null);
            voice.setEnabled(true, nav);
            assertEquals(1, created);
            assertEquals(1, spoken.size());
        }
    }

    @Test void nativeFailuresDoNotEscapeTheClientTickOrPreventCleanup() {
        try (var voice = new NavigationVoice(settings(), () -> new TestNarrator() {
            @Override public void say(String message, boolean interrupt) { throw new UnsatisfiedLinkError("test"); }
            @Override public void clear() {
                if (warnings > 0) throw new IllegalStateException("test");
            }
        }, () -> warnings++)) {
            voice.setEnabled(true, null);
            voice.stopped(text("arrived"));
            assertEquals(1, warnings);
        }
        assertEquals(1, destroyed);
    }

    @Test void turnRemindersUseFewerBucketsAsTheCornerGetsCloser() {
        assertEquals(101, NavigationVoice.turnBucket(101));
        assertEquals(100, NavigationVoice.turnBucket(100));
        assertEquals(50, NavigationVoice.turnBucket(50));
        assertEquals(25, NavigationVoice.turnBucket(24));
        assertEquals(10, NavigationVoice.turnBucket(6));
        assertEquals(5, NavigationVoice.turnBucket(2));
        assertEquals(1, NavigationVoice.turnBucket(1));
        assertEquals(0, NavigationVoice.turnBucket(0));
    }
}
