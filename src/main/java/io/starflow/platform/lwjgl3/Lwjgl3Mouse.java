package io.starflow.platform.lwjgl3;

import java.util.ArrayDeque;

import static org.lwjgl.glfw.GLFW.*;

/** Mouse events and cursor capture backed by GLFW. */
public final class Lwjgl3Mouse {
    private static final ArrayDeque<Event> events = new ArrayDeque<>();
    private static final boolean[] down = new boolean[16];
    private static Event current;
    private static double cursorX;
    private static double cursorY;
    private static double lastX;
    private static double lastY;
    private static int deltaX;
    private static int deltaY;
    private static int accumulatedWheel;
    private static boolean inside;
    private static boolean initializedCursor;
    private static boolean grabbed;

    private Lwjgl3Mouse() {
    }

    static void install(long window) {
        glfwSetCursorPosCallback(window, (handle, x, y) -> {
            double scaleX = Lwjgl3Window.getScaleX();
            double scaleY = Lwjgl3Window.getScaleY();
            double pixelX = x * scaleX;
            double pixelY = y * scaleY;
            if (initializedCursor) {
                int dx = (int) Math.round(pixelX - lastX);
                // GLFW cursor Y grows downward; LWJGL2 deltas use Y-up, so flip the sign.
                int dy = (int) Math.round(lastY - pixelY);
                deltaX += dx;
                deltaY += dy;
                events.addLast(new Event(-1, false, 0, (int) pixelX, Lwjgl3Window.getHeight() - (int) pixelY, dx, dy));
            }
            initializedCursor = true;
            cursorX = pixelX;
            cursorY = pixelY;
            lastX = pixelX;
            lastY = pixelY;
        });
        glfwSetMouseButtonCallback(window, (handle, button, action, mods) -> {
            if (button >= 0 && button < down.length) down[button] = action == GLFW_PRESS;
            events.addLast(new Event(button, action == GLFW_PRESS, 0, x(), y(), 0, 0));
        });
        glfwSetScrollCallback(window, (handle, xOffset, yOffset) -> {
            int wheel = (int) Math.round(yOffset * 120.0D);
            accumulatedWheel += wheel;
            events.addLast(new Event(-1, false, wheel, x(), y(), 0, 0));
        });
        glfwSetCursorEnterCallback(window, (handle, entered) -> inside = entered);
    }

    public static boolean next() {
        current = events.pollFirst();
        return current != null;
    }

    public static boolean isCreated() {
        return Lwjgl3Window.isCreated();
    }

    public static int getEventButton() {
        return current == null ? -1 : current.button;
    }

    public static boolean getEventButtonState() {
        return current != null && current.pressed;
    }

    public static int getEventDWheel() {
        return current == null ? 0 : current.wheel;
    }

    public static int getEventX() {
        return current == null ? x() : current.x;
    }

    public static int getEventY() {
        return current == null ? y() : current.y;
    }

    public static int getEventDX() {
        return current == null ? 0 : current.dx;
    }

    public static int getEventDY() {
        return current == null ? 0 : current.dy;
    }

    public static boolean isButtonDown(int button) {
        return button >= 0 && button < down.length && down[button];
    }

    public static int getDWheel() {
        int wheel = accumulatedWheel;
        accumulatedWheel = 0;
        return wheel;
    }

    public static int getDX() {
        int value = deltaX;
        deltaX = 0;
        return value;
    }

    public static int getDY() {
        int value = deltaY;
        deltaY = 0;
        return value;
    }

    public static int getX() {
        return x();
    }

    public static int getY() {
        return y();
    }

    public static boolean isInsideWindow() {
        return inside;
    }

    public static void setGrabbed(boolean value) {
        grabbed = value;
        if (Lwjgl3Window.isCreated()) {
            glfwSetInputMode(Lwjgl3Window.handle(), GLFW_CURSOR, value ? GLFW_CURSOR_DISABLED : GLFW_CURSOR_NORMAL);
            initializedCursor = false;
        }
    }

    public static boolean isGrabbed() {
        return grabbed;
    }

    public static void setCursorPosition(int x, int y) {
        if (!Lwjgl3Window.isCreated()) return;
        glfwSetCursorPos(Lwjgl3Window.handle(), x / Lwjgl3Window.getScaleX(),
                (Lwjgl3Window.getHeight() - y) / Lwjgl3Window.getScaleY());
        cursorX = x;
        cursorY = Lwjgl3Window.getHeight() - y;
        lastX = cursorX;
        lastY = cursorY;
        initializedCursor = true;
    }

    static void release() {
        events.clear();
        for (int i = 0; i < down.length; i++) down[i] = false;
        current = null;
        initializedCursor = false;
        grabbed = false;
        deltaX = deltaY = accumulatedWheel = 0;
    }

    private static int x() {
        return (int) Math.round(cursorX);
    }

    private static int y() {
        return Lwjgl3Window.getHeight() - (int) Math.round(cursorY);
    }

    private static final class Event {
        private final int button;
        private final boolean pressed;
        private final int wheel;
        private final int x;
        private final int y;
        private final int dx;
        private final int dy;

        private Event(int button, boolean pressed, int wheel, int x, int y, int dx, int dy) {
            this.button = button;
            this.pressed = pressed;
            this.wheel = wheel;
            this.x = x;
            this.y = y;
            this.dx = dx;
            this.dy = dy;
        }
    }
}
