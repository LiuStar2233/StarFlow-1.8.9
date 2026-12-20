package io.starflow.module.audio.resource;

import net.minecraft.client.audio.SoundEventAccessorComposite;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundPoolEntry;
import net.minecraft.util.ResourceLocation;

import java.util.concurrent.Executor;

public class SoundPreloader {
    private final SoundHandler handler;

    public SoundPreloader(SoundHandler handler) {
        this.handler = handler;
    }

    /**
     * Warms up the cache for common UI sounds. Decoding must not run on the client thread,
     * so the actual load is dispatched to the audio IO executor.
     */
    public void preload(Executor executor) {
        String[] preloadList = {
                "minecraft:gui.button.press",
                "minecraft:random.click",
                "minecraft:random.orb",
                "minecraft:random.levelup"
        };

        for (String sound : preloadList) {
            ResourceLocation loc = new ResourceLocation(sound);
            SoundEventAccessorComposite accessor = handler.getSound(loc);
            if (accessor != null) {
                SoundPoolEntry entry = accessor.cloneEntry();
                if (entry != SoundHandler.missing_sound) {
                    ResourceLocation actualLocation = entry.getSoundPoolEntryLocation();
                    executor.execute(() -> SoundCache.getOrLoad(actualLocation));
                }
            }
        }
    }
}