package io.starflow.module.audio;

import io.starflow.StarFlow;
import io.starflow.module.audio.engine.IAudioEngine;
import io.starflow.module.audio.engine.AudioSource;
import io.starflow.module.audio.engine.DelayedSound;
import io.starflow.module.audio.engine.DelayedSoundScheduler;
import io.starflow.module.audio.engine.ListenerController;
import io.starflow.module.audio.engine.VolumeController;
import io.starflow.module.audio.engine.PlayingSound;
import io.starflow.module.audio.engine.SoundState;
import io.starflow.module.audio.util.MemoryTracker;
import io.starflow.module.audio.resource.SoundCache;
import io.starflow.module.audio.resource.SoundPreloader;
import io.starflow.module.audio.util.SoundMathUtil;
import io.starflow.module.audio.util.OcclusionCalculator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.*;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.MarkerManager;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class SoundManager {
    private static final Marker LOG_MARKER = MarkerManager.getMarker("SOUND");

    private final IAudioEngine engine;
    private final GameSettings options;
    private final SoundHandler handler;
    private final List<ITickableSound> tickableSounds = new CopyOnWriteArrayList<>();

    private final Map<ISound, PlayingSound> playingSounds = new ConcurrentHashMap<>();

    private final io.starflow.module.audio.resource.SoundPreloader preloader;
    private final DelayedSoundScheduler delayedSoundScheduler;
    private final ListenerController listenerController;
    private final VolumeController volumeController;

    public SoundManager(SoundHandler handler, GameSettings gameSettings, IResourceManager resourceManager) {
        this.engine = new SoundEngine();
        this.handler = handler;
        this.options = gameSettings;
        SoundCache.setResourceManager(resourceManager);
        this.preloader = new SoundPreloader(handler);
        this.delayedSoundScheduler = new DelayedSoundScheduler();
        this.listenerController = new ListenerController(engine);
        this.volumeController = new VolumeController(engine, playingSounds);
    }

    public void init() {
        if (!engine.isRunning()) {
            this.engine.start();
            this.engine.setMasterVolume(this.options.getSoundLevel(SoundCategory.MASTER));
            StarFlow.LOGGER.info(LOG_MARKER, "StarFlow 音频系统已初始化。");
            preloader.preload(engine.getIoExecutor());
            
            if (!MemoryTracker.checkMemoryUsage()) {
                StarFlow.LOGGER.warn("音频系统初始化时检测到内存使用偏高");
            }
        }
    }

    public void unloadSoundSystem() {
        this.engine.shutdown();
        tickableSounds.clear();
        playingSounds.clear();
        delayedSoundScheduler.clear();
    }

    public void reloadSoundSystem() {
        this.unloadSoundSystem();
        SoundCache.purge();
        this.init();
        
        MemoryTracker.recordAllocation("SystemReload", 0L);
        MemoryTracker.logDebugInfo();
    }

    public boolean isRunning() {
        return engine.isRunning();
    }

    public void updateAllSounds() {
        if (!engine.isRunning()) return;

        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        listenerController.updateListener(player);

        updateTickableSounds(player);
        cleanupStoppedSounds();

        delayedSoundScheduler.process(this);
    }

    private void updateTickableSounds(EntityPlayer player) {
        tickableSounds.removeIf(tickableSound -> {
            if (tickableSound.isDonePlaying() || !isSoundPlaying(tickableSound)) {
                return true;
            }
            tickableSound.update();
            PlayingSound playingSound = playingSounds.get(tickableSound);
            if (playingSound != null) {
                updateSoundState(playingSound, player);
            }
            return false;
        });
    }

    private void cleanupStoppedSounds() {
        playingSounds.entrySet().removeIf(entry -> {
            ISound sound = entry.getKey();
            boolean active = engine.isSourceActive(sound);
            // No need to remove from gainWorkers here, as SoundEngine manages them
            return !active;
        });
    }

    private void updateSoundState(PlayingSound playingSound, EntityPlayer player) {
        ISound sound = playingSound.getSound();
        SoundCategory category = playingSound.getCategory();
        SoundPoolEntry entry = playingSound.getSoundPoolEntry();
        float categoryVolume = getCategoryVolume(category);
        float volume = SoundMathUtil.getNormalizedVolume(sound, entry, categoryVolume);
        float pitch = SoundMathUtil.getNormalizedPitch(sound, entry);
        float occlusion = 0.0f;
        if (player != null && sound.getAttenuationType() != ISound.AttenuationType.NONE) {
            occlusion = OcclusionCalculator.calculateOcclusion(player, sound);
        }

        io.starflow.module.audio.engine.SoundState lastState = playingSound.getSoundState();
        // Only update if there's a significant change to avoid unnecessary OpenAL calls
        if (lastState == null || !lastState.isCloseEnough(sound.getXPosF(), sound.getYPosF(), sound.getZPosF(), volume, pitch, occlusion)) {
            engine.updateSource(sound, volume, pitch, sound.getXPosF(), sound.getYPosF(), sound.getZPosF());
            if (lastState == null || Math.abs(lastState.occlusion - occlusion) > 0.05f) {
                engine.updateOcclusion(sound, occlusion);
            }
            playingSound.setSoundState(new io.starflow.module.audio.engine.SoundState(sound.getXPosF(), sound.getYPosF(), sound.getZPosF(), volume, pitch, occlusion));
        }
    }

    public void playSound(ISound sound) {
        SoundEventAccessorComposite accessor = this.handler.getSound(sound.getSoundLocation());
        SoundCategory category = (accessor == null) ? SoundCategory.MASTER : accessor.getSoundCategory();
        this.playSound(sound, category);
    }

    public void playSound(ISound sound, SoundCategory category) {
        this.playWithFadeIn(sound, category, 0);
    }

    public void playDelayedSound(ISound sound, SoundCategory category, int delayTicks) {
        delayedSoundScheduler.schedule(sound, category, delayTicks);
    }

    public void playWithFadeIn(ISound sound, SoundCategory category, int fadeInTicks) {
        if (sound == null || !engine.isRunning()) return;
        ResourceLocation soundLocation = sound.getSoundLocation();
        SoundEventAccessorComposite accessor = this.handler.getSound(soundLocation);
        if (accessor == null) {
            StarFlow.LOGGER.warn(LOG_MARKER, "无法播放未知的声音事件: {}", soundLocation);
            return;
        }
        SoundPoolEntry entry = accessor.cloneEntry();
        if (entry == SoundHandler.missing_sound) {
            StarFlow.LOGGER.warn(LOG_MARKER, "无法播放空的声音事件: {}", accessor.getSoundEventLocation());
            return;
        }
        ResourceLocation actualLocation = entry.getSoundPoolEntryLocation();
        boolean isStreaming = entry.isStreamingSound();
        if (sound instanceof ITickableSound) {
            tickableSounds.add((ITickableSound) sound);
        }
        
        float categoryVolume = getCategoryVolume(category);
        float finalVolume = SoundMathUtil.getNormalizedVolume(sound, entry, categoryVolume);
        float finalPitch = SoundMathUtil.getNormalizedPitch(sound, entry);
        if (finalVolume <= 0.0F) return;
        
        float maxDistance = 16.0F;

        // 世界状态（玩家、遮挡射线检测、坐标）只能在客户端线程读取；
        // 回调在音频线程执行，这里先把不可变快照准备好
        float occlusion = 0.0f;
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        if (player != null && sound.getAttenuationType() != ISound.AttenuationType.NONE) {
            occlusion = OcclusionCalculator.calculateOcclusion(player, sound);
        }
        final float initialOcclusion = occlusion;
        final float posX = sound.getXPosF();
        final float posY = sound.getYPosF();
        final float posZ = sound.getZPosF();

        // Use the new playAndFadeIn method from SoundEngine
        engine.playAndFadeIn(sound, actualLocation, isStreaming, finalVolume, finalPitch, maxDistance, fadeInTicks).thenAccept(audioSource -> {
            if (audioSource != null) {
                PlayingSound playingSound = new PlayingSound(sound, category, entry, (AudioSource) audioSource);
                playingSounds.put(sound, playingSound);
                if (initialOcclusion > 0) {
                    engine.updateOcclusion(sound, initialOcclusion);
                }
                // Initialize SoundState with the values captured on the client thread
                playingSound.setSoundState(new io.starflow.module.audio.engine.SoundState(posX, posY, posZ, finalVolume, finalPitch, initialOcclusion));
            }
        });
    }

    public boolean isSoundPlaying(ISound sound) {
        return this.engine.isSourceActive(sound);
    }

    public void stopSound(ISound sound) {
        if (sound != null) {
            if (sound instanceof ITickableSound) {
                tickableSounds.remove(sound);
            }
            playingSounds.remove(sound); // Remove from playingSounds map
            StarFlow.LOGGER.info(LOG_MARKER, "[SF-AUDIO-DIAG] stopSound {}", sound.getSoundLocation());
            this.engine.stopSingleSound(sound);
        }
    }

    public void stopAllSounds() {
        engine.stopAll();
        tickableSounds.clear();
        playingSounds.clear();
    }

    public void pauseAllSounds() {
        engine.pauseAll();
    }

    public void resumeAllSounds() {
        engine.resumeAll();
    }

    public void setSoundCategoryVolume(SoundCategory category, float volume) {
        volumeController.setCategoryVolume(category, volume);
    }

    public float getCategoryVolume(SoundCategory category) {
        return category != null && category != SoundCategory.MASTER ? this.options.getSoundLevel(category) : 1.0F;
    }

    public void setListener(EntityPlayer player, float partialTicks) {
        this.listenerController.setListener(player, partialTicks);
    }
}
