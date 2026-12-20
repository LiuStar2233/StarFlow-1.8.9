package io.starflow.module.audio.engine;

import io.starflow.StarFlow;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.system.MemoryStack.*;

import org.lwjgl.system.MemoryStack;

public class SourcePool {
    private final List<AudioSource> allSources = new CopyOnWriteArrayList<>();
    private final Queue<AudioSource> freeSources = new ConcurrentLinkedQueue<>();
    private final int maxSources;

    public SourcePool(int maxSources) {
        this.maxSources = Math.min(maxSources, 32); // Hard cap at 32
        allocateSources();
    }

    private void allocateSources() {
        try (MemoryStack stack = stackPush()) {
            for (int i = 0; i < this.maxSources; i++) {
                int sourceId = alGenSources();
                if (alGetError() == AL_NO_ERROR && sourceId != 0) {
                    AudioSource source = new AudioSource(sourceId);
                    allSources.add(source);
                    freeSources.offer(source);
                } else {
                    StarFlow.LOGGER.warn("无法生成更多音频源，已创建 {}/{} 个", allSources.size(), maxSources);
                    break; // Stop if we can't generate more sources
                }
            }
        }
    }

    public AudioSource acquire() {
        AudioSource source = freeSources.poll();
        if (source != null) {
            source.reset();
        }
        return source;
    }

    public void release(AudioSource source) {
        // 防止重复归还导致同一个音源出现在空闲队列中两次
        if (source != null && allSources.contains(source) && !freeSources.contains(source)) {
            source.reset();
            freeSources.offer(source);
        }
    }

    public void stopAll() {
        try (MemoryStack stack = stackPush()) {
            for (AudioSource source : allSources) {
                source.stop();
            }
        }
    }

    public void resetAll() {
        activeSources().forEach(this::release);
    }

    public void deleteAll() {
        try (MemoryStack stack = stackPush()) {
            for (AudioSource source : allSources) {
                source.delete();
            }
            allSources.clear();
            freeSources.clear();
        }
    }

    public List<AudioSource> getAllSources() {
        return allSources;
    }

    public List<AudioSource> activeSources() {
        List<AudioSource> active = new CopyOnWriteArrayList<>(allSources);
        active.removeAll(freeSources);
        return active;
    }

    public int getMaxSources() {
        return allSources.size();
    }
}