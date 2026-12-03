package ca.sebed.simplecast;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;
import static org.junit.Assert.*;

public class PcmDelayLineTest {
    private short[] process(PcmDelayLine line, int start, int count) {
        ByteBuffer input = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < count; i++) input.putShort((short) ((start + i) % 30000));
        input.flip(); ByteBuffer output = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN);
        line.process(input, output); output.flip(); short[] values = new short[count];
        for (int i = 0; i < count; i++) values[i] = output.getShort(); return values;
    }
    @Test public void retainsHistoryAtZeroAndAdjustsWithoutResettingIt() {
        var line = new PcmDelayLine(1000, 1);
        assertEquals(100, process(line, 1, 100)[99]);
        line.setDelayMs(50); assertEquals(51, process(line, 101, 1)[0]);
        line.setDelayMs(0); assertEquals(102, process(line, 102, 1)[0]);
    }
    @Test public void waitsForEnoughHistoryAndSupportsThe42MillisecondStep() {
        var line = new PcmDelayLine(1000, 1); line.setDelayMs(42);
        short[] values = process(line, 1, 50);
        for (int i = 0; i < 42; i++) assertEquals(0, values[i]);
        assertEquals(1, values[42]); assertEquals(8, values[49]); assertEquals(50, line.bufferedMs());
    }
    @Test public void preservesTheOldestFrameAtTheFullTwoMinuteLimitAfterWrapping() {
        var line = new PcmDelayLine(1000, 1); line.setDelayMs(120000);
        process(line, 1, 120000);
        assertArrayEquals(new short[]{1, 2, 3}, process(line, 120001, 3));
        assertEquals(120000, line.bufferedMs());
        assertEquals((short) (120001 % 30000), processAfterAdvance(line));
    }
    private short processAfterAdvance(PcmDelayLine line) { line.setDelayMs(3); return process(line, 120004, 1)[0]; }
    @Test public void preservesStereoFramesAndClearsHistoryForANewStream() {
        var line = new PcmDelayLine(1000, 2); line.setDelayMs(1);
        ByteBuffer in = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        in.putShort((short) 10).putShort((short) 20).putShort((short) 30).putShort((short) 40).flip();
        ByteBuffer out = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN); line.process(in, out); out.flip();
        assertEquals(0, out.getInt()); assertEquals(10, out.getShort()); assertEquals(20, out.getShort());
        line.clear(); assertEquals(0, line.bufferedMs());
        in.clear(); in.putInt(123).flip(); out.clear(); line.process(in, out); out.flip(); assertEquals(0, out.getInt());
    }
    @Test public void boundsDelaysFormatsAndInputAlignment() {
        assertEquals(0, PcmDelayLine.clamp(-5000)); assertEquals(120000, PcmDelayLine.clamp(Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> new PcmDelayLine(192000, 8));
        var line = new PcmDelayLine(1000, 1);
        assertThrows(IllegalArgumentException.class, () -> line.process(ByteBuffer.allocate(3), ByteBuffer.allocate(3)));
    }
}
