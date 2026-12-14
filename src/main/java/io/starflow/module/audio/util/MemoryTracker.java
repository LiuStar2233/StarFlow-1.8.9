package io.starflow.module.audio.util;

import io.starflow.StarFlow;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 音频系统内存追踪器
 * 用于监控内存使用情况,预防堆栈溢出和内存泄漏
 */
public final class MemoryTracker {
    private static final MemoryMXBean memoryBean = ManagementFactory.getMemoryMXBean();
    private static final double WARNING_USAGE_RATIO = 0.75;
    private static final double CRITICAL_USAGE_RATIO = 0.90;
    private static final ConcurrentHashMap<String, AtomicLong> allocationCounters = new ConcurrentHashMap<>();

    /**
     * 检查堆内存使用情况
     * @return true 如果内存使用正常,false 如果接近临界值
     */
    public static boolean checkMemoryUsage() {
        long used = getCurrentHeapUsage();
        long max = getMaxHeapSize();

        double usageRatio = max > 0 ? (double) used / max : 0.0;
        if (usageRatio >= CRITICAL_USAGE_RATIO) {
            StarFlow.LOGGER.warn("音频系统内存使用接近临界值: {} MB / {} MB",
                    used / (1024 * 1024), max / (1024 * 1024));
            return false;
        } else if (usageRatio >= WARNING_USAGE_RATIO) {
            StarFlow.LOGGER.info("音频系统内存使用偏高: {} MB / {} MB",
                    used / (1024 * 1024), max / (1024 * 1024));
        }

        return true;
    }

    /**
     * 记录内存分配
     * @param category 分配类别
     * @param bytes 字节数
     */
    public static void recordAllocation(String category, long bytes) {
        allocationCounters.computeIfAbsent(category, k -> new AtomicLong(0))
                          .addAndGet(bytes);
    }

    /**
     * 记录内存释放
     * @param category 分配类别
     * @param bytes 字节数
     */
    public static void recordDeallocation(String category, long bytes) {
        AtomicLong counter = allocationCounters.get(category);
        if (counter != null) {
            counter.addAndGet(-bytes);
        }
    }

    /**
     * 获取当前堆内存使用量(字节)
     */
    public static long getCurrentHeapUsage() {
        return memoryBean.getHeapMemoryUsage().getUsed();
    }

    /**
     * 获取堆内存最大容量(字节)
     */
    public static long getMaxHeapSize() {
        return memoryBean.getHeapMemoryUsage().getMax();
    }

    /**
     * 记录调试信息
     */
    public static void logDebugInfo() {
        long used = getCurrentHeapUsage();
        long max = getMaxHeapSize();
        double usagePercent = max > 0 ? (used * 100.0) / max : 0.0;
        
        StarFlow.LOGGER.info("音频系统内存状态 - 已用: {} MB, 最大: {} MB, 使用率: {}%",
                used / (1024 * 1024),
                max / (1024 * 1024),
                usagePercent);

        allocationCounters.forEach((category, count) -> {
            if (count.get() > 0) {
                StarFlow.LOGGER.info("  {} 分配: {} bytes", category, count.get());
            }
        });
    }
}
