package io.starflow.module.audio.resource;

import io.starflow.StarFlow;
import io.starflow.module.audio.stream.IAudioStream;
import io.starflow.module.audio.stream.OggAudioStream;
import io.starflow.module.audio.stream.WavAudioStream;
import static io.starflow.module.audio.util.MemoryTracker.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicInteger;

import static org.lwjgl.openal.AL10.*;

public class SoundLoader {

    // 统一的资源加载方法
    private static InputStream getInputStream(ResourceLocation physicalLocation, IResourceManager resourceManager) throws java.io.IOException {
        IResourceManager manager = resourceManager != null ? resourceManager : Minecraft.getMinecraft().getResourceManager();
        try {
            return manager.getResource(physicalLocation).getInputStream();
        } catch (java.io.FileNotFoundException e) {
            // 兼容不规范的路径 (例如，路径中包含了 "sounds/")
            if (physicalLocation.getResourcePath().startsWith("sounds/")) {
                try {
                    ResourceLocation fallbackLoc = new ResourceLocation(physicalLocation.getResourceDomain(), physicalLocation.getResourcePath().substring(7));
                    return manager.getResource(fallbackLoc).getInputStream();
                } catch (java.io.FileNotFoundException ex2) {
                    throw e; // 抛出原始异常
                }
            }
            throw e;
        }
    }

    public static AudioData loadAndDecode(ResourceLocation location, IResourceManager resourceManager) {
        String domain = location.getResourceDomain();
        String origPath = location.getResourcePath();
        String physicalPath = origPath;

        if (!origPath.endsWith(".ogg") && !origPath.endsWith(".wav")) {
            if (!origPath.startsWith("sounds/")) {
                physicalPath = "sounds/" + origPath.replace('.', '/') + ".ogg";
            } else {
                physicalPath = origPath.replace('.', '/') + ".ogg";
            }
        }
        ResourceLocation physicalLocation = new ResourceLocation(domain, physicalPath);
        ByteBuffer encodedBuffer = null;
        InputStream is = null;
        try {
            // 方案：直接通过流读取到堆外内存,避免 IOUtils.toByteArray 产生的大对象堆内存分配
            IResourceManager manager = resourceManager != null ? resourceManager : Minecraft.getMinecraft().getResourceManager();
            is = getInputStream(physicalLocation, manager);
            int estimateSize = is.available();

            // 修复：更严格的内存分配限制,防止内存访问违规
            int maxAllocation = 8 * 1024 * 1024; // 降低到8MB限制
            int initialSize = Math.min(Math.max(estimateSize, 32 * 1024), maxAllocation);
            encodedBuffer = MemoryUtil.memAlloc(initialSize);

            byte[] transferStack = new byte[8192]; // 栈分配,减轻 GC 压力
            int read;
            int totalRead = 0;
            while ((read = is.read(transferStack)) != -1) {
                totalRead += read;

                // 修复：防止缓冲区无限增长和内存越界
                if (totalRead > maxAllocation) {
                    StarFlow.LOGGER.error("音频文件过大,超过限制: {} > {} bytes", totalRead, maxAllocation);
                    return null;
                }
                
                if (encodedBuffer.remaining() < read) {
                    int newSize = Math.min(encodedBuffer.capacity() * 2, maxAllocation);
                    if (newSize <= encodedBuffer.capacity()) {
                        StarFlow.LOGGER.error("音频文件过大,无法分配更多内存");
                        return null;
                    }
                    // 添加安全检查
                    if (newSize <= 0 || newSize > maxAllocation) {
                        StarFlow.LOGGER.error("内存重新分配大小无效: {}", newSize);
                        return null;
                    }
                    ByteBuffer newBuffer = MemoryUtil.memRealloc(encodedBuffer, newSize);
                    if (newBuffer == null) {
                        StarFlow.LOGGER.error("内存重新分配失败");
                        return null;
                    }
                    encodedBuffer = newBuffer;
                }
                encodedBuffer.put(transferStack, 0, read);
            }
            encodedBuffer.flip();

            if (physicalPath.endsWith(".ogg")) {
                AudioData data = decodeOgg(encodedBuffer, physicalLocation);
                if (data != null) {
                    recordAllocation("OGG_Audio", data.pcmData.capacity());
                }
                return data;
            }
            if (physicalPath.endsWith(".wav")) {
                AudioData data = decodeWav(encodedBuffer, physicalLocation);
                if (data != null) {
                    recordAllocation("WAV_Audio", data.pcmData.capacity());
                }
                return data;
            }
            return null;
        } catch (Exception e) {
            StarFlow.LOGGER.error("音频解码堆损坏预防性拦截: {}", physicalLocation, e);
            return null;
        } finally {
            if (encodedBuffer != null) {
                safeMemFree(encodedBuffer);
            }
            if (is != null) {
                try {
                    is.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /**
     * 创建流式音频流 (支持 OGG 和 WAV)
     * 使用临时文件作为中转，避免将整个文件加载到内存
     */
    public static IAudioStream createStream(ResourceLocation location, IResourceManager resourceManager) {
        Path tempFile = null;
        String path = location.getResourcePath();
        if (!path.endsWith(".ogg") && !path.endsWith(".wav")) {
            path = path.startsWith("sounds/") ? path.replace('.', '/') + ".ogg" : "sounds/" + path.replace('.', '/') + ".ogg";
        }
        ResourceLocation physicalLocation = new ResourceLocation(location.getResourceDomain(), path);
        try (InputStream is = getInputStream(physicalLocation, resourceManager)) {
            if (is == null) return null;

            // 使用 BufferedInputStream 以支持 mark/reset
            BufferedInputStream bis = new BufferedInputStream(is);
            bis.mark(4); // 标记当前位置，以便读取头信息后重置

            // 1. 读取前4个字节以判断格式
            byte[] header = new byte[4];
            int read = bis.read(header);
            bis.reset(); // 重置流到开头

            if (read < 4) {
                return null; // 文件太小
            }

            // 简单判断是否为 WAV (RIFF header)
            boolean isWav = header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F';
            String suffix = isWav ? ".wav" : ".ogg";

            // 2. 创建一个绝对干净的临时文件
            tempFile = Files.createTempFile("sf_audio_", suffix);
            
            // 设置临时文件属性，确保及时清理
            try {
                Files.setAttribute(tempFile, "dos:hidden", true);
            } catch (Exception ignored) {
            }

            // 3. 流式写入临时文件 (使用更安全的方式)
            try (java.io.OutputStream os = Files.newOutputStream(tempFile)) {
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = bis.read(buffer)) != -1) {
                    os.write(buffer, 0, bytesRead);
                }
            }

            // 4. 根据格式创建流
            if (isWav) {
                return new WavAudioStream(tempFile);
            } else {
                return new OggAudioStream(tempFile);
            }
        } catch (Exception e) {
            StarFlow.LOGGER.error("创建音频流失败: {}", location, e);
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (Exception ignored) {}
            }
            return null;
        }
    }

    private static AudioData decodeOgg(ByteBuffer encodedBuffer, ResourceLocation location) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer channels = stack.mallocInt(1);
            IntBuffer sampleRate = stack.mallocInt(1);
            
            ShortBuffer pcm = STBVorbis.stb_vorbis_decode_memory(encodedBuffer, channels, sampleRate);
            if (pcm == null) {
                StarFlow.LOGGER.error("OGG 解码失败: {}", location);
                return null;
            }
            
            return convertToAudioData(pcm, channels.get(0), sampleRate.get(0));
        } catch (Exception e) {
            StarFlow.LOGGER.error("OGG 解码异常: {}", location, e);
            return null;
        }
    }

    private static AudioData decodeWav(ByteBuffer encodedBuffer, ResourceLocation location) {
        // WAV 是小端格式；显式指定 LITTLE_ENDIAN，不依赖运行平台的本地字节序假设
        encodedBuffer.order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int format = -1;
        int sampleRate = 0;
        int dataPosition = -1;
        int dataLength = 0;

        try {
            if (encodedBuffer.remaining() < 12) {
                StarFlow.LOGGER.error("WAV 文件过小，RIFF 头不完整: {}", location);
                return null;
            }
            if (encodedBuffer.getInt() != 0x46464952) { // "RIFF" (小端)
                StarFlow.LOGGER.error("不是有效的 WAV 文件: {}", location);
                return null;
            }
            encodedBuffer.getInt(); // RIFF 文件大小（跳过）
            if (encodedBuffer.getInt() != 0x45564157) { // "WAVE" (小端)
                StarFlow.LOGGER.error("不是有效的 WAV 文件: {}", location);
                return null;
            }

            // 逐个扫描 chunk；data 可能出现在 fmt 之前，因此记录 data 位置后继续扫描
            while (encodedBuffer.remaining() >= 8) {
                int chunkId = encodedBuffer.getInt();
                int chunkSize = encodedBuffer.getInt();
                if (chunkSize < 0) {
                    StarFlow.LOGGER.error("WAV chunk 大小无效: {}", location);
                    return null;
                }
                // 损坏或截断文件的 chunkSize 可能超出实际数据范围，限制在缓冲区内避免越界读取
                int size = Math.min(chunkSize, encodedBuffer.remaining());

                if (chunkId == 0x20746D66) { // "fmt "
                    if (size < 16) {
                        StarFlow.LOGGER.error("WAV fmt 块不完整: {}", location);
                        return null;
                    }
                    short audioFormat = encodedBuffer.getShort();
                    short channels = encodedBuffer.getShort();
                    sampleRate = encodedBuffer.getInt();
                    encodedBuffer.getInt(); // byte rate
                    encodedBuffer.getShort(); // block align
                    short bitsPerSample = encodedBuffer.getShort();

                    if (audioFormat != 1) {
                        StarFlow.LOGGER.error("不支持的 WAV 压缩格式: {}", audioFormat);
                        return null;
                    }
                    if (channels != 1 && channels != 2) {
                        StarFlow.LOGGER.error("不支持的 WAV 声道数: {}", channels);
                        return null;
                    }
                    if (bitsPerSample != 8 && bitsPerSample != 16) {
                        StarFlow.LOGGER.error("不支持的 WAV 位深度: {}", bitsPerSample);
                        return null;
                    }
                    format = (channels == 1)
                            ? (bitsPerSample == 8 ? AL_FORMAT_MONO8 : AL_FORMAT_MONO16)
                            : (bitsPerSample == 8 ? AL_FORMAT_STEREO8 : AL_FORMAT_STEREO16);

                    // chunkSize > 16 时跳过扩展字段（如 cbSize）
                    encodedBuffer.position(encodedBuffer.position() + (size - 16));
                } else if (chunkId == 0x61746164) { // "data"
                    dataPosition = encodedBuffer.position();
                    dataLength = size;
                    encodedBuffer.position(encodedBuffer.position() + size);
                } else {
                    // 跳过未知 chunk（LIST、fact 等）
                    encodedBuffer.position(encodedBuffer.position() + size);
                }

                // RIFF 规定 chunk 按 2 字节对齐，奇数长度后有一个填充字节
                if ((chunkSize & 1) != 0 && encodedBuffer.remaining() > 0) {
                    encodedBuffer.get();
                }
            }

            if (dataPosition < 0) {
                StarFlow.LOGGER.error("WAV 文件缺少 data 块: {}", location);
                return null;
            }
            if (format == -1) {
                StarFlow.LOGGER.error("WAV 文件缺少 fmt 块: {}", location);
                return null;
            }
            if (dataLength <= 0) {
                StarFlow.LOGGER.error("WAV data 块为空: {}", location);
                return null;
            }

            ByteBuffer pcmData = MemoryUtil.memAlloc(dataLength);
            encodedBuffer.position(dataPosition).limit(dataPosition + dataLength);
            pcmData.put(encodedBuffer);
            pcmData.flip();
            return new AudioData(pcmData, format, sampleRate);
        } catch (Exception e) {
            StarFlow.LOGGER.error("WAV 解码失败: {}", location, e);
            return null;
        }
    }

    /**
     * 安全的内存释放方法
     */
    private static void safeMemFree(ByteBuffer buffer) {
        if (buffer != null) {
            try {
                MemoryUtil.memFree(buffer);
            } catch (Throwable t) {
                StarFlow.LOGGER.warn("安全释放内存缓冲区失败", t);
            }
        }
    }
    
    /**
     * 内部工具：将解码后的 ShortBuffer 统一转为我们管理的 AudioData
     */
    private static AudioData convertToAudioData(ShortBuffer pcm, int channels, int sampleRate) {
        if (pcm == null) {
            return null;
        }

        // STB owns the allocation; wrap the same memory instead of copying multi-MB PCM data.
        long pcmAddress = MemoryUtil.memAddress(pcm);
        ByteBuffer pcmBuffer = null;
        boolean transferred = false;
        try {
            if (!pcm.hasRemaining()) {
                return null;
            }

            int byteSize = Math.multiplyExact(pcm.remaining(), 2);
            if (byteSize <= 0 || byteSize > 32 * 1024 * 1024) {
                StarFlow.LOGGER.error("PCM数据大小无效: {} bytes", byteSize);
                return null;
            }

            int format = (channels == 1) ? AL_FORMAT_MONO16 : AL_FORMAT_STEREO16;
            pcmBuffer = MemoryUtil.memByteBuffer(pcmAddress, byteSize);

            AudioData data = new AudioData(pcmBuffer, format, sampleRate);
            transferred = true;
            recordAllocation("DecodedAudio", byteSize);
            return data;
        } catch (RuntimeException e) {
            StarFlow.LOGGER.error("PCM 数据封装失败", e);
            return null;
        } finally {
            if (!transferred) {
                MemoryUtil.nmemFree(pcmAddress);
            }
        }
    }

    public static class AudioData {
        public final ByteBuffer pcmData;
        public final int format;
        public final int sampleRate;
        private boolean isFreed = false;
        private final AtomicInteger refCount = new AtomicInteger(1);

        public AudioData(ByteBuffer pcmData, int format, int sampleRate) {
            this.pcmData = pcmData;
            this.format = format;
            this.sampleRate = sampleRate;
        }

        public void retain() {
            refCount.incrementAndGet();
        }

        public void release() {
            if (refCount.decrementAndGet() <= 0) {
                free();
            }
        }

        private synchronized void free() {
            if (!isFreed && pcmData != null) {
                MemoryUtil.memFree(pcmData);
                isFreed = true;
            }
        }
    }
}
