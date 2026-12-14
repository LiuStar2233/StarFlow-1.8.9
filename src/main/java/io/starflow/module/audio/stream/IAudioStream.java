package io.starflow.module.audio.stream;

import java.io.Closeable;
import java.nio.ByteBuffer;

public interface IAudioStream extends Closeable {
    int read(ByteBuffer buffer);
    int getFormat();
    int getSampleRate();
    boolean reset();
    @Override
    void close();
}