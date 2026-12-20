package io.starflow.module.audio.stream;

import io.starflow.StarFlow;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.lwjgl.openal.AL10.AL_FORMAT_MONO16;
import static org.lwjgl.openal.AL10.AL_FORMAT_STEREO16;

public class OggAudioStream implements IAudioStream {
    private final long handle;
    private final int channels;
    private final int sampleRate;
    private final int format;
    private final Path sourcePath;
    private final AtomicBoolean isClosed = new AtomicBoolean(false);

    public OggAudioStream(Path path) throws IOException {
        this.sourcePath = path;
        boolean success = false;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer error = stack.mallocInt(1);
            this.handle = STBVorbis.stb_vorbis_open_filename(path.toAbsolutePath().toString(), error, null);

            if (handle == 0) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    path.toFile().deleteOnExit();
                }
                throw new IOException("STB failed to open OGG from file: " + path + ", error: " + error.get(0));
            }

            try {
                STBVorbisInfo info = STBVorbisInfo.malloc(stack);
                STBVorbis.stb_vorbis_get_info(handle, info);
                this.channels = info.channels();
                this.sampleRate = info.sample_rate();
                if (this.channels != 1 && this.channels != 2) {
                    // 多声道音频不能错误地按双声道解码播放
                    throw new IOException("Unsupported OGG channel count: " + this.channels);
                }
                if (this.sampleRate <= 0) {
                    throw new IOException("Invalid OGG sample rate: " + this.sampleRate);
                }
                this.format = (channels == 1) ? AL_FORMAT_MONO16 : AL_FORMAT_STEREO16;
                success = true;
            } finally {
                if (!success) {
                    // 校验失败必须释放已打开的原生句柄和临时文件
                    STBVorbis.stb_vorbis_close(handle);
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }

    @Override
    public int read(ByteBuffer buffer) {
        if (isClosed.get() || handle == 0) return -1;

        ShortBuffer shortBuffer = buffer.asShortBuffer();
        int samplesRead = STBVorbis.stb_vorbis_get_samples_short_interleaved(handle, channels, shortBuffer);

        if (samplesRead <= 0) return -1;

        int bytesRead = samplesRead * channels * 2;
        buffer.position(buffer.position() + bytesRead);
        return bytesRead;
    }

    @Override
    public boolean reset() {
        // close 后 handle 已释放，不得再触碰原生句柄
        if (!isClosed.get() && handle != 0) {
            STBVorbis.stb_vorbis_seek_start(handle);
            return true;
        }
        return false;
    }

    @Override
    public int getFormat() {
        return format;
    }

    @Override
    public int getSampleRate() {
        return sampleRate;
    }

    @Override
    public void close() {
        if (isClosed.compareAndSet(false, true)) {
            // 先关闭STB Vorbis句柄
            if (handle != 0) {
                try {
                    STBVorbis.stb_vorbis_close(handle);
                } catch (Throwable t) {
                    StarFlow.LOGGER.warn("关闭STB Vorbis句柄时出错", t);
                }
            }
            
            // Decoder reads have completed before close, so file deletion stays non-blocking.
            try {
                java.nio.file.Files.deleteIfExists(sourcePath);
            } catch (Exception e) {
                try {
                    sourcePath.toFile().deleteOnExit();
                } catch (Exception ex) {
                    StarFlow.LOGGER.warn("标记临时文件删除失败: {}", sourcePath, ex);
                }
            }
        }
    }
}
