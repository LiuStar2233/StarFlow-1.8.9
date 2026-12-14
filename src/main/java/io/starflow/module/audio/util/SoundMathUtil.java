package io.starflow.module.audio.util;

import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundPoolEntry;
import net.minecraft.util.MathHelper;

public final class SoundMathUtil {
    private SoundMathUtil() {
    }

    public static float getNormalizedVolume(ISound sound, SoundPoolEntry entry, float categoryVolume) {
        return (float) MathHelper.clamp_double((double) sound.getVolume() * entry.getVolume(), 0.0D, 1.0D) * categoryVolume;
    }

    public static float getNormalizedPitch(ISound sound, SoundPoolEntry entry) {
        return (float) MathHelper.clamp_double((double) sound.getPitch() * entry.getPitch(), 0.5D, 2.0D);
    }
}
