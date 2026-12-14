package net.minecraft.util;

import io.starflow.platform.lwjgl3.Lwjgl3Mouse;
import io.starflow.platform.lwjgl3.Lwjgl3Window;

public class MouseHelper {
    /**
     * Mouse delta X this frame
     */
    public int deltaX;

    /**
     * Mouse delta Y this frame
     */
    public int deltaY;

    /**
     * Grabs the mouse cursor it doesn't move and isn't seen.
     */
    public void grabMouseCursor() {
        Lwjgl3Mouse.setGrabbed(true);
        this.deltaX = 0;
        this.deltaY = 0;
    }

    /**
     * Ungrabs the mouse cursor so it can be moved and set it to the center of the screen
     */
    public void ungrabMouseCursor() {
        // GLFW ignores glfwSetCursorPos while the cursor is disabled, so release first.
        Lwjgl3Mouse.setGrabbed(false);
        Lwjgl3Mouse.setCursorPosition(Lwjgl3Window.getWidth() / 2, Lwjgl3Window.getHeight() / 2);
    }

    public void mouseXYChange() {
        this.deltaX = Lwjgl3Mouse.getDX();
        this.deltaY = Lwjgl3Mouse.getDY();
    }
}