package io.starflow.module.audio.engine;

import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;

public class DelayedSound implements Comparable<DelayedSound> {
    private final ISound sound;
    private final SoundCategory category;
    private final int playTime;

    public DelayedSound(ISound sound, SoundCategory category, int playTime) {
        this.sound = sound;
        this.category = category;
        this.playTime = playTime;
    }

    public ISound getSound() {
        return sound;
    }

    public SoundCategory getCategory() {
        return category;
    }

    public int getPlayTime() {
        return playTime;
    }

    @Override
    public int compareTo(DelayedSound o) {
        return Integer.compare(this.playTime, o.playTime);
    }
}