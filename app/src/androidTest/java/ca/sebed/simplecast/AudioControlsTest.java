package ca.sebed.simplecast;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import fi.iki.elonen.NanoHTTPD;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class AudioControlsTest {
    @Rule public ActivityTestRule<AudioActivity> activity = new ActivityTestRule<>(AudioActivity.class, false, false);
    private android.content.SharedPreferences tvPrefs, audioPrefs;
    private Map<String, ?> tvBefore, audioBefore;
    private NanoHTTPD fixture;
    private volatile int delay;
    private volatile int history = 120000;
    private volatile String mode = "original";
    private volatile boolean legacy;
    private final AtomicInteger choices = new AtomicInteger();
    private final AtomicReference<JSONObject> selected = new AtomicReference<>();
    @Before public void setup() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        tvPrefs = context.getSharedPreferences("simplecast-tv", Context.MODE_PRIVATE); audioPrefs = context.getSharedPreferences("simplecast-audio", Context.MODE_PRIVATE);
        tvBefore = new java.util.HashMap<>(tvPrefs.getAll()); audioBefore = new java.util.HashMap<>(audioPrefs.getAll()); audioPrefs.edit().clear().commit();
        fixture = new NanoHTTPD("127.0.0.1", 0) {
            @Override public Response serve(IHTTPSession session) {
                try {
                    if (!"fixture-token".equals(session.getHeaders().get("x-simplecast-token"))) return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "Denied");
                    int size = Integer.parseInt(session.getHeaders().getOrDefault("content-length", "0")); byte[] bytes = new byte[size]; int pos = 0;
                    while (pos < size) { int n = session.getInputStream().read(bytes, pos, size - pos); if (n < 0) break; pos += n; }
                    JSONObject body = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                    if (session.getUri().equals("/audio")) { selected.set(body); mode = body.optString("mode"); if (mode.equals("radio")) delay = body.optInt("delayMs"); choices.incrementAndGet(); }
                    if (session.getUri().equals("/audio-delay")) delay = body.getInt("delayMs");
                    JSONObject result = new JSONObject().put("state", "playing").put("error", "");
                    if (!legacy) result.put("audio", new JSONObject().put("state", mode.equals("radio") ? "playing" : "original").put("station", "98.5 FM").put("url", RadioDirectory.FAVORITE.url).put("delayMs", delay).put("bufferedMs", history));
                    return newFixedLengthResponse(Response.Status.OK, "application/json", result.toString());
                } catch (Exception e) { return newFixedLengthResponse(Response.Status.BAD_REQUEST, "text/plain", "Bad fixture request"); }
            }
        }; fixture.start(5000, true);
        assertTrue(tvPrefs.edit().clear().putString("host", "127.0.0.1").putInt("port", fixture.getListeningPort()).putString("name", "Fixture TV").putString("token", "fixture-token").commit());
    }
    @After public void cleanup() {
        if (activity.getActivity() != null) activity.finishActivity();
        if (fixture != null) fixture.stop(); restore(tvPrefs, tvBefore); restore(audioPrefs, audioBefore);
    }
    @Test public void adjustsBy42msAndRestoresSavedStationAndOffsetAfterReopening() throws Exception {
        activity.launchActivity(null); awaitEnabled("Écouter 98.5 FM", true); clickDescription("Écouter 98.5 FM"); awaitChoice(1);
        assertEquals(RadioDirectory.FAVORITE.url, selected.get().getString("url"));
        clickDescription("Retarder l’audio de 5000 millisecondes"); awaitDelay(5000);
        clickDescription("Retarder l’audio de 42 millisecondes"); awaitDelay(5042);
        clickDescription("Avancer l’audio de 1000 millisecondes"); awaitDelay(4042);
        clickText("Sauvegarder"); assertEquals(4042, audioPrefs.getInt("delayMs", -1));
        clickText("Revenir au son original"); awaitChoice(2); assertEquals("original", mode);
        activity.finishActivity(); activity.launchActivity(null); awaitEnabled("Écouter 98.5 FM", true);
        clickText("Rétablir 4,042 s"); awaitChoice(3); assertEquals("radio", mode); assertEquals(4042, selected.get().getInt("delayMs"));
        assertEquals(RadioDirectory.FAVORITE.url, selected.get().getString("url"));
        clickDescription("Avancer l’audio de 5000 millisecondes"); awaitDelay(0);
    }
    @Test public void timelineSeparatesAvailableHistoryFromRequestedDelay() throws Exception {
        history = 20000; activity.launchActivity(null); awaitEnabled("Écouter 98.5 FM", true);
        clickDescription("Écouter 98.5 FM"); awaitChoice(1);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            AudioTimelineView timeline = findTimeline(activity.getActivity().getWindow().getDecorView()); assertNotNull(timeline);
            android.os.Bundle args = new android.os.Bundle(); args.putFloat(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 90000);
            assertTrue(timeline.performAccessibilityAction(android.R.id.accessibilityActionSetProgress, args));
        });
        awaitDelay(30000);
        long until = SystemClock.uptimeMillis() + 5000;
        while (!containsText("Son disponible dans environ 10 s")) { assertTrue("Missing buffer wait explanation", SystemClock.uptimeMillis() < until); SystemClock.sleep(100); }
        history = 60000; until = SystemClock.uptimeMillis() + 5000;
        while (!containsText("60 s disponibles sur 120 s")) { assertTrue("History progress is refreshed", SystemClock.uptimeMillis() < until); SystemClock.sleep(100); }
    }
    private AudioTimelineView findTimeline(View view) {
        if (view instanceof AudioTimelineView) return (AudioTimelineView) view;
        if (view instanceof ViewGroup) { var group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) { var result = findTimeline(group.getChildAt(i)); if (result != null) return result; } }
        return null;
    }
    @Test public void requiresReceiverUpdateWithoutSendingUnsupportedAudioCommands() throws Exception {
        legacy = true; activity.launchActivity(null); awaitEnabled("Écouter 98.5 FM", false);
        long until = SystemClock.uptimeMillis() + 5000;
        while (!containsText("Mets SimpleCast TV à jour")) { assertTrue(SystemClock.uptimeMillis() < until); SystemClock.sleep(100); }
        assertEquals(0, choices.get());
    }
    private void awaitChoice(int value) { long until = SystemClock.uptimeMillis() + 8000; while (choices.get() < value) { assertTrue("Radio choice reaches receiver", SystemClock.uptimeMillis() < until); SystemClock.sleep(100); } }
    private void awaitDelay(int value) { long until = SystemClock.uptimeMillis() + 8000; while (delay != value) { assertTrue("Delay reaches receiver: " + delay, SystemClock.uptimeMillis() < until); SystemClock.sleep(100); } }
    private void awaitEnabled(String description, boolean expected) {
        long until = SystemClock.uptimeMillis() + 5000;
        while (true) {
            final boolean[] actual = {false}; InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> { View v = find(activity.getActivity().getWindow().getDecorView(), description, true); actual[0] = v != null && v.isEnabled() == expected; });
            if (actual[0]) return; assertTrue("Audio controls become available", SystemClock.uptimeMillis() < until); SystemClock.sleep(100);
        }
    }
    private boolean containsText(String text) { final boolean[] found = {false}; InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> found[0] = find(activity.getActivity().getWindow().getDecorView(), text, false) != null); return found[0]; }
    private void clickDescription(String description) { click(description, true); }
    private void clickText(String text) { click(text, false); }
    private void click(String value, boolean description) { InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> { View view = find(activity.getActivity().getWindow().getDecorView(), value, description); assertNotNull(value, view); assertTrue(value, view.performClick()); }); }
    private View find(View view, String value, boolean description) {
        if (description ? value.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription()) : view instanceof TextView && ((TextView) view).getText().toString().startsWith(value)) return view;
        if (view instanceof ViewGroup) { var group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) { View found = find(group.getChildAt(i), value, description); if (found != null) return found; } }
        return null;
    }
    private void restore(android.content.SharedPreferences prefs, Map<String, ?> before) {
        if (prefs == null || before == null) return; var edit = prefs.edit().clear();
        before.forEach((k, v) -> { if (v instanceof String) edit.putString(k, (String) v); else if (v instanceof Integer) edit.putInt(k, (Integer) v); }); assertTrue(edit.commit());
    }
}
