package ca.sebed.simplecast;

import java.nio.ByteBuffer;

/** Bounded, in-memory PCM history. Input and output retain the same frame count and sample rate. */
public final class PcmDelayLine {
    public static final int MAX_DELAY_MS = 120_000;
    private final int sampleRate, frameBytes, capacityFrames;
    private final byte[] history;
    private volatile long writtenFrames;
    private volatile int delayMs;

    public PcmDelayLine(int sampleRate, int channels) {
        if (sampleRate < 1 || sampleRate > 48_000 || channels < 1 || channels > 2)
            throw new IllegalArgumentException("Format PCM radio non pris en charge");
        this.sampleRate = sampleRate; frameBytes = channels * 2;
        capacityFrames = sampleRate * 120 + 1; // Keep the oldest frame until after it is read.
        history = new byte[capacityFrames * frameBytes];
    }
    public static int clamp(int ms) { return Math.max(0, Math.min(MAX_DELAY_MS, ms)); }
    public void setDelayMs(int value) { delayMs = clamp(value); }
    public int bufferedMs() { return (int) Math.min(MAX_DELAY_MS, writtenFrames * 1000 / sampleRate); }
    public void clear() { writtenFrames = 0; }
    public void process(ByteBuffer input, ByteBuffer output) {
        if (input.remaining() % frameBytes != 0 || output.remaining() < input.remaining())
            throw new IllegalArgumentException("Trames PCM incomplètes");
        long frame = writtenFrames;
        long delayFrames = ((long) delayMs * sampleRate + 500) / 1000;
        while (input.hasRemaining()) {
            int write = (int) (frame % capacityFrames) * frameBytes;
            for (int channel = 0; channel < frameBytes; channel++) history[write + channel] = input.get();
            long past = frame - delayFrames;
            int read = past < 0 ? -1 : (int) (past % capacityFrames) * frameBytes;
            for (int channel = 0; channel < frameBytes; channel++) output.put(read < 0 ? 0 : history[read + channel]);
            frame++;
        }
        writtenFrames = frame;
    }
}
