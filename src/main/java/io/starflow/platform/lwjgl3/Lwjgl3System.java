package io.starflow.platform.lwjgl3;

import java.awt.Desktop;
import java.net.URI;

public final class Lwjgl3System {
    private Lwjgl3System() {
    }

    public static String version() {
        return "3.4.3";
    }

    public static long time() {
        return System.nanoTime();
    }

    public static long timerResolution() {
        return 1_000_000_000L;
    }

    public static void openUrl(String url) {
        Thread thread = new Thread(() -> {
            try {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().browse(URI.create(url));
                }
            } catch (Exception e) {
                throw new IllegalStateException("Unable to open URL: " + url, e);
            }
        }, "StarFlow URL Opener");
        thread.setDaemon(true);
        thread.start();
    }
}
