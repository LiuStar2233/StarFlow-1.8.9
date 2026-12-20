package io.starflow.module.audio.engine;

import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.util.ResourceLocation;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * 音频引擎接口
 * 定义音频系统的核心功能
 */
public interface IAudioEngine {
    
    /**
     * 启动音频引擎
     */
    void start();
    
    /**
     * 关闭音频引擎
     */
    void shutdown();
    
    /**
     * 播放音频
     */
    CompletableFuture<?> play(ISound sound, ResourceLocation location, boolean isStreaming, 
                           float volume, float pitch, float maxDistance);
    
    /**
     * 带淡入效果播放音频
     */
    CompletableFuture<?> playAndFadeIn(ISound sound, ResourceLocation location, boolean isStreaming,
                                     float targetVolume, float pitch, float maxDistance, int fadeInTicks);
    
    /**
     * 更新监听器位置和方向
     */
    void updateListener(float x, float y, float z, float[] orientation);
    
    /**
     * 更新音源属性
     */
    void updateSource(ISound sound, float volume, float pitch, float x, float y, float z);

    void updateSourceVolume(ISound sound, float volume);
    
    /**
     * 更新遮挡效果
     */
    void updateOcclusion(ISound sound, float occlusion);
    
    /**
     * 停止单个音源
     */
    void stopSingleSound(ISound sound);
    
    /**
     * 检查音源是否活跃
     */
    boolean isSourceActive(ISound sound);
    
    /**
     * 停止所有声音
     */
    void stopAll();
    
    /**
     * 暂停所有声音
     */
    void pauseAll();
    
    /**
     * 恢复所有声音
     */
    void resumeAll();
    
    /**
     * 设置主音量
     */
    void setMasterVolume(float volume);
    
    /**
     * 音频 IO 线程池，用于提交与音频加载相关的后台任务（如预加载）
     */
    Executor getIoExecutor();

    /**
     * 检查引擎是否运行
     */
    boolean isRunning();
}
