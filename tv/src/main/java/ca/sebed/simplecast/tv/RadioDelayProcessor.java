package ca.sebed.simplecast.tv;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import ca.sebed.simplecast.PcmDelayLine;
import java.nio.ByteBuffer;

@UnstableApi
final class RadioDelayProcessor extends BaseAudioProcessor {
    private volatile PcmDelayLine line;
    private volatile int delayMs;
    void setDelayMs(int value) { delayMs = PcmDelayLine.clamp(value); }
    int bufferedMs() { PcmDelayLine value = line; return value == null ? 0 : value.bufferedMs(); }
    @Override protected AudioFormat onConfigure(AudioFormat format) throws UnhandledAudioFormatException {
        if (format.encoding != C.ENCODING_PCM_16BIT || format.channelCount < 1 || format.channelCount > 2
            || format.sampleRate < 1 || format.sampleRate > 48_000) throw new UnhandledAudioFormatException(format);
        return format;
    }
    @Override protected void onFlush() { line = new PcmDelayLine(inputAudioFormat.sampleRate, inputAudioFormat.channelCount); }
    @Override protected void onReset() { line = null; }
    @Override public void queueInput(ByteBuffer input) {
        PcmDelayLine value = line;
        if (value == null) return;
        value.setDelayMs(delayMs);
        ByteBuffer output = replaceOutputBuffer(input.remaining()); value.process(input, output); output.flip();
    }
}
