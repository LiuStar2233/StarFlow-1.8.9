package io.starflow.module.audio.resource;

import io.starflow.StarFlow;
import io.starflow.module.audio.resource.SoundLoader;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.openal.AL10;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

public class SoundCache {
    private static final Map<ResourceLocation, SoundLoader.AudioData> cache = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Integer> bufferCache = new ConcurrentHashMap<>();
    /** 正在进行的加载任务，按资源键去重，相同资源的并发请求共享同一次解码。 */
    private static final Map<ResourceLocation, PendingLoad> pendingLoads = new ConcurrentHashMap<>();
    /**
     * Guards the reference hand-off between {@link #getOrLoadRetained} and {@link #purge}:
     * without it, a purge running between a load and the caller's retain would free data
     * that is still in flight.
     * 只用于引用交接，禁止在持有该锁时执行文件读取或解码。
     */
    private static final Object LOCK = new Object();
    /** 每次 purge 递增；重载前开始的加载不得把旧结果写入新缓存。 */
    private static volatile long purgeGeneration;
    private static IResourceManager resourceManager;

    private static final class PendingLoad {
        private final CompletableFuture<SoundLoader.AudioData> future = new CompletableFuture<>();
        private final AtomicBoolean owner = new AtomicBoolean(false);
    }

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
        return loadAndCache(location);
    }

    /**
     * Same as {@link #getOrLoad}, but keeps one extra reference on the returned instance.
     * Callers must call {@link SoundLoader.AudioData#release()} when done.
     */
    public static SoundLoader.AudioData getOrLoadRetained(ResourceLocation location) {
        synchronized (LOCK) {
            SoundLoader.AudioData cached = cache.get(location);
            if (cached != null) {
                cached.retain();
                return cached;
            }
        }
        // 耗时的读取与解码在锁外执行：不同资源的首次加载可以并行
        SoundLoader.AudioData data = loadAndCache(location);
        if (data == null) return null;
        synchronized (LOCK) {
            if (cache.get(location) == data) {
                data.retain();
                return data;
            }
        }
        // 加载与保留之间缓存被清空（资源重载）；放弃本次结果，下次请求会重新加载
        return null;
    }

    /**
     * Decodes the resource at most once per cache generation, deduplicating concurrent
     * requests for the same location. The caller thread performs the actual load (audio
     * loading already runs on the engine's IO pool), so no extra threads are created.
     */
    private static SoundLoader.AudioData loadAndCache(ResourceLocation location) {
        PendingLoad load = pendingLoads.computeIfAbsent(location, loc -> new PendingLoad());
        if (load.owner.compareAndSet(false, true)) {
            SoundLoader.AudioData data = null;
            try {
                long generation = purgeGeneration;
                data = SoundLoader.loadAndDecode(location, resourceManager);
                if (data != null) {
                    if (generation != purgeGeneration) {
                        // 加载期间缓存被清空（资源重载）；旧结果不得污染新缓存
                        data.release();
                        data = null;
                    } else {
                        SoundLoader.AudioData previous = cache.putIfAbsent(location, data);
                        if (previous != null) {
                            data.release();
                            data = previous;
                        }
                    }
                }
            } catch (Throwable t) {
                StarFlow.LOGGER.error("音频资源加载失败: {}", location, t);
                data = null;
            } finally {
                pendingLoads.remove(location, load);
                load.future.complete(data);
            }
            return data;
        }
        try {
            return load.future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException e) {
            StarFlow.LOGGER.error("音频资源加载失败: {}", location, e.getCause());
            return null;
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
     * Drops all cached sounds and buffers. Must only be called while no OpenAL buffer ids
     * are in use: either with the audio engine stopped, or on the audio thread while the
     * context is being destroyed (device loss / switch), since buffer ids belong to the
     * destroyed context and deleting stale ids in a fresh context could hit buffers
     * created after the restart.
     */
    public static void purge() {
        synchronized (LOCK) {
            cache.values().forEach(SoundLoader.AudioData::release);
            cache.clear();
            bufferCache.clear();
            purgeGeneration++;
        }
    }
}
