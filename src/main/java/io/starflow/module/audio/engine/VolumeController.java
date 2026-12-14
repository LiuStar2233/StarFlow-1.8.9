package io.starflow.module.audio.engine;

import io.starflow.module.audio.engine.IAudioEngine;
import io.starflow.module.audio.engine.PlayingSound;
import io.starflow.module.audio.util.SoundMathUtil;
import io.starflow.module.audio.engine.SoundState;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundPoolEntry;

import java.util.Map;

public class VolumeController {

    private final IAudioEngine engine;
    private final Map<ISound, PlayingSound> playingSounds;

    public VolumeController(IAudioEngine engine, Map<ISound, PlayingSound> playingSounds) {
        this.engine = engine;
        this.playingSounds = playingSounds;
    }

    public void setCategoryVolume(SoundCategory category, float volume) {
        if (!engine.isRunning()) return;

        if (category == SoundCategory.MASTER) {
            engine.setMasterVolume(volume);
        } else {
            for (PlayingSound playingSound : playingSounds.values()) {
                if (playingSound.getCategory() == category) {
                    ISound sound = playingSound.getSound();
                    SoundPoolEntry poolEntry = playingSound.getSoundPoolEntry();
                    float newVolume = SoundMathUtil.getNormalizedVolume(sound, poolEntry, volume);
                    engine.updateSourceVolume(sound, newVolume);

                    SoundState currentState = playingSound.getSoundState();
                    if (currentState != null) {
                        playingSound.setSoundState(new SoundState(
                                currentState.x, currentState.y, currentState.z,
                                newVolume, currentState.pitch, currentState.occlusion
                        ));
                    }
                }
            }
        }
    }
}
