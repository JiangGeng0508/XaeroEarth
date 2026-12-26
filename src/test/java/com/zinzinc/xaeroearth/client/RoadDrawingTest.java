package com.zinzinc.xaeroearth.client;

import com.zinzinc.xaeroearth.model.Point;
import com.zinzinc.xaeroearth.model.RoadWidth;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class RoadDrawingTest {
    private final RoadDrawing drawing = new RoadDrawing(null, new Point(10, 60, 20));
    private int submissions, returns;

    // Exercise the real focus and input handlers without opening a world or sending a road.
    private RoadDrawing.NameScreen open(int openingKey) {
        return open(openingKey, true);
    }

    private RoadDrawing.NameScreen open(int openingKey, boolean shared) {
        var screen = drawing.new NameScreen(openingKey, shared) {
            @Override void submit() { submissions++; }
            @Override public void onClose() { returns++; }
        };
        screen.width = 320;
        screen.height = 240;
        screen.init();
        screen.setInitialFocus();
        return screen;
    }

    @Test void holdingTheOpeningKeyCannotAlsoConfirmSharing() {
        for (int key : new int[]{GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER}) {
            var screen = open(key);
            int before = submissions;
            assertInstanceOf(EditBox.class, screen.getFocused());
            assertTrue(screen.keyPressed(key, 0, 0));
            screen.keyReleased(GLFW_KEY_SPACE, 0, 0);
            assertTrue(screen.keyPressed(key, 0, 0));
            assertEquals(before, submissions);
            assertTrue(screen.keyReleased(key, 0, 0));
            assertTrue(screen.keyPressed(key, 0, 0));
            assertEquals(before + 1, submissions);
        }
    }

    @Test void mouseOpenedDialogAcceptsEitherEnterInTheNameField() {
        for (int key : new int[]{GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER}) {
            var screen = open(GLFW_KEY_UNKNOWN);
            assertTrue(screen.charTyped('A', 0));
            assertTrue(screen.charTyped(' ', 0));
            assertTrue(screen.keyPressed(key, 0, 0));
        }
        assertEquals(2, submissions);
    }

    @Test void returningToTheMapPreservesTheDraftInBothSaveModes() {
        for (boolean shared : new boolean[]{true, false}) {
            var screen = open(GLFW_KEY_UNKNOWN, shared);
            String name = shared ? "北岸码头" : "North Wharf";
            assertInstanceOf(EditBox.class, screen.getFocused()).setValue(name);
            var back = (Button) screen.children().get(1);
            var confirm = (Button) screen.children().get(2);
            assertEquals(ClientAtlas.text(shared ? "draw_share" : "save_local"), confirm.getMessage());
            back.onPress();
            var reopened = open(GLFW_KEY_ENTER, shared);
            assertEquals(name, assertInstanceOf(EditBox.class, reopened.getFocused()).getValue());
        }
        assertEquals(2, returns);
        assertEquals(0, submissions);
    }

    @Test void enterInTheFieldRespectsUnavailableConfirmation() {
        var screen = open(GLFW_KEY_UNKNOWN);
        var confirm = (Button) screen.children().get(2);
        confirm.active = false;
        screen.keyPressed(GLFW_KEY_ENTER, 0, 0);
        confirm.active = true;
        confirm.visible = false;
        screen.keyPressed(GLFW_KEY_KP_ENTER, 0, 0);
        assertEquals(0, submissions);
    }

    @Test void widthChoiceSurvivesReturningToTheMapAndResizing() {
        var screen = open(GLFW_KEY_UNKNOWN);
        var selector = (CycleButton<?>) screen.children().get(3);
        assertEquals(RoadWidth.STANDARD, selector.getValue());
        assertTrue(selector.mouseScrolled(0, 0, 0, -1));
        assertEquals(RoadWidth.WIDE, selector.getValue());
        screen.resize(null, 540, 360);
        assertEquals(150, selector.getX());
        assertTrue(selector.getBottom() < ((Button) screen.children().get(1)).getY());
        screen.onClose();
        var reopened = open(GLFW_KEY_UNKNOWN);
        var restored = (CycleButton<?>) reopened.children().get(3);
        assertEquals(RoadWidth.WIDE, restored.getValue());
        restored.mouseScrolled(0, 0, 0, -1);
        assertEquals(RoadWidth.NARROW, restored.getValue());
        assertEquals(0, submissions);
    }

    @Test void enterIsDispatchedToTheFocusedControlOnly() {
        var screen = open(GLFW_KEY_UNKNOWN);
        // The native button sound needs a running client. Stand in for the focused control.
        var back = new Button(Button.builder(ClientAtlas.text("back"), b -> screen.onClose())) {
            @Override public boolean keyPressed(int key, int scan, int mods) {
                onPress();
                return true;
            }
        };
        screen.setFocused(back);
        assertTrue(screen.keyPressed(GLFW_KEY_ENTER, 0, 0));
        assertTrue(screen.keyPressed(GLFW_KEY_KP_ENTER, 0, 0));
        assertEquals(2, returns);
        screen.setFocused(null);
        assertFalse(screen.keyPressed(GLFW_KEY_ENTER, 0, 0));
        assertFalse(screen.keyPressed(GLFW_KEY_KP_ENTER, 0, 0));
        assertEquals(0, submissions);
    }

    @Test void resizeKeepsTheSelectionAndThenTheBackButton() {
        var screen = open(GLFW_KEY_UNKNOWN);
        var input = assertInstanceOf(EditBox.class, screen.getFocused());
        input.setValue("North Wharf");
        input.setCursorPosition(2);
        input.setHighlightPos(5);
        screen.resize(null, 540, 360);
        assertSame(input, screen.getFocused());
        assertEquals("rth", input.getHighlighted());
        assertEquals(2, input.getCursorPosition());
        var back = (Button) screen.children().get(1);
        screen.setFocused(back);
        screen.resize(null, 320, 240);
        assertSame(back, screen.getFocused());
        assertEquals(40, back.getX());
        assertEquals(145, back.getY());
        assertTrue(screen.keyPressed(GLFW_KEY_ESCAPE, 0, 0));
        assertEquals(1, returns);
        assertEquals(0, submissions);
    }
}
