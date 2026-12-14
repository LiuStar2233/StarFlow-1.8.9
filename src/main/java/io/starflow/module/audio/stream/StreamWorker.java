package io.starflow.module.audio.stream;

import io.starflow.StarFlow;
import io.starflow.module.audio.engine.AudioSource;
import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.lwjgl.openal.AL10.*;

/** Decodes PCM on the IO executor and owns all OpenAL queue operations on the audio thread. */
public final class StreamWorker {
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final int BUFFER_COUNT = 4;

    private final AudioSource source;
    private final int sourceId;
    private final IAudioStream stream;
    private final boolean looping;
    private final ExecutorService ioExecutor;
    private final IntBuffer bufferIds = BufferUtils.createIntBuffer(BUFFER_COUNT);
    private final IntBuffer singleBuffer = BufferUtils.createIntBuffer(1);
    private final ArrayDeque<Integer> availableBuffers = new ArrayDeque<>(BUFFER_COUNT);
    private final ByteBuffer decodeBuffer = BufferUtils.createByteBuffer(BUFFER_SIZE);
    private final AtomicBoolean decodeRunning = new AtomicBoolean();

    private CompletableFuture<Chunk> decodeFuture;
    private volatile boolean active = true;
    private boolean started;
    private boolean eof;
    private boolean resourcesReleased;
    private boolean positionDirty;
    private float x, y, z;
    private float lastGain = -1.0F;
    private float lastPitch = -1.0F;

    public StreamWorker(AudioSource source, IAudioStream stream, boolean looping, ExecutorService ioExecutor) {
        this.source = source;
        this.sourceId = source.getId();
        this.stream = stream;
        this.looping = looping;
        this.ioExecutor = ioExecutor;

        alGenBuffers(bufferIds);
        if (alGetError() != AL_NO_ERROR) {
            active = false;
            StarFlow.LOGGER.error("Failed to generate OpenAL buffers for streaming");
            return;
        }
        for (int i = 0; i < BUFFER_COUNT; i++) {
            availableBuffers.addLast(bufferIds.get(i));
        }
    }

    public boolean start() {
        if (!active || ioExecutor == null || ioExecutor.isShutdown()) {
            stop();
            return false;
        }
        scheduleDecode();
        return true;
    }

    public AudioSource getSource() {
        return source;
    }

    public void setPosition(float x, float y, float z) {
        if (this.x != x || this.y != y || this.z != z) {
            this.x = x;
            this.y = y;
            this.z = z;
            positionDirty = true;
        }
    }

    public void setGain(float gain) {
        if (gain != lastGain) {
            source.setVolume(gain);
            lastGain = gain;
        }
    }

    public void setPitch(float pitch) {
        if (pitch != lastPitch) {
            source.setPitch(pitch);
            lastPitch = pitch;
        }
    }

    /** Called only by the thread that owns the current OpenAL context. */
    public boolean update() {
        if (!active) return false;
        if (positionDirty) {
            source.setPosition(x, y, z);
            positionDirty = false;
        }

        int processed = alGetSourcei(sourceId, AL_BUFFERS_PROCESSED);
        while (processed-- > 0) {
            singleBuffer.clear();
            alSourceUnqueueBuffers(sourceId, singleBuffer);
            availableBuffers.addLast(singleBuffer.get(0));
        }

        while (!availableBuffers.isEmpty() && decodeFuture != null && decodeFuture.isDone()) {
            Chunk chunk;
            try {
                chunk = decodeFuture.join();
            } catch (RuntimeException e) {
                StarFlow.LOGGER.error("Audio stream decoding failed", e);
                eof = true;
                decodeFuture = null;
                break;
            }
            decodeFuture = null;
            eof = chunk.eof;
            if (chunk.bytes == 0) {
                if (!eof) scheduleDecode();
                break;
            }

            int bufferId = availableBuffers.removeFirst();
            decodeBuffer.position(0).limit(chunk.bytes);
            alBufferData(bufferId, stream.getFormat(), decodeBuffer, stream.getSampleRate());
            singleBuffer.clear();
            singleBuffer.put(bufferId);
            singleBuffer.flip();
            alSourceQueueBuffers(sourceId, singleBuffer);
            if (!eof) scheduleDecode();
        }

        int queued = alGetSourcei(sourceId, AL_BUFFERS_QUEUED);
        if (!started && (queued >= 2 || eof || queued == BUFFER_COUNT)) {
            if (queued > 0) {
                source.play();
                started = true;
            }
        } else if (started && !source.isPlaying() && !source.isPaused() && queued > 0) {
            // Restart after an underrun; decoded buffers remain queued and are not discarded.
            source.play();
        }

        if (eof && queued == 0 && decodeFuture == null) {
            return false;
        }
        return true;
    }

    private void scheduleDecode() {
        if (!active || eof || decodeFuture != null) return;
        decodeBuffer.clear();
        try {
            decodeFuture = CompletableFuture.supplyAsync(() -> {
                decodeRunning.set(true);
                int total = 0;
                boolean reachedEof = false;
                boolean resetAfterEof = false;
                try {
                    while (decodeBuffer.hasRemaining() && active) {
                        int read = stream.read(decodeBuffer);
                        if (read < 0) {
                            if (looping && !resetAfterEof && stream.reset()) {
                                resetAfterEof = true;
                                continue;
                            }
                            reachedEof = true;
                            break;
                        }
                        if (read == 0) break;
                        total += read;
                        resetAfterEof = false;
                    }
                } catch (Throwable t) {
                    throw new IllegalStateException(t);
                } finally {
                    decodeRunning.set(false);
                    if (!active) closeStream();
                }
                decodeBuffer.flip();
                return new Chunk(total, reachedEof);
            }, ioExecutor);
        } catch (RuntimeException e) {
            eof = true;
            StarFlow.LOGGER.error("Could not schedule audio stream decoding", e);
        }
    }

    public void stop() {
        if (resourcesReleased) return;
        resourcesReleased = true;
        active = false;

        if (alIsSource(sourceId)) {
            source.stop();
            int queued = alGetSourcei(sourceId, AL_BUFFERS_QUEUED);
            if (queued > 0) {
                IntBuffer queuedIds = BufferUtils.createIntBuffer(queued);
                alSourceUnqueueBuffers(sourceId, queuedIds);
            }
            source.bindBuffer(0);
        }

        for (int i = 0; i < bufferIds.capacity(); i++) {
            int bufferId = bufferIds.get(i);
            if (bufferId != 0 && alIsBuffer(bufferId)) alDeleteBuffers(bufferId);
        }
        availableBuffers.clear();

        // Do not wait on the audio thread. A pending read closes its stream when it exits.
        if (decodeFuture == null || decodeFuture.isDone() || !decodeRunning.get()) closeStream();
    }

    private void closeStream() {
        try {
            stream.close();
        } catch (Exception e) {
            StarFlow.LOGGER.warn("Failed to close audio stream", e);
        }
    }

    private static final class Chunk {
        private final int bytes;
        private final boolean eof;

        private Chunk(int bytes, boolean eof) {
            this.bytes = bytes;
            this.eof = eof;
        }
    }
}
