package ca.sebed.simplecast.tv;

import android.content.Context;
import android.os.SystemClock;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import fi.iki.elonen.NanoHTTPD;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.lang.reflect.Field;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class RadioPlaybackTest {
    @Rule public ActivityTestRule<TvActivity> activity = new ActivityTestRule<>(TvActivity.class);
    private NanoHTTPD fixture;
    private android.content.SharedPreferences prefs;
    private Map<String, ?> before;
    private String credential, base;
    private ControlServer receiver() throws Exception { Field f = TvActivity.class.getDeclaredField("server"); f.setAccessible(true); return (ControlServer) f.get(activity.getActivity()); }
    private ExoPlayer video() throws Exception { Field f = TvActivity.class.getDeclaredField("player"); f.setAccessible(true); return (ExoPlayer) f.get(activity.getActivity()); }
    @Before public void setup() throws Exception {
        prefs = activity.getActivity().getSharedPreferences("simplecast-receiver", Context.MODE_PRIVATE); before = new java.util.HashMap<>(prefs.getAll());
        base = "http://127.0.0.1:" + receiver().getListeningPort();
        credential = request("pair", new JSONObject().put("pin", receiver().pin()), null, 200).getString("token");
        byte[] movie;
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("control.ts"); var out = new ByteArrayOutputStream()) { copy(in, out); movie = out.toByteArray(); }
        byte[] wav = wav();
        fixture = new NanoHTTPD("127.0.0.1", 0) {
            @Override public Response serve(IHTTPSession session) {
                byte[] data; String type;
                if (session.getUri().equals("/video.ts")) { data = movie; type = "video/mp2t"; }
                else if (session.getUri().equals("/radio.wav")) { data = wav; type = "audio/wav"; }
                else return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "Denied");
                return newFixedLengthResponse(Response.Status.OK, type, new ByteArrayInputStream(data), data.length);
            }
        }; fixture.start(5000, true);
    }
    @After public void cleanup() {
        if (fixture != null) fixture.stop();
        if (prefs != null && before != null) {
            var edit = prefs.edit().clear(); before.forEach((k, v) -> { if (v instanceof String) edit.putString(k, (String) v); else if (v instanceof Integer) edit.putInt(k, (Integer) v); }); assertTrue(edit.commit());
        }
    }
    @Test public void delaysRadioIndependentlyAndRecoversToOriginalWithoutInterruptingVideo() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> { try { video().setRepeatMode(Player.REPEAT_MODE_ONE); } catch (Exception e) { throw new AssertionError(e); } });
        String videoUrl = source("/video.ts");
        request("load", new JSONObject().put("url", videoUrl).put("mime", "video/mp2t"), credential, 200); awaitVideo();
        request("audio", new JSONObject().put("mode", "radio").put("name", "Fixture radio").put("url", source("/radio.wav")).put("delayMs", 500), credential, 200);
        awaitAudio("playing", 500); awaitBuffered(600);
        request("audio-delay", new JSONObject().put("delayMs", 120000), credential, 200); awaitAudio("playing", 120000);
        request("audio-delay", new JSONObject().put("delayMs", 42), credential, 200); awaitAudio("playing", 42);
        request("pause", new JSONObject(), credential, 200); awaitAudio("paused", 42);
        request("play", new JSONObject(), credential, 200); awaitAudio("playing", 42);
        instrumentation.runOnMainSync(() -> { try {
            assertTrue(video().getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO));
            assertEquals(videoUrl, video().getCurrentMediaItem().localConfiguration.uri.toString());
        } catch (Exception e) { throw new AssertionError(e); } });
        request("audio", new JSONObject().put("mode", "original"), credential, 200); awaitAudio("original", 42);
        instrumentation.runOnMainSync(() -> { try { assertFalse(video().getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)); } catch (Exception e) { throw new AssertionError(e); } });
        int retained = receiver().audio.optInt("bufferedMs");
        request("audio", new JSONObject().put("mode", "radio").put("name", "Fixture radio").put("url", source("/radio.wav")).put("delayMs", 1000), credential, 200);
        awaitAudio("playing", 1000); assertTrue("Original sound must keep radio history ready", receiver().audio.optInt("bufferedMs") >= retained);
        request("audio", new JSONObject().put("mode", "radio").put("url", source("/denied.wav")), credential, 200);
        long until = SystemClock.uptimeMillis() + 20000;
        while (receiver().audio.optString("error").isEmpty()) { assertTrue("Expected a recoverable radio failure", SystemClock.uptimeMillis() < until); SystemClock.sleep(100); }
        assertEquals("original", receiver().audio.optString("state")); assertFalse(receiver().state.equals("error")); awaitVideo();
        request("status", new JSONObject(), credential, 200);
    }
    @Test public void validatesRadioSourcesAndDelayBoundsWithoutChangingVideoState() throws Exception {
        request("audio-delay", new JSONObject().put("delayMs", -1), credential, 400);
        request("audio-delay", new JSONObject().put("delayMs", 120001), credential, 400);
        request("audio", new JSONObject().put("mode", "radio").put("url", "file:///private"), credential, 400);
        request("audio", new JSONObject().put("mode", "unknown"), credential, 400);
        assertEquals("idle", receiver().state); assertEquals("original", receiver().audio.optString("state"));
    }
    private void awaitVideo() throws Exception { long until = SystemClock.uptimeMillis() + 20000; while (!receiver().state.equals("playing")) { assertFalse(receiver().error, receiver().state.equals("error")); assertTrue("Video starts", SystemClock.uptimeMillis() < until); SystemClock.sleep(100); } }
    private void awaitAudio(String state, int delay) throws Exception { long until = SystemClock.uptimeMillis() + 20000; while (!receiver().audio.optString("state").equals(state) || receiver().audio.optInt("delayMs") != delay) { assertTrue("Audio state: " + receiver().audio, SystemClock.uptimeMillis() < until); SystemClock.sleep(100); } }
    private void awaitBuffered(int delay) throws Exception { long until = SystemClock.uptimeMillis() + 10000; while (receiver().audio.optInt("bufferedMs") < delay) { assertTrue("Radio history fills", SystemClock.uptimeMillis() < until); SystemClock.sleep(100); } }
    private String source(String path) { return "http://127.0.0.1:" + fixture.getListeningPort() + path; }
    private JSONObject request(String command, JSONObject body, String token, int code) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/" + command).openConnection(); c.setRequestMethod("POST"); c.setDoOutput(true); c.setConnectTimeout(5000); c.setReadTimeout(5000);
        if (token != null) c.setRequestProperty("X-SimpleCast-Token", token);
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8); c.setFixedLengthStreamingMode(bytes.length);
        try { try (var out = c.getOutputStream()) { out.write(bytes); } assertEquals(code, c.getResponseCode()); try (var in = code == 200 ? c.getInputStream() : c.getErrorStream(); var out = new ByteArrayOutputStream()) { copy(in, out); return new JSONObject(out.toString("UTF-8")); } } finally { c.disconnect(); }
    }
    private byte[] wav() throws Exception {
        int rate = 8000, length = rate * 30 * 2; var out = new ByteArrayOutputStream();
        out.write("RIFF".getBytes(StandardCharsets.US_ASCII)); little(out, length + 36, 4); out.write("WAVEfmt ".getBytes(StandardCharsets.US_ASCII));
        little(out, 16, 4); little(out, 1, 2); little(out, 1, 2); little(out, rate, 4); little(out, rate * 2, 4); little(out, 2, 2); little(out, 16, 2);
        out.write("data".getBytes(StandardCharsets.US_ASCII)); little(out, length, 4);
        for (int i = 0; i < length / 2; i++) little(out, (int) (Math.sin(i * Math.PI / 10) * 100), 2);
        return out.toByteArray();
    }
    private void copy(InputStream in, OutputStream out) throws IOException { byte[] bytes = new byte[4096]; int n; while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n); }
    private void little(ByteArrayOutputStream out, int value, int count) { for (int i = 0; i < count; i++) out.write(value >>> (8 * i)); }
}
