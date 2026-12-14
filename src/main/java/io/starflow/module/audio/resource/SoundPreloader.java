package io.starflow.module.audio.resource;

import net.minecraft.client.audio.SoundEventAccessorComposite;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundPoolEntry;
import net.minecraft.util.ResourceLocation;

public class SoundPreloader {
    private final SoundHandler handler;

    public SoundPreloader(SoundHandler handler) {
        this.handler = handler;
    }

    public void preload() {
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
                    SoundCache.getOrLoad(entry.getSoundPoolEntryLocation());
                }
            }
        }
    }
}