package io.starflow.module.audio;

import io.starflow.StarFlow;
import io.starflow.module.audio.engine.GainController;
import io.starflow.module.audio.engine.SourcePool;
import io.starflow.module.audio.stream.IAudioStream;
import io.starflow.module.audio.stream.StreamWorker;
import io.starflow.module.audio.engine.AudioSource;
import io.starflow.module.audio.resource.SoundCache;
import io.starflow.module.audio.util.MemoryTracker;
import io.starflow.module.audio.resource.SoundLoader;
import net.minecraft.client.audio.ISound;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALCCapabilities;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.locks.LockSupport;

import io.starflow.module.audio.engine.IAudioEngine;

import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.openal.ALC10.*;
import static org.lwjgl.openal.EXTEfx.*;
import static org.lwjgl.openal.EXTDisconnect.ALC_CONNECTED;
import static org.lwjgl.openal.EnumerateAllExt.ALC_DEFAULT_ALL_DEVICES_SPECIFIER;
import static org.lwjgl.system.MemoryStack.*;
import static org.lwjgl.system.MemoryUtil.NULL;

import org.lwjgl.system.MemoryStack;

public final class SoundEngine implements IAudioEngine {
    private long device = NULL;
    private long context = NULL;
    private volatile boolean running = false;
    /** 仅音频线程访问：当前上下文是否可用（设备丢失/切换后置为 false，等待重建）。 */
    private boolean contextAlive = false;
    private boolean disconnectExt;
    private boolean enumerateAllExt;
    private String defaultDeviceName;
    private Thread audioThread;

    private SourcePool sourcePool;

    private final Map<ISound, AudioSource> activeSources = new ConcurrentHashMap<>();
    private final Set<ISound> pendingSounds = ConcurrentHashMap.newKeySet();
    private final Map<AudioSource, Integer> sourceFilters = new ConcurrentHashMap<>();
    private final Map<AudioSource, GainController> gainControllers = new ConcurrentHashMap<>();
    private final Queue<StreamWorker> streamingWorkers = new ConcurrentLinkedQueue<>();
    private final Queue<Runnable> commandQueue = new ArrayBlockingQueue<>(1024);
    private ExecutorService ioExecutor;

    public void start() {
        if (running) return;
        running = true;
        int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        ioExecutor = new ThreadPoolExecutor(threads, threads, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(128), r -> {
            Thread t = new Thread(r, "StarFlow Audio IO");
            t.setDaemon(true);
            return t;
        }, new ThreadPoolExecutor.AbortPolicy());
        audioThread = new Thread(this::runLoop, "StarFlow Audio Thread");
        audioThread.setDaemon(true);
        audioThread.start();
    }

    private void runLoop() {
        // start() 已将 running 置位。若 shutdown() 先于本线程执行，直接退出；
        // 不能在这里重新置位 running，否则 shutdown 与初始化的竞态会导致线程无法退出
        if (!running) {
            cleanupInternal();
            return;
        }
        try {
            initOpenAL();
            if (context != NULL) {
                this.sourcePool = new SourcePool(64);
                this.initFilters();
            }
            this.contextAlive = context != NULL;

            long lastHealthCheck = System.nanoTime();
            while (running) {
                if (contextAlive) {
                    processCommands();
                    updateGainControllers();
                    updateStreamingWorkers();
                    cleanupStoppedSources();
                }

                long currentTime = System.nanoTime();
                if (currentTime - lastHealthCheck > 3_000_000_000L) {
                    lastHealthCheck = currentTime;
                    if (!contextAlive || deviceNeedsReinit()) {
                        reinitAudioContext();
                        contextAlive = context != NULL;
                    } else {
                        performHealthCheck();
                    }
                }
                LockSupport.parkNanos(5_000_000L);
            }
        } catch (Throwable t) {
            StarFlow.LOGGER.fatal("Audio system crashed, service stopped.", t);
        } finally {
            cleanupInternal();
        }
    }

    private void initOpenAL() {
        try {
            this.device = alcOpenDevice((ByteBuffer) null);
            if (device == NULL) throw new IllegalStateException("Failed to open OpenAL device");

            ALCCapabilities deviceCaps = ALC.createCapabilities(device);
            this.context = alcCreateContext(device, (IntBuffer) null);
            if (context == NULL) throw new IllegalStateException("Failed to create OpenAL context");

            if (!alcMakeContextCurrent(context)) throw new IllegalStateException("Failed to set current context");
            AL.createCapabilities(deviceCaps);

            // LWJGL3/OpenAL Soft 扩展：设备断连检测与默认输出设备枚举
            ALCCapabilities alcCaps = ALC.getCapabilities();
            this.disconnectExt = alcCaps.ALC_EXT_disconnect;
            this.enumerateAllExt = alcCaps.ALC_ENUMERATE_ALL_EXT;
            this.defaultDeviceName = enumerateAllExt ? alcGetString(NULL, ALC_DEFAULT_ALL_DEVICES_SPECIFIER) : null;
        } catch (Throwable t) {
            destroyContext();
            throw t;
        }
    }

    /**
     * 检测输出设备是否断连，或系统默认输出设备是否已切换。仅在音频线程调用。
     */
    private boolean deviceNeedsReinit() {
        if (device == NULL) return true;
        if (disconnectExt) {
            try (MemoryStack stack = stackPush()) {
                IntBuffer connected = stack.mallocInt(1);
                alcGetIntegerv(device, ALC_CONNECTED, connected);
                if (alcGetError(device) == ALC_NO_ERROR && connected.get(0) == ALC_FALSE) {
                    StarFlow.LOGGER.warn("OpenAL device disconnected; audio will be reinitialized.");
                    return true;
                }
            }
        }
        if (enumerateAllExt) {
            String currentDefault = alcGetString(NULL, ALC_DEFAULT_ALL_DEVICES_SPECIFIER);
            if (currentDefault != null && !currentDefault.equals(defaultDeviceName)) {
                StarFlow.LOGGER.info("Default audio output device changed: {} -> {}", defaultDeviceName, currentDefault);
                defaultDeviceName = currentDefault;
                return true;
            }
        }
        return false;
    }

    /**
     * 设备断连或切换后重建 OpenAL 上下文：先停止并释放旧上下文上的全部资源，
     * 再重新打开设备。失败时保持无上下文状态，健康检查会在下一轮重试。
     * 仅在音频线程调用。
     */
    private void reinitAudioContext() {
        StarFlow.LOGGER.info("Reinitializing OpenAL context (audio device changed or lost).");
        streamingWorkers.forEach(StreamWorker::stop);
        streamingWorkers.clear();
        activeSources.values().forEach(this::releaseSource);
        activeSources.clear();
        pendingSounds.clear();
        gainControllers.clear();
        sourceFilters.clear();
        if (sourcePool != null) {
            sourcePool.deleteAll();
            sourcePool = null;
        }
        SoundCache.purge(); // 旧 buffer id 属于已销毁的上下文，必须整体丢弃
        destroyContext();
        try {
            initOpenAL();
        } catch (Throwable t) {
            StarFlow.LOGGER.warn("OpenAL device unavailable after reinit; will retry.", t);
            return;
        }
        this.sourcePool = new SourcePool(64);
        this.initFilters();
        StarFlow.LOGGER.info("OpenAL context reinitialized successfully.");
    }

    private void destroyContext() {
        try (MemoryStack stack = stackPush()) {
            if (context != NULL) {
                alcMakeContextCurrent(NULL);
                alcDestroyContext(context);
                context = NULL;
            }
            if (device != NULL) {
                alcCloseDevice(device);
                device = NULL;
            }
        }
    }

    private void processCommands() {
        Runnable command;
        while ((command = commandQueue.poll()) != null) {
            try {
                command.run();
            } catch (Exception e) {
                StarFlow.LOGGER.error("Error executing audio command", e);
            }
        }
    }

    private void updateGainControllers() {
        if (gainControllers.isEmpty()) return;
        gainControllers.entrySet().removeIf(entry -> entry.getValue().update());
    }

    private void cleanupInternal() {
        this.running = false;
        this.contextAlive = false;
        // Handlers early-return once running is false, so draining releases in-flight
        // PCM buffers and completes pending futures instead of leaking them.
        processCommands();
        // 上下文可能已失效（设备丢失且重建失败），OpenAL 清理阶段需容忍异常，保证流与线程仍被关闭
        try {
            streamingWorkers.forEach(StreamWorker::stop);
        } catch (Throwable t) {
            StarFlow.LOGGER.warn("Streaming worker cleanup skipped: OpenAL context unavailable", t);
        }
        streamingWorkers.clear();
        if (ioExecutor != null) {
            ioExecutor.shutdownNow();
        }
        try {
            if (sourcePool != null) {
                sourcePool.deleteAll();
            }
        } catch (Throwable t) {
            StarFlow.LOGGER.warn("Source pool cleanup skipped: OpenAL context unavailable", t);
        }
        gainControllers.clear();
        activeSources.clear();
        pendingSounds.clear();

        destroyContext();
        StarFlow.LOGGER.info("Audio system resources fully reclaimed.");
    }

    private void cleanupStoppedSources() {
        activeSources.entrySet().removeIf(entry -> {
            AudioSource source = entry.getValue();
            if (source.isStopped() && !hasStreamingWorker(source)) {
                releaseSource(source);
                return true;
            }
            return false;
        });
    }

    private boolean hasStreamingWorker(AudioSource source) {
        for (StreamWorker worker : streamingWorkers) {
            if (worker.getSource() == source) {
                return true;
            }
        }
        return false;
    }

    private void initFilters() {
        if (sourcePool == null) return;
        try (MemoryStack stack = stackPush()) {
            for (AudioSource source : sourcePool.getAllSources()) {
                int filterId = alGenFilters();
                if (alGetError() == AL_NO_ERROR) {
                    alFilteri(filterId, AL_FILTER_TYPE, AL_FILTER_LOWPASS);
                    sourceFilters.put(source, filterId);
                }
            }
        }
    }

    private AudioSource findFreeSource() {
        if (sourcePool == null) return null;
        AudioSource source = sourcePool.acquire();
        if (source != null && alGetError() != AL_NO_ERROR) {
            StarFlow.LOGGER.warn("Failed to acquire a clean audio source.");
            sourcePool.release(source);
            return null;
        }
        return source;
    }

    private boolean submit(Runnable task) {
        if (running) {
            return commandQueue.offer(task);
        }
        return false;
    }

    private void releaseSource(AudioSource source) {
        if (sourcePool != null) {
            gainControllers.remove(source);
            sourcePool.release(source);
        }
    }

    public void updateListener(float x, float y, float z, float[] orientation) {
        submit(() -> {
            alListener3f(AL_POSITION, x, y, z);
            alListenerfv(AL_ORIENTATION, orientation);
        });
    }

    private void handleStreamPlay(ISound sound, IAudioStream stream, CompletableFuture<AudioSource> future, float targetVolume, float pitch, float maxDistance, int fadeInTicks) {
        if (!running) {
            safeClose(stream);
            pendingSounds.remove(sound);
            future.complete(null);
            return;
        }
        if (!pendingSounds.contains(sound)) {
            safeClose(stream);
            future.complete(null);
            return;
        }
        AudioSource source = findFreeSource();
        if (source == null) {
            safeClose(stream);
            pendingSounds.remove(sound);
            future.complete(null);
            return;
        }

        StreamWorker worker = new StreamWorker(source, stream, sound.canRepeat(), ioExecutor);
        if (worker.start()) {
            activeSources.put(sound, source);
            streamingWorkers.add(worker);
            
            float startVolume = (fadeInTicks > 0) ? 0.0f : targetVolume;
            setupSourceProperties(source, sound, startVolume, pitch, maxDistance);
            
            if (fadeInTicks > 0) {
                GainController controller = new GainController(source, 0f);
                controller.setTarget(targetVolume, fadeInTicks);
                gainControllers.put(source, controller);
            }
            
            source.play();
            future.complete(source);
        } else {
            worker.stop();
            releaseSource(source);
            future.complete(null);
        }
        pendingSounds.remove(sound);
    }

    private void handleStaticPlay(ISound sound, SoundLoader.AudioData data, ResourceLocation location, CompletableFuture<AudioSource> future, float targetVolume, float pitch, float maxDistance, int fadeInTicks) {
        if (!running) {
            if (data != null) data.release();
            pendingSounds.remove(sound);
            future.complete(null);
            return;
        }
        if (!pendingSounds.contains(sound) || data == null) {
            if (data != null) data.release();
            future.complete(null);
            return;
        }
        int bufferId = SoundCache.uploadBuffer(location, data);
        data.release();
        if (bufferId <= 0) {
            pendingSounds.remove(sound);
            future.complete(null);
            return;
        }
        AudioSource source = findFreeSource();
        if (source == null) {
            pendingSounds.remove(sound);
            future.complete(null);
            return;
        }

        activeSources.put(sound, source);
        pendingSounds.remove(sound);
        source.bindBuffer(bufferId);
        
        float startVolume = (fadeInTicks > 0) ? 0.0f : targetVolume;
        setupSourceProperties(source, sound, startVolume, pitch, maxDistance);
        
        if (fadeInTicks > 0) {
            GainController controller = new GainController(source, 0f);
            controller.setTarget(targetVolume, fadeInTicks);
            gainControllers.put(source, controller);
        }
        
        source.setLooping(sound.canRepeat());
        source.play();
        future.complete(source);
    }

    public CompletableFuture<AudioSource> play(ISound sound, ResourceLocation location, boolean isStreaming, float volume, float pitch, float maxDistance) {
        return playInternal(sound, location, isStreaming, volume, pitch, maxDistance, 0);
    }
    
    public CompletableFuture<AudioSource> playAndFadeIn(ISound sound, ResourceLocation location, boolean isStreaming, float targetVolume, float pitch, float maxDistance, int fadeInTicks) {
        return playInternal(sound, location, isStreaming, targetVolume, pitch, maxDistance, fadeInTicks);
    }

    private CompletableFuture<AudioSource> playInternal(ISound sound, ResourceLocation location, boolean isStreaming, float volume, float pitch, float maxDistance, int fadeInTicks) {
        if (!running) return CompletableFuture.completedFuture(null);
        pendingSounds.add(sound);
        CompletableFuture<AudioSource> future = new CompletableFuture<>();
        try {
            ioExecutor.submit(() -> {
                try {
                    if (isStreaming) {
                        IAudioStream stream = SoundLoader.createStream(location, SoundCache.getResourceManager());
                        if (stream != null) {
                            if (!submit(() -> handleStreamPlay(sound, stream, future, volume, pitch, maxDistance, fadeInTicks))) {
                                safeClose(stream);
                                pendingSounds.remove(sound);
                                future.complete(null);
                            }
                        } else {
                            pendingSounds.remove(sound);
                            future.complete(null);
                        }
                    } else {
                        SoundLoader.AudioData data = SoundCache.getOrLoadRetained(location);
                        if (data != null) {
                            if (!submit(() -> handleStaticPlay(sound, data, location, future, volume, pitch, maxDistance, fadeInTicks))) {
                                data.release();
                                pendingSounds.remove(sound);
                                future.complete(null);
                            }
                        } else {
                            pendingSounds.remove(sound);
                            future.complete(null);
                        }
                    }
                } catch (Exception e) {
                    StarFlow.LOGGER.error("Failed to load audio: {}", location, e);
                    pendingSounds.remove(sound);
                    future.complete(null);
                }
            });
        } catch (RejectedExecutionException e) {
            pendingSounds.remove(sound);
            future.complete(null);
            StarFlow.LOGGER.warn("Audio IO queue is full; dropping sound request: {}", location);
        }
        return future;
    }

    private void setupSourceProperties(AudioSource source, ISound sound, float volume, float pitch, float maxDistance) {
        source.setVolume(volume);
        source.setPitch(pitch);
        source.setPosition(sound.getXPosF(), sound.getYPosF(), sound.getZPosF());
        source.setReferenceDistance(0.0f);
        source.setMaxDistance(maxDistance);
        source.setRolloffFactor(1.0f);
        source.setRelative(sound.getAttenuationType() == ISound.AttenuationType.NONE);
        if (source.isRelative()) {
            source.setPosition(0, 0, 0);
        }
        
        Integer filterId = sourceFilters.get(source);
        if (filterId != null) {
            alFilterf(filterId, AL_LOWPASS_GAIN, 1.0f);
            alFilterf(filterId, AL_LOWPASS_GAINHF, 1.0f);
            source.setFilter(filterId);
        }
    }

    public void updateSource(ISound sound, float volume, float pitch, float x, float y, float z) {
        submit(() -> {
            AudioSource source = activeSources.get(sound);
            if (source != null) {
                source.setVolume(volume);
                source.setPitch(pitch);
                if (!source.isRelative()) {
                    source.setPosition(x, y, z);
                }
            }
        });
    }
    
    public void updateSourceVolume(ISound sound, float volume) {
        submit(() -> {
            AudioSource source = activeSources.get(sound);
            if (source != null) {
                source.setVolume(volume);
            }
        });
    }
    
    public void updateOcclusion(ISound sound, float occlusion) {
        submit(() -> {
            AudioSource source = activeSources.get(sound);
            if (source != null) {
                Integer filterId = sourceFilters.get(source);
                if (filterId != null) {
                    float gain = 1.0f - (occlusion * 0.5f);
                    float gainHF = 1.0f - (occlusion * 0.9f);
                    alFilterf(filterId, AL_LOWPASS_GAIN, gain);
                    alFilterf(filterId, AL_LOWPASS_GAINHF, gainHF);
                    source.setFilter(filterId);
                }
            }
        });
    }

    public void stopSingleSound(ISound sound) {
        pendingSounds.remove(sound);
        submit(() -> {
            AudioSource source = activeSources.remove(sound);
            if (source == null && sound != null) {
                // 回退：事件路径（如唱片机停止事件）重建的 ISound 与播放实例不同时，
                // 按声音位置匹配，保证同位置的声音仍能被停止
                for (Map.Entry<ISound, AudioSource> entry : activeSources.entrySet()) {
                    if (sound.getSoundLocation().equals(entry.getKey().getSoundLocation())) {
                        source = activeSources.remove(entry.getKey());
                        StarFlow.LOGGER.info("[SF-AUDIO-DIAG] stopSingleSound matched by location fallback: {}", sound.getSoundLocation());
                        break;
                    }
                }
            }
            if (source == null) {
                StarFlow.LOGGER.info("[SF-AUDIO-DIAG] stopSingleSound: no active source for {} (pending removed)", sound == null ? "null" : sound.getSoundLocation());
                return;
            }
            final AudioSource sourceToRelease = source;
            streamingWorkers.removeIf(worker -> {
                if (worker.getSource() == sourceToRelease) {
                    worker.stop();
                    return true;
                }
                return false;
            });
            releaseSource(sourceToRelease);
        });
    }

    public boolean isSourceActive(ISound sound) {
        return activeSources.containsKey(sound) || pendingSounds.contains(sound);
    }

    public void stopAll() {
        submit(() -> {
            streamingWorkers.forEach(StreamWorker::stop);
            streamingWorkers.clear();
            activeSources.values().forEach(this::releaseSource);
            activeSources.clear();
            pendingSounds.clear();
            gainControllers.clear();
        });
    }

    public void pauseAll() {
        submit(() -> activeSources.values().forEach(AudioSource::pause));
    }

    public void resumeAll() {
        submit(() -> activeSources.values().forEach(source -> {
            if (source.isPaused()) source.play();
        }));
    }

    public void shutdown() {
        running = false;
        if (audioThread != null) {
            LockSupport.unpark(audioThread);
            if (Thread.currentThread() != audioThread) {
                try {
                    audioThread.join(2000L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private void performHealthCheck() {
        int error = alGetError();
        if (error != AL_NO_ERROR) {
            StarFlow.LOGGER.warn("OpenAL error detected: 0x{}", Integer.toHexString(error));
        }
        if (sourcePool != null && activeSources.size() > sourcePool.getMaxSources() * 0.8) {
            StarFlow.LOGGER.warn("High audio source usage: {}/{}", activeSources.size(), sourcePool.getMaxSources());
        }
    }

    private void updateStreamingWorkers() {
        streamingWorkers.removeIf(worker -> {
            boolean alive = worker.update();
            if (!alive) {
                worker.stop();
            }
            return !alive;
        });
    }
    
    private void safeClose(IAudioStream stream) {
        if (stream != null) {
            try {
                stream.close();
            } catch (Exception ignored) {}
        }
    }
    
    public void setMasterVolume(float volume) {
        submit(() -> alListenerf(AL_GAIN, volume));
    }

    @Override
    public ExecutorService getIoExecutor() {
        return ioExecutor;
    }

    public boolean isRunning() {
        return running;
    }
}
