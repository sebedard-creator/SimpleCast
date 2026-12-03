package ca.sebed.simplecast.tv;

import android.content.Context;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import ca.sebed.simplecast.PcmDelayLine;
import java.util.Map;
import org.json.JSONObject;

/** Radio runs entirely on the receiver; its failure never interrupts or unpairs the video. */
@UnstableApi
final class RadioPlayback {
    private final Context context;
    private final ExoPlayer video;
    private final ControlServer server;
    private final RadioDelayProcessor delay = new RadioDelayProcessor();
    private ExoPlayer radio;
    private int delayMs;
    private String stationUrl = "";
    private String stationName = "";
    private boolean usingRadio;

    RadioPlayback(Context context, ExoPlayer video, ControlServer server) {
        this.context = context; this.video = video; this.server = server;
        server.audio = snapshot("original", "", "");
    }
    private JSONObject snapshot(String state, String station, String error) {
        JSONObject body = new JSONObject();
        try { body.put("state", state).put("station", station).put("error", error)
            .put("url", state.equals("original") ? "" : stationUrl).put("delayMs", delayMs).put("maxDelayMs", PcmDelayLine.MAX_DELAY_MS).put("bufferedMs", delay.bufferedMs()); }
        catch (org.json.JSONException impossible) { throw new IllegalStateException(impossible); }
        return body;
    }
    void refresh() {
        JSONObject old = server.audio;
        if (old != null) server.audio = snapshot(old.optString("state", "original"), old.optString("station"), old.optString("error"));
    }
    void setDelayMs(int value) { delayMs = PcmDelayLine.clamp(value); delay.setDelayMs(delayMs); refresh(); }
    void select(JSONObject body) {
        if (body.optString("mode").equals("original")) {
            usingRadio = false; if (radio != null) radio.setVolume(0);
            video.setTrackSelectionParameters(video.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).build());
            server.audio = snapshot("original", "", ""); return;
        }
        String name = body.optString("name", "Radio");
        name = name.substring(0, Math.min(100, name.length()));
        if (radio != null && stationUrl.equals(body.optString("url"))) {
            usingRadio = true; setDelayMs(body.optInt("delayMs")); radio.setVolume(1);
            video.setTrackSelectionParameters(video.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
            radio.setPlayWhenReady(video.getPlayWhenReady());
            server.audio = snapshot(radio.isPlaying() ? "playing" : radio.getPlaybackState() == Player.STATE_READY ? "paused" : "loading", stationName, ""); return;
        }
        releaseRadio(); stationUrl = body.optString("url"); stationName = name; usingRadio = true; setDelayMs(body.optInt("delayMs"));
        server.audio = snapshot("loading", name, "");
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(context) {
            @Override protected AudioSink buildAudioSink(Context ctx, boolean floating, boolean playbackParams) {
                return new DefaultAudioSink.Builder(ctx).setEnableFloatOutput(false)
                    .setAudioProcessors(new AudioProcessor[]{delay}).build();
            }
        };
        ExoPlayer selected = new ExoPlayer.Builder(context, renderers).build(); radio = selected;
        selected.setTrackSelectionParameters(selected.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build());
        selected.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true);
        final String station = name;
        selected.addListener(new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean playing) {
                if (radio != selected || !usingRadio) return;
                if (playing) server.audio = snapshot("playing", station, "");
                else if (selected.getPlaybackState() == Player.STATE_READY) server.audio = snapshot("paused", station, "");
            }
            @Override public void onPlaybackStateChanged(int state) {
                if (radio != selected) return;
                if (state == Player.STATE_ENDED) { original("La radio s’est arrêtée. Son original rétabli."); return; }
                if (!usingRadio) return;
                if (state == Player.STATE_BUFFERING) server.audio = snapshot("loading", station, "");
                else if (state == Player.STATE_READY && !selected.getPlayWhenReady()) server.audio = snapshot("paused", station, "");
            }
            @Override public void onPlayerError(PlaybackException error) {
                if (radio == selected) original("Radio indisponible : " + error.getErrorCodeName() + ". Son original rétabli.");
            }
        });
        video.setTrackSelectionParameters(video.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
        var http = TvHttpDataSource.factory(context, Map.of("User-Agent", "SimpleCastTV/0.2"));
        selected.setMediaSource(new DefaultMediaSourceFactory(http).createMediaSource(MediaItem.fromUri(body.optString("url"))));
        selected.prepare(); selected.setPlayWhenReady(video.getPlayWhenReady());
    }
    void setPlaying(boolean playing) { if (radio != null) radio.setPlayWhenReady(playing); }
    void stop() { original(""); }
    void failed() { original("Radio indisponible. Son original rétabli."); }
    private void original(String error) {
        usingRadio = false; releaseRadio();
        video.setTrackSelectionParameters(video.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).build());
        server.audio = snapshot("original", "", error);
    }
    private void releaseRadio() {
        ExoPlayer old = radio; radio = null;
        if (old != null) old.release();
    }
    void release() { releaseRadio(); }
}
