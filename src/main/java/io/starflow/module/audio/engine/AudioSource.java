package io.starflow.module.audio.engine;

import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.openal.AL11.*;
import static org.lwjgl.openal.EXTEfx.*;
import static org.lwjgl.system.MemoryStack.*;

import org.lwjgl.system.MemoryStack;

public class AudioSource {
    private final int id;
    private volatile boolean isAvailable = true;

    public AudioSource(int id) {
        this.id = id;
    }

    public int getId() {
        return id;
    }

    public void bindBuffer(int bufferId) {
        alSourcei(id, AL_BUFFER, bufferId);
    }

    public void play() {
        alSourcePlay(id);
    }

    public void stop() {
        alSourceStop(id);
    }

    public void pause() {
        alSourcePause(id);
    }

    public void setLooping(boolean looping) {
        alSourcei(id, AL_LOOPING, looping ? AL_TRUE : AL_FALSE);
    }

    public void setVolume(float volume) {
        alSourcef(id, AL_GAIN, volume);
    }

    public void setPitch(float pitch) {
        alSourcef(id, AL_PITCH, pitch);
    }

    public void setPosition(float x, float y, float z) {
        alSource3f(id, AL_POSITION, x, y, z);
    }

    public void setRelative(boolean relative) {
        alSourcei(id, AL_SOURCE_RELATIVE, relative ? AL_TRUE : AL_FALSE);
    }
    
    public boolean isRelative() {
        return alGetSourcei(id, AL_SOURCE_RELATIVE) == AL_TRUE;
    }

    public void setRolloffFactor(float factor) {
        alSourcef(id, AL_ROLLOFF_FACTOR, factor);
    }

    public void setReferenceDistance(float distance) {
        alSourcef(id, AL_REFERENCE_DISTANCE, distance);
    }

    public void setMaxDistance(float distance) {
        alSourcef(id, AL_MAX_DISTANCE, distance);
    }

    public void setFilter(int filterId) {
        try (MemoryStack stack = stackPush()) {
            alSourcei(id, AL_DIRECT_FILTER, filterId);
        }
    }

    public boolean isAvailable() {
        return isAvailable;
    }

    public void setAvailable(boolean available) {
        this.isAvailable = available;
    }

    public int getSourceState() {
        try (MemoryStack stack = stackPush()) {
            return alGetSourcei(id, AL_SOURCE_STATE);
        }
    }

    public boolean isPlaying() {
        return getSourceState() == AL_PLAYING;
    }

    public boolean isPaused() {
        return getSourceState() == AL_PAUSED;
    }

    public boolean isStopped() {
        int state = getSourceState();
        return state == AL_STOPPED || state == AL_INITIAL;
    }

    public void delete() {
        stop();
        bindBuffer(0);
        try (MemoryStack stack = stackPush()) {
            alDeleteSources(id);
        }
    }

    public void reset() {
        try (MemoryStack stack = stackPush()) {
            stop();
            bindBuffer(0);
            setVolume(1.0f);
            setPitch(1.0f);
            setPosition(0, 0, 0);
            setRelative(false);
            setLooping(false);
            setRolloffFactor(1.0f);
            setReferenceDistance(0.0f);
            setMaxDistance(Float.MAX_VALUE);
            setFilter(AL_FILTER_NULL);
            isAvailable = true;
        }
    }
}