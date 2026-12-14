package io.starflow.module.audio.resource;

import io.starflow.module.audio.resource.SoundLoader;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.openal.AL10;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class SoundCache {
    private static final Map<ResourceLocation, SoundLoader.AudioData> cache = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Integer> bufferCache = new ConcurrentHashMap<>();
    /**
     * Guards the reference hand-off between {@link #getOrLoadRetained} and {@link #purge}:
     * without it, a purge running between a load and the caller's retain would free data
     * that is still in flight.
     */
    private static final Object LOCK = new Object();
    private static IResourceManager resourceManager;

    public static void setResourceManager(IResourceManager manager) {
        resourceManager = manager;
    }

    public static IResourceManager getResourceManager() {
        return resourceManager;
    }

    /**
     * Returns the cached decode result, loading it on first use. The cache owns the returned
     * instance; callers must not release it.
     */
    public static SoundLoader.AudioData getOrLoad(ResourceLocation location) {
        SoundLoader.AudioData data = cache.get(location);
        if (data != null) return data;
        data = SoundLoader.loadAndDecode(location, resourceManager);
        if (data == null) return null;
        SoundLoader.AudioData previous = cache.putIfAbsent(location, data);
        if (previous != null) {
            data.release();
            return previous;
        }
        return data;
    }

    /**
     * Same as {@link #getOrLoad}, but keeps one extra reference on the returned instance.
     * Callers must call {@link SoundLoader.AudioData#release()} when done.
     */
    public static SoundLoader.AudioData getOrLoadRetained(ResourceLocation location) {
        synchronized (LOCK) {
            SoundLoader.AudioData data = getOrLoad(location);
            if (data != null) data.retain();
            return data;
        }
    }

    /**
     * Uploads the given decode result as an OpenAL buffer, reusing an existing buffer for the
     * location. Must be called on the audio thread. Drops the cached RAM copy once uploaded,
     * provided it still points at this exact instance.
     */
    public static int uploadBuffer(ResourceLocation location, SoundLoader.AudioData data) {
        if (data == null) return -1;
        Integer bufferId = bufferCache.get(location);
        if (bufferId != null) return bufferId;

        synchronized (bufferCache) {
            bufferId = bufferCache.get(location);
            if (bufferId != null) return bufferId;

            int newBufferId = AL10.alGenBuffers();
            AL10.alBufferData(newBufferId, data.format, data.pcmData, data.sampleRate);
            bufferCache.put(location, newBufferId);

            synchronized (LOCK) {
                SoundLoader.AudioData cached = cache.get(location);
                if (cached == data) {
                    cache.remove(location);
                    data.release();
                }
            }
            return newBufferId;
        }
    }

    /**
     * Drops all cached sounds and buffers. Must be called with the audio engine stopped:
     * the buffer ids belong to the destroyed context, and deleting stale ids in a fresh
     * context could hit buffers created after the restart.
     */
    public static void purge() {
        synchronized (LOCK) {
            cache.values().forEach(SoundLoader.AudioData::release);
            cache.clear();
            bufferCache.clear();
        }
    }
}
