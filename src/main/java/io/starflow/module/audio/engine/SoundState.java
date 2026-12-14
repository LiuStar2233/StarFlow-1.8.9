package io.starflow.module.audio.engine;

public class SoundState {
    public final float x, y, z;
    public final float volume;
    public final float pitch;
    public final float occlusion;

    public SoundState(float x, float y, float z, float volume, float pitch, float occlusion) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.volume = volume;
        this.pitch = pitch;
        this.occlusion = occlusion;
    }

    public boolean isCloseEnough(SoundState other) {
        if (other == null) return false;
        return isCloseEnough(other.x, other.y, other.z, other.volume, other.pitch, other.occlusion);
    }

    public boolean isCloseEnough(float x, float y, float z, float volume, float pitch, float occlusion) {
        return Math.abs(this.x - x) < 0.01f &&
                Math.abs(this.y - y) < 0.01f &&
                Math.abs(this.z - z) < 0.01f &&
                Math.abs(this.volume - volume) < 0.01f &&
                Math.abs(this.pitch - pitch) < 0.01f &&
                Math.abs(this.occlusion - occlusion) < 0.05f;
    }
}