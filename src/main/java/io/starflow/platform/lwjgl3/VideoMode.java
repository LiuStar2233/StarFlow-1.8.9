package io.starflow.platform.lwjgl3;

import java.util.Objects;

public final class VideoMode {
    private final int width;
    private final int height;
    private final int bitsPerPixel;
    private final int refreshRate;

    public VideoMode(int width, int height) {
        this(width, height, 32, 0);
    }

    public VideoMode(int width, int height, int bitsPerPixel, int refreshRate) {
        this.width = width;
        this.height = height;
        this.bitsPerPixel = bitsPerPixel;
        this.refreshRate = refreshRate;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getBitsPerPixel() {
        return bitsPerPixel;
    }

    public int getFrequency() {
        return refreshRate;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof VideoMode)) return false;
        VideoMode mode = (VideoMode) other;
        return width == mode.width && height == mode.height
                && bitsPerPixel == mode.bitsPerPixel && refreshRate == mode.refreshRate;
    }

    @Override
    public int hashCode() {
        return Objects.hash(width, height, bitsPerPixel, refreshRate);
    }

    @Override
    public String toString() {
        return width + "x" + height + "x" + bitsPerPixel + "@" + refreshRate;
    }
}
