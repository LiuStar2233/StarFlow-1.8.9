package io.starflow.module.audio.engine;

import io.starflow.module.audio.engine.AudioSource;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundPoolEntry;

public class PlayingSound {
    private final ISound sound;
    private final SoundCategory category;
    private final SoundPoolEntry soundPoolEntry;
    private final AudioSource audioSource;
    private io.starflow.module.audio.engine.SoundState soundState; // Current state for position, volume, pitch, occlusion

    public PlayingSound(ISound sound, SoundCategory category, SoundPoolEntry soundPoolEntry, AudioSource audioSource) {
        this.sound = sound;
        this.category = category;
        this.soundPoolEntry = soundPoolEntry;
        this.audioSource = audioSource;
        this.soundState = new io.starflow.module.audio.engine.SoundState(sound.getXPosF(), sound.getYPosF(), sound.getZPosF(), 0.0f, 0.0f, 0.0f); // Initial dummy state
    }

    public ISound getSound() {
        return sound;
    }

    public SoundCategory getCategory() {
        return category;
    }

    public SoundPoolEntry getSoundPoolEntry() {
        return soundPoolEntry;
    }

    public AudioSource getAudioSource() {
        return audioSource;
    }

    public io.starflow.module.audio.engine.SoundState getSoundState() {
        return soundState;
    }

    public void setSoundState(io.starflow.module.audio.engine.SoundState soundState) {
        this.soundState = soundState;
    }

    public int getSourceId() {
        return audioSource.getId();
    }
}
