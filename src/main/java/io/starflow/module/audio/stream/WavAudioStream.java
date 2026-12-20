package io.starflow.module.audio.stream;

import io.starflow.StarFlow;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.lwjgl.openal.AL10.*;

public class WavAudioStream implements IAudioStream {

    private final Path sourcePath;
    private final FileChannel fileChannel;
    private final int format;
    private final int sampleRate;
    private final long dataStartPosition;
    private final long dataSize;
    private final AtomicBoolean isClosed = new AtomicBoolean(false);

    public WavAudioStream(Path path) throws IOException {
        this.sourcePath = path;
        FileChannel channel = FileChannel.open(path, StandardOpenOption.READ);
        boolean success = false;
        int format;
        int sampleRate;
        long dataStart;
        long dataLength;
        try {
            // 使用 Little Endian 读取，因为 WAV 标准是 Little Endian
            ByteBuffer headerParser = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);

            // "RIFF" (ASCII) 小端整数 = 0x46464952
            readFully(channel, headerParser, 4);
            headerParser.flip();
            if (headerParser.getInt() != 0x46464952) throw new IOException("Invalid WAV: Not a RIFF file");

            channel.position(channel.position() + 4); // 跳过 RIFF 文件大小

            // "WAVE" (ASCII) 小端整数 = 0x45564157
            headerParser.clear().limit(4);
            readFully(channel, headerParser, 4);
            headerParser.flip();
            if (headerParser.getInt() != 0x45564157) throw new IOException("Invalid WAV: Not a WAVE file");

            long dataChunkStart = -1;
            long dataChunkSize = -1;
            int tempFormat = -1;
            int tempSampleRate = -1;

            while (channel.position() < channel.size()) {
                headerParser.clear().limit(8);
                int headerRead = channel.read(headerParser);
                if (headerRead < 8) break; // chunk 头被截断
                headerParser.flip();
                int chunkId = headerParser.getInt();
                int chunkSize = headerParser.getInt();
                long chunkSizeUnsigned = Integer.toUnsignedLong(chunkSize);

                long nextChunkPos = channel.position() + chunkSizeUnsigned;
                if (chunkSizeUnsigned % 2 != 0) {
                    nextChunkPos++; // RIFF 规定 chunk 按 2 字节对齐
                }

                // "fmt " (ASCII) 小端整数 = 0x20746d66
                if (chunkId == 0x20746d66) {
                    if (chunkSizeUnsigned < 16) {
                        throw new IOException("WAV fmt chunk too small: " + chunkSizeUnsigned);
                    }
                    ByteBuffer fmtChunk = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
                    int fmtRead = channel.read(fmtChunk);
                    if (fmtRead < 16) {
                        throw new IOException("Incomplete WAV fmt chunk");
                    }
                    fmtChunk.flip();

                    short audioFormat = fmtChunk.getShort();
                    if (audioFormat != 1) {
                        // 只支持未压缩 PCM；显式拒绝 IEEE float、extensible 等编码
                        throw new IOException("Unsupported WAV compression: " + audioFormat);
                    }

                    short channels = fmtChunk.getShort();
                    tempSampleRate = fmtChunk.getInt();
                    fmtChunk.getInt(); // byte rate
                    fmtChunk.getShort(); // block align
                    short bitsPerSample = fmtChunk.getShort();

                    if (channels != 1 && channels != 2) {
                        throw new IOException("Unsupported channel count: " + channels);
                    }
                    if (bitsPerSample != 8 && bitsPerSample != 16) {
                        // 24/32-bit 或其他位深不能按 16-bit 解码
                        throw new IOException("Unsupported WAV bit depth: " + bitsPerSample);
                    }
                    tempFormat = (channels == 1)
                            ? (bitsPerSample == 8 ? AL_FORMAT_MONO8 : AL_FORMAT_MONO16)
                            : (bitsPerSample == 8 ? AL_FORMAT_STEREO8 : AL_FORMAT_STEREO16);
                }
                // "data" (ASCII) 小端整数 = 0x61746164
                else if (chunkId == 0x61746164) {
                    dataChunkStart = channel.position();
                    dataChunkSize = chunkSizeUnsigned;
                }

                if (dataChunkStart != -1 && tempFormat != -1) {
                    break;
                }

                channel.position(nextChunkPos);
            }

            if (dataChunkStart == -1 || tempFormat == -1) {
                throw new IOException("Incomplete WAV file: missing fmt or data chunk.");
            }
            if (tempSampleRate <= 0) {
                throw new IOException("Invalid WAV sample rate: " + tempSampleRate);
            }
            if (dataChunkSize <= 0) {
                throw new IOException("Invalid WAV data chunk size: " + dataChunkSize);
            }

            format = tempFormat;
            sampleRate = tempSampleRate;
            dataStart = dataChunkStart;
            dataLength = dataChunkSize;
            channel.position(dataStart);
            success = true;
        } finally {
            if (!success) {
                // 构造失败必须释放通道，否则临时文件无法被后续 close() 删除
                try {
                    channel.close();
                } catch (Exception ignored) {
                }
            }
        }

        this.fileChannel = channel;
        this.format = format;
        this.sampleRate = sampleRate;
        this.dataStartPosition = dataStart;
        this.dataSize = dataLength;
    }

    /** 读取精确的 {@code bytes} 字节；文件被截断时抛出 IOException。 */
    private static void readFully(FileChannel channel, ByteBuffer buffer, int bytes) throws IOException {
        buffer.limit(bytes);
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer);
            if (read < 0) {
                throw new IOException("Truncated WAV file");
            }
        }
    }

    @Override
    public int read(ByteBuffer buffer) {
        if (isClosed.get()) return -1;
        try {
            long currentPosition = fileChannel.position();
            if (currentPosition >= dataStartPosition + dataSize) {
                return -1;
            }

            int toRead = buffer.remaining();
            long bytesLeftInData = (dataStartPosition + dataSize) - currentPosition;
            if (toRead > bytesLeftInData) {
                toRead = (int) bytesLeftInData;
            }

            if (toRead <= 0) return -1;

            int oldLimit = buffer.limit();
            buffer.limit(buffer.position() + toRead);
            int bytesRead = fileChannel.read(buffer);
            buffer.limit(oldLimit);

            if (bytesRead == -1) {
                close();
            }
            return bytesRead;

        } catch (IOException e) {
            StarFlow.LOGGER.error("Error reading from WAV stream: {}", sourcePath, e);
            return -1;
        }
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
    public boolean reset() {
        if (!isClosed.get()) {
            try {
                fileChannel.position(dataStartPosition);
                return true;
            } catch (IOException e) {
                StarFlow.LOGGER.error("Error resetting WAV stream: {}", sourcePath, e);
                return false;
            }
        }
        return false;
    }

    @Override
    public void close() {
        if (isClosed.compareAndSet(false, true)) {
            // 先关闭文件通道
            try {
                if (fileChannel != null && fileChannel.isOpen()) {
                    fileChannel.close();
                }
            } catch (Exception e) {
                StarFlow.LOGGER.warn("关闭WAV文件通道时出错: {}", sourcePath, e);
            }
            
            // File reads have completed before close, so deletion stays non-blocking.
            try {
                Files.deleteIfExists(sourcePath);
            } catch (Exception e) {
                try {
                    sourcePath.toFile().deleteOnExit();
                } catch (Exception ex) {
                    StarFlow.LOGGER.warn("标记WAV临时文件删除失败: {}", sourcePath, ex);
                }
            }
        }
    }
}
