package ca.sebed.simplecast.tv;

import android.app.Activity;
import android.graphics.Color;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import ca.sebed.simplecast.PlaybackContext;
import org.json.JSONObject;
import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@UnstableApi
public final class TvActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private PlayerView video;
    private TextView info;
    private ExoPlayer player;
    private ControlServer server;
    private RadioPlayback radio;
    private final Runnable audioStatus = new Runnable() {
        @Override public void run() { if (radio != null) { radio.refresh(); main.postDelayed(this, 500); } }
    };
    private NsdManager.RegistrationListener registration;
    private final Player.Listener listener = new Player.Listener() {
        @Override public void onPlayWhenReadyChanged(boolean ready, int reason) { if (radio != null) radio.setPlaying(ready); }
        @Override public void onIsPlayingChanged(boolean playing) {
            if (server == null || player == null) return;
            if (playing) { server.state = "playing"; server.error = ""; info.setVisibility(View.GONE); }
            else if (player.getPlaybackState() == Player.STATE_READY) server.state = "paused";
        }
        @Override public void onPlaybackStateChanged(int state) {
            if (server == null) return;
            if (state == Player.STATE_BUFFERING) server.state = "loading";
            if (state == Player.STATE_ENDED) { server.state = "ended"; if (radio != null) radio.stop(); showWelcome(); }
        }
        @Override public void onPlayerError(PlaybackException error) {
            if (server == null) return;
            String detail = error.getErrorCodeName();
            for (Throwable cause = error; cause != null; cause = cause.getCause())
                if (cause instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)
                    detail += " · HTTP " + ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) cause).responseCode;
            playbackFailure(detail);
        }
    };
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(Color.rgb(24, 33, 43));
        video = new PlayerView(this); video.setKeepScreenOn(true); root.addView(video, new FrameLayout.LayoutParams(-1, -1));
        info = new TextView(this); info.setTextColor(Color.rgb(232, 238, 244)); info.setTextSize(24);
        info.setGravity(Gravity.CENTER); info.setPadding(48, 32, 48, 32); info.setBackgroundColor(0xE618212B);
        root.addView(info, new FrameLayout.LayoutParams(-1, -1)); setContentView(root);
        TvHttpDataSource.warmUp(getApplicationContext());
        video.requestFocus();
    }
    @Override public void onStart() {
        super.onStart();
        player = new ExoPlayer.Builder(this).build(); player.addListener(listener); video.setPlayer(player);
        try {
            server = ControlServer.open((command, body) -> main.post(() -> apply(command, body)),
                getSharedPreferences("simplecast-receiver", MODE_PRIVATE));
            radio = new RadioPlayback(this, player, server); main.post(audioStatus);
            advertise(); showWelcome();
        }
        catch (Exception error) { info.setText("Connexion locale indisponible. Rouvre SimpleCast TV."); }
    }
    private void apply(String command, JSONObject body) {
        if (player == null || server == null) return;
        try { applyPlayback(command, body); }
        catch (RuntimeException error) {
            if (command.startsWith("audio") && radio != null) radio.failed();
            else playbackFailure("Flux non pris en charge");
        }
    }
    private void playbackFailure(String detail) {
        if (server == null) return;
        if (radio != null) radio.stop();
        server.error = detail; server.state = "error";
        info.setText("Lecture impossible\n" + detail
            + "\n\nL’appairage est conservé. Choisis un autre flux depuis SimpleCast.\nRetour : accueil SimpleCast TV.");
        info.setVisibility(View.VISIBLE);
    }
    private void applyPlayback(String command, JSONObject body) {
        if (command.equals("audio")) { radio.select(body); return; }
        if (command.equals("audio-delay")) { radio.setDelayMs(body.optInt("delayMs")); return; }
        if (command.equals("load")) {
            Map<String, String> observed = new LinkedHashMap<>();
            JSONObject supplied = body.optJSONObject("headers");
            if (supplied != null) supplied.keys().forEachRemaining(key -> observed.put(key, supplied.optString(key)));
            Map<String, String> headers = PlaybackContext.headers("", observed, "SimpleCastTV/0.1");
            Map<String, String> ordinaryHeaders = new LinkedHashMap<>(headers); ordinaryHeaders.remove("X-Token");
            String mediaUrl = body.optString("url");
            var http = TvHttpDataSource.factory(getApplicationContext(), ordinaryHeaders);
            player.setMediaSource(new DefaultMediaSourceFactory(() -> new EnvelopeDataSource(
                new ManifestTokenDataSource(http.createDataSource(), mediaUrl, headers)))
                .createMediaSource(new MediaItem.Builder().setUri(mediaUrl).setMimeType(body.optString("mime", null)).build()));
            info.setText("Chargement de la vidéo…"); info.setVisibility(View.VISIBLE);
            server.error = ""; server.state = "loading";
            player.prepare(); player.play(); radio.setPlaying(true);
        } else if (command.equals("play")) { player.play(); radio.setPlaying(true); }
        else if (command.equals("pause")) { player.pause(); radio.setPlaying(false); }
        else if (command.equals("stop")) { radio.stop(); player.stop(); player.clearMediaItems(); server.error = ""; server.state = "idle"; showWelcome(); }
    }
    private void showWelcome() {
        if (server == null) return;
        info.setText("SimpleCast TV\n\nSur ton téléphone, ouvre SimpleCast puis appuie sur « TV ».\n"
            + "Code de connexion : " + server.pin() + "\nAdresse : " + address() + ":" + server.getListeningPort()
            + "\n\nLa vidéo est téléchargée directement par la télé.");
        info.setVisibility(View.VISIBLE);
    }
    private String address() {
        try {
            for (var network : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (var ip : Collections.list(network.getInetAddresses()))
                    if (ip instanceof Inet4Address && ip.isSiteLocalAddress()) return ip.getHostAddress();
        } catch (Exception ignored) { }
        return "Adresse indisponible";
    }
    private void advertise() {
        NsdServiceInfo service = new NsdServiceInfo(); service.setServiceName("SimpleCast TV · " + android.os.Build.MODEL);
        service.setServiceType(PlaybackContext.SERVICE_TYPE); service.setPort(server.getListeningPort());
        registration = new NsdManager.RegistrationListener() {
            @Override public void onServiceRegistered(NsdServiceInfo value) { }
            @Override public void onRegistrationFailed(NsdServiceInfo value, int error) { }
            @Override public void onServiceUnregistered(NsdServiceInfo value) { }
            @Override public void onUnregistrationFailed(NsdServiceInfo value, int error) { }
        };
        ((NsdManager) getSystemService(NSD_SERVICE)).registerService(service, NsdManager.PROTOCOL_DNS_SD, registration);
    }
    @Override public void onStop() {
        main.removeCallbacksAndMessages(null);
        if (registration != null) {
            try { ((NsdManager) getSystemService(NSD_SERVICE)).unregisterService(registration); }
            catch (RuntimeException ignored) { }
            registration = null;
        }
        if (server != null) { server.stop(); server = null; }
        if (radio != null) { radio.release(); radio = null; }
        video.setPlayer(null);
        if (player != null) { player.release(); player = null; }
        super.onStop();
    }
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK && server != null && server.state.equals("error")) {
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) apply("stop", new JSONObject());
            return true;
        }
        return video.dispatchKeyEvent(event) || super.dispatchKeyEvent(event);
    }
}
