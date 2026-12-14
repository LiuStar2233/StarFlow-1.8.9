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
        this.fileChannel = FileChannel.open(path, StandardOpenOption.READ);

        // 使用 Little Endian 读取，因为 WAV 标准是 Little Endian
        ByteBuffer headerParser = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);

        headerParser.limit(4);
        this.fileChannel.read(headerParser);
        headerParser.flip();
        
        // 修复：使用 Little Endian 整数常量检查 "RIFF"
        // "RIFF" (ASCII) = 0x52 0x49 0x46 0x46
        // Little Endian int = 0x46464952
        if (headerParser.getInt() != 0x46464952) throw new IOException("Invalid WAV: Not a RIFF file");

        this.fileChannel.position(this.fileChannel.position() + 4);

        headerParser.clear().limit(4);
        this.fileChannel.read(headerParser);
        headerParser.flip();
        
        // 修复：使用 Little Endian 整数常量检查 "WAVE"
        // "WAVE" (ASCII) = 0x57 0x41 0x56 0x45
        // Little Endian int = 0x45564157
        if (headerParser.getInt() != 0x45564157) throw new IOException("Invalid WAV: Not a WAVE file");

        long dataChunkStart = -1;
        long dataChunkSize = -1;
        int tempFormat = -1;
        int tempSampleRate = -1;

        while (this.fileChannel.position() < this.fileChannel.size()) {
            headerParser.clear().limit(8);
            if (this.fileChannel.read(headerParser) < 8) break;
            headerParser.flip();
            int chunkId = headerParser.getInt();
            int chunkSize = headerParser.getInt();
            long chunkSizeUnsigned = Integer.toUnsignedLong(chunkSize);

            long nextChunkPos = this.fileChannel.position() + chunkSizeUnsigned;
            if (chunkSizeUnsigned % 2 != 0) {
                nextChunkPos++;
            }

            // "fmt " (ASCII) = 0x66 0x6d 0x74 0x20
            // Little Endian int = 0x20746d66
            if (chunkId == 0x20746d66) {
                ByteBuffer fmtChunk = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
                this.fileChannel.read(fmtChunk);
                fmtChunk.flip();

                short audioFormat = fmtChunk.getShort();
                if (audioFormat != 1) throw new IOException("Unsupported WAV compression: " + audioFormat);

                short channels = fmtChunk.getShort();
                tempSampleRate = fmtChunk.getInt();
                fmtChunk.getInt();
                fmtChunk.getShort();
                short bitsPerSample = fmtChunk.getShort();

                if (channels == 1) {
                    tempFormat = (bitsPerSample == 8) ? AL_FORMAT_MONO8 : AL_FORMAT_MONO16;
                } else if (channels == 2) {
                    tempFormat = (bitsPerSample == 8) ? AL_FORMAT_STEREO8 : AL_FORMAT_STEREO16;
                } else {
                    throw new IOException("Unsupported channel count: " + channels);
                }
            } 
            // "data" (ASCII) = 0x64 0x61 0x74 0x61
            // Little Endian int = 0x61746164
            else if (chunkId == 0x61746164) {
                dataChunkStart = this.fileChannel.position();
                dataChunkSize = chunkSizeUnsigned;
            }

            if (dataChunkStart != -1 && tempFormat != -1) {
                break;
            }

            this.fileChannel.position(nextChunkPos);
        }

        if (dataChunkStart == -1 || tempFormat == -1) {
            throw new IOException("Incomplete WAV file: missing fmt or data chunk.");
        }

        this.format = tempFormat;
        this.sampleRate = tempSampleRate;
        this.dataStartPosition = dataChunkStart;
        this.dataSize = dataChunkSize;
        this.fileChannel.position(this.dataStartPosition);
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
