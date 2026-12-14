package io.starflow.platform.lwjgl3;

import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.system.MemoryUtil.NULL;

/** Owns the GLFW window and the OpenGL context used by the client. */
public final class Lwjgl3Window {
    private static long window;
    private static long monitor;
    private static GLFWErrorCallback errorCallback;
    private static boolean created;
    private static boolean resizable = true;
    private static boolean fullscreen;
    private static boolean resized;
    private static boolean vsync;
    private static int width = 854;
    private static int height = 480;
    private static int logicalWidth = width;
    private static int logicalHeight = height;
    private static int windowedX = 100;
    private static int windowedY = 100;
    private static int windowedWidth = width;
    private static int windowedHeight = height;
    private static int refreshRate;
    private static String title = "Minecraft";
    private static ByteBuffer[] icons;
    private static long nextFrameNanos;

    private Lwjgl3Window() {
    }

    public static void setResizable(boolean value) {
        resizable = value;
    }

    public static void setTitle(String value) {
        title = value;
        if (created) glfwSetWindowTitle(window, value);
    }

    public static void setDisplayMode(VideoMode mode) {
        width = Math.max(1, mode.getWidth());
        height = Math.max(1, mode.getHeight());
        logicalWidth = width;
        logicalHeight = height;
        refreshRate = mode.getFrequency();
        if (created && !fullscreen) {
            glfwSetWindowSize(window, width, height);
            resized = true;
        }
    }

    public static void setFullscreen(boolean value) {
        if (fullscreen == value) return;
        fullscreen = value;
        if (!created) return;

        if (value) {
            // Wayland does not expose window positions; only query them on X11/Win32/macOS.
            boolean queryPosition = !isWayland();
            try (MemoryStack stack = stackPush()) {
                if (queryPosition) {
                    IntBuffer x = stack.mallocInt(1);
                    IntBuffer y = stack.mallocInt(1);
                    glfwGetWindowPos(window, x, y);
                    windowedX = x.get(0);
                    windowedY = y.get(0);
                }
                IntBuffer w = stack.mallocInt(1);
                IntBuffer h = stack.mallocInt(1);
                glfwGetWindowSize(window, w, h);
                windowedWidth = w.get(0);
                windowedHeight = h.get(0);
            }
            monitor = glfwGetPrimaryMonitor();
            GLFWVidMode mode = glfwGetVideoMode(monitor);
            if (mode != null) {
                width = mode.width();
                height = mode.height();
                refreshRate = mode.refreshRate();
            }
            glfwSetWindowMonitor(window, monitor, 0, 0, width, height,
                    refreshRate > 0 ? refreshRate : GLFW_DONT_CARE);
        } else {
            monitor = NULL;
            glfwSetWindowMonitor(window, NULL, windowedX, windowedY,
                    Math.max(1, windowedWidth), Math.max(1, windowedHeight), GLFW_DONT_CARE);
            width = Math.max(1, windowedWidth);
            height = Math.max(1, windowedHeight);
        }
        resized = true;
        setVSyncEnabled(vsync);
    }

    public static void create() {
        createWithDepth(24);
    }

    public static void createWithDepth(int depthBits) {
        if (created) return;
        errorCallback = GLFWErrorCallback.createPrint(System.err);
        errorCallback.set();
        if (!glfwInit()) {
            throw new IllegalStateException("Unable to initialize GLFW");
        }

        glfwDefaultWindowHints();
        glfwWindowHint(GLFW_RESIZABLE, resizable ? GLFW_TRUE : GLFW_FALSE);
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_DEPTH_BITS, depthBits);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 2);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1);
        long fullscreenMonitor = fullscreen ? glfwGetPrimaryMonitor() : NULL;
        if (fullscreenMonitor != NULL) {
            GLFWVidMode mode = glfwGetVideoMode(fullscreenMonitor);
            if (mode != null) {
                width = mode.width();
                height = mode.height();
                refreshRate = mode.refreshRate();
            }
        }
        window = glfwCreateWindow(width, height, title, fullscreenMonitor, NULL);
        if (window == NULL) {
            glfwTerminate();
            throw new IllegalStateException("Unable to create the GLFW window");
        }
        created = true;
        monitor = fullscreenMonitor;
        glfwMakeContextCurrent(window);
        GL.createCapabilities();
        glfwSwapInterval(vsync ? 1 : 0);
        glfwSetWindowSizeCallback(window, (handle, w, h) -> { logicalWidth = w; logicalHeight = h; resized = true; updateFramebufferSize(); });
        glfwSetFramebufferSizeCallback(window, (handle, w, h) -> { width = Math.max(1, w); height = Math.max(1, h); resized = true; });
        Lwjgl3Keyboard.install(window);
        Lwjgl3Mouse.install(window);
        if (icons != null) setIcon(icons);
        glfwShowWindow(window);
        resized = true;
        updateFramebufferSize();
    }

    public static void destroy() {
        if (!created) return;
        Lwjgl3Mouse.release();
        glfwDestroyWindow(window);
        glfwTerminate();
        window = NULL;
        monitor = NULL;
        created = false;
        if (errorCallback != null) {
            errorCallback.free();
            errorCallback = null;
        }
    }

    public static boolean isCreated() {
        return created;
    }

    public static boolean isCloseRequested() {
        return created && glfwWindowShouldClose(window);
    }

    public static boolean isActive() {
        return created && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_TRUE;
    }

    public static boolean wasResized() {
        boolean value = resized;
        resized = false;
        return value;
    }

    public static int getWidth() {
        return width;
    }

    public static int getHeight() {
        return height;
    }

    public static double getScaleX() {
        return (double) width / Math.max(1, logicalWidth);
    }

    public static double getScaleY() {
        return (double) height / Math.max(1, logicalHeight);
    }

    public static VideoMode getDisplayMode() {
        if (created && fullscreen && monitor != NULL) {
            GLFWVidMode mode = glfwGetVideoMode(monitor);
            if (mode != null) return fromNative(mode);
        }
        return new VideoMode(width, height, 32, refreshRate);
    }

    public static VideoMode getDesktopDisplayMode() {
        long primary = glfwGetPrimaryMonitor();
        GLFWVidMode mode = primary == NULL ? null : glfwGetVideoMode(primary);
        return mode == null ? new VideoMode(width, height) : fromNative(mode);
    }

    public static VideoMode[] getAvailableDisplayModes() {
        long primary = glfwGetPrimaryMonitor();
        GLFWVidMode.Buffer modes = primary == NULL ? null : glfwGetVideoModes(primary);
        if (modes == null) return new VideoMode[0];
        List<VideoMode> result = new ArrayList<>(modes.limit());
        for (int i = 0; i < modes.limit(); i++) result.add(fromNative(modes.get(i)));
        return result.toArray(new VideoMode[0]);
    }

    public static void setIcon(ByteBuffer[] imageData) {
        icons = imageData;
        if (!created || imageData == null || imageData.length == 0) return;
        try (MemoryStack stack = stackPush()) {
            GLFWImage.Buffer images = GLFWImage.malloc(imageData.length, stack);
            for (int i = 0; i < imageData.length; i++) {
                ByteBuffer source = imageData[i].duplicate();
                int side = (int) Math.sqrt(source.remaining() / 4.0D);
                if (side <= 0 || side * side * 4 != source.remaining()) continue;
                ByteBuffer pixels = stack.malloc(source.remaining());
                pixels.put(source).flip();
                GLFWImage image = images.get(i);
                image.set(side, side, pixels);
            }
            glfwSetWindowIcon(window, images.position(0));
        }
    }

    public static void setVSyncEnabled(boolean value) {
        vsync = value;
        if (created) {
            glfwMakeContextCurrent(window);
            glfwSwapInterval(value ? 1 : 0);
        }
    }

    public static void update() {
        if (!created) return;
        glfwPollEvents();
        glfwSwapBuffers(window);
    }

    public static void sync(int framesPerSecond) {
        if (framesPerSecond <= 0) return;
        long frameDuration = 1_000_000_000L / framesPerSecond;
        long now = System.nanoTime();
        if (nextFrameNanos == 0L || now - nextFrameNanos > frameDuration * 2L) {
            nextFrameNanos = now;
        }
        nextFrameNanos += frameDuration;
        long remaining;
        while ((remaining = nextFrameNanos - System.nanoTime()) > 0L) {
            if (remaining > 2_000_000L) {
                try {
                    Thread.sleep(1L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            } else {
                // Park instead of yield-spinning: same frame pacing without burning CPU.
                LockSupport.parkNanos(remaining);
            }
        }
    }

    public static long handle() {
        return window;
    }

    public static boolean isFullscreen() {
        return fullscreen;
    }

    private static VideoMode fromNative(GLFWVidMode mode) {
        return new VideoMode(mode.width(), mode.height(), mode.redBits() + mode.greenBits() + mode.blueBits(), mode.refreshRate());
    }

    private static boolean isWayland() {
        return glfwGetPlatform() == GLFW_PLATFORM_WAYLAND;
    }

    private static void updateFramebufferSize() {
        if (!created) return;
        try (MemoryStack stack = stackPush()) {
            IntBuffer w = stack.mallocInt(1);
            IntBuffer h = stack.mallocInt(1);
            glfwGetFramebufferSize(window, w, h);
            glfwGetWindowSize(window, w, h);
            logicalWidth = Math.max(1, w.get(0));
            logicalHeight = Math.max(1, h.get(0));
            glfwGetFramebufferSize(window, w, h);
            width = Math.max(1, w.get(0));
            height = Math.max(1, h.get(0));
        }
    }
}
