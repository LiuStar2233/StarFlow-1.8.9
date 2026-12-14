package io.starflow.module.audio.engine;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;

import java.util.PriorityQueue;

public class DelayedSoundScheduler {

    private final PriorityQueue<DelayedSound> delayedSounds = new PriorityQueue<>();

    public void schedule(ISound sound, SoundCategory category, int delayTicks) {
        int playTime = Minecraft.getMinecraft().ingameGUI.getUpdateCounter() + delayTicks;
        synchronized (delayedSounds) {
            delayedSounds.add(new DelayedSound(sound, category, playTime));
        }
    }

    public void process(io.starflow.module.audio.SoundManager manager) {
        int currentTick = Minecraft.getMinecraft().ingameGUI.getUpdateCounter();
        synchronized (delayedSounds) {
            while (!delayedSounds.isEmpty() && delayedSounds.peek().getPlayTime() <= currentTick) {
                DelayedSound ds = delayedSounds.poll();
                if (ds != null) {
                    manager.playSound(ds.getSound(), ds.getCategory());
                }
            }
        }
    }

    public void clear() {
        synchronized (delayedSounds) {
            delayedSounds.clear();
        }
    }
}