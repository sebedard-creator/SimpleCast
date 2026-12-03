package ca.sebed.simplecast;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

public final class AudioActivity extends AppCompatActivity {
    private static final int BACKGROUND = Color.rgb(24, 33, 43), TEXT = Color.rgb(232, 238, 244), ACCENT = Color.rgb(145, 182, 212), MUTED = Color.rgb(166, 180, 194);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService searchIo = Executors.newSingleThreadExecutor();
    private NativeTvClient tv;
    private SharedPreferences saved;
    private TextView connection, stationStatus, offset, buffer, savedLabel, searchNote;
    private LinearLayout searchPanel, results;
    private EditText query;
    private Button favorite, original, restore, save;
    private final java.util.List<Button> actions = new java.util.ArrayList<>();
    private int delayMs, revision, searchGeneration, bufferedMs;
    private String audioState = "original";
    private AudioTimelineView timeline;
    private boolean external, supported, active, sending, delayQueued;
    private RadioDirectory.Station station = RadioDirectory.FAVORITE;
    private final Runnable sendDelay = () -> {
        delayQueued = false;
        if (tv == null || !supported) return;
        send("audio-delay", body("delayMs", delayMs));
    };
    private final Runnable poll = this::refresh;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); saved = getSharedPreferences("simplecast-audio", MODE_PRIVATE); layout(); updateOffset(); updateSaved();
    }
    private void layout() {
        LinearLayout root = column(); root.setBackgroundColor(BACKGROUND);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); return insets;
        });
        LinearLayout header = row(); header.setPadding(dp(12), dp(8), dp(18), dp(8));
        Button back = button("‹", false); back.setTextSize(30); back.setContentDescription("Retour"); back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView title = label("Changer l’audio", 23, TEXT); title.setTypeface(null, Typeface.BOLD); header.addView(title); root.addView(header);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true);
        LinearLayout content = column(); content.setPadding(dp(20), dp(4), dp(20), dp(24)); scroll.addView(content); root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        connection = label("Connexion à la télé…", 13, MUTED); content.addView(connection); space(content, 16);
        favorite = button("98.5 FM · Montréal", true); favorite.setContentDescription("Écouter 98.5 FM");
        favorite.setOnClickListener(v -> choose(RadioDirectory.FAVORITE)); content.addView(favorite, full(54)); actions.add(favorite);
        original = button("Revenir au son original", false); original.setOnClickListener(v -> {
            main.removeCallbacks(sendDelay); delayQueued = false; revision++; external = false; send("audio", body("mode", "original"));
        }); content.addView(original, full(48)); actions.add(original);
        stationStatus = label("Son original", 14, MUTED); content.addView(stationStatus); space(content, 18);
        offset = label("", 30, TEXT); offset.setTypeface(null, Typeface.BOLD); content.addView(offset);
        timeline = new AudioTimelineView(this); timeline.setId(View.generateViewId());
        timeline.onDelayChanged(value -> changeDelay(value)); content.addView(timeline, full(94));
        TextView legend = label("Zone bleue : audio mémorisé · glisse le repère", 12, MUTED); content.addView(legend);
        buffer = label("Tampon audio sur la télé · maximum 2 min", 13, MUTED); content.addView(buffer); space(content, 18);
        adjustment(content, "Retarder l’audio", -1);
        space(content, 12); adjustment(content, "Avancer l’audio", 1);
        TextView hint = label("Avancer réduit le retard jusqu’au direct. L’image reste inchangée.", 12, MUTED); hint.setPadding(0, dp(12), 0, dp(18)); content.addView(hint);
        LinearLayout presets = row(); save = button("Sauvegarder", false); save.setOnClickListener(v -> saveOffset());
        restore = button("Rétablir", false); restore.setOnClickListener(v -> restoreOffset());
        presets.addView(save, weighted(48)); presets.addView(restore, weighted(48)); content.addView(presets); actions.add(save); actions.add(restore);
        savedLabel = label("Aucun réglage sauvegardé", 12, MUTED); content.addView(savedLabel); space(content, 24);
        Button other = button("Rechercher une autre radio", false); other.setOnClickListener(v -> {
            searchPanel.setVisibility(searchPanel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        }); content.addView(other, full(48));
        searchPanel = column(); searchPanel.setVisibility(View.GONE); content.addView(searchPanel);
        TextView directory = label("Recherche via Radio Browser", 12, MUTED); searchPanel.addView(directory);
        LinearLayout input = row(); query = new EditText(this); query.setSingleLine(); query.setTextColor(TEXT); query.setHintTextColor(MUTED);
        query.setHint("Nom d’une radio"); query.setContentDescription("Rechercher une radio"); query.setTextSize(15);
        query.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, action, event) -> { if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) { search(); return true; } return false; });
        input.addView(query, new LinearLayout.LayoutParams(0, dp(52), 1));
        Button find = button("Chercher", false); find.setOnClickListener(v -> search()); input.addView(find); searchPanel.addView(input);
        searchNote = label("", 13, MUTED); searchPanel.addView(searchNote); results = column(); searchPanel.addView(results);
        setContentView(root); enable(false);
    }
    private void adjustment(LinearLayout parent, String title, int direction) {
        TextView heading = label(title, 16, TEXT); heading.setTypeface(null, Typeface.BOLD); heading.setPadding(0, 0, 0, dp(6)); parent.addView(heading);
        LinearLayout buttons = row(); int[] steps = {5000, 1000, 500, 42}; String sign = direction < 0 ? "−" : "+";
        String[] labels = {sign + "5 s", sign + "1 s", sign + "0,5 s", sign + "1 frame\n42 ms"};
        for (int i = 0; i < steps.length; i++) {
            final int delta = -direction * steps[i]; Button b = button(labels[i], false); b.setTextSize(i == 3 ? 12 : 14);
            b.setContentDescription(title + " de " + steps[i] + " millisecondes");
            b.setOnClickListener(v -> changeDelay(delayMs + delta));
            buttons.addView(b, weighted(58)); actions.add(b);
        }
        parent.addView(buttons);
    }
    private void changeDelay(int value) {
        delayMs = PcmDelayLine.clamp(value); revision++; updateOffset(); main.removeCallbacks(sendDelay); delayQueued = true; main.postDelayed(sendDelay, 180);
    }
    private void choose(RadioDirectory.Station value) {
        station = value; external = true; audioState = "loading"; revision++; main.removeCallbacks(sendDelay); delayQueued = false;
        JSONObject data = body("mode", "radio"); put(data, "url", value.url); put(data, "name", value.name); put(data, "delayMs", delayMs);
        stationStatus.setText("Chargement de " + value.name + "…"); send("audio", data);
    }
    private void send(String command, JSONObject data) {
        if (tv == null || !supported) return;
        sending = true; int request = revision;
        tv.command(command, data, new NativeTvClient.Result() {
            @Override public void complete(JSONObject response) { if (request != revision) return; sending = false; main.removeCallbacks(poll); main.postDelayed(poll, 250); }
            @Override public void failed(String message) { if (request != revision) return; sending = false; stationStatus.setText(message); }
            @Override public void unavailable() { failed("Télé indisponible. Rouvre SimpleCast TV; l’appairage est conservé."); }
        });
    }
    private void refresh() {
        if (!active || tv == null) return;
        int request = revision;
        tv.command("status", new JSONObject(), new NativeTvClient.Result() {
            @Override public void complete(JSONObject response) {
                if (!active) return;
                JSONObject audio = response.optJSONObject("audio"); supported = audio != null;
                connection.setText(supported ? tv.name() + " · audio directement sur la télé" : "Mets SimpleCast TV à jour (version 0.2.0 ou plus).");
                enable(supported);
                if (supported && request == revision && !sending && !delayQueued) {
                    delayMs = PcmDelayLine.clamp(audio.optInt("delayMs"));
                    String state = audio.optString("state", "original"), name = audio.optString("station", station.name);
                    audioState = state; external = !state.equals("original");
                    if (external && PlaybackContext.validUrl(audio.optString("url"))) station = new RadioDirectory.Station(name, audio.optString("url"), "");
                    String error = audio.optString("error");
                    stationStatus.setText(!error.isEmpty() ? error : !external ? "Son original" : state.equals("loading") ? "Chargement de " + name + "…" : name + (state.equals("paused") ? " · en pause" : " · sélectionnée"));
                    bufferedMs = PcmDelayLine.clamp(audio.optInt("bufferedMs"));
                    favorite.setText(external && name.equals(RadioDirectory.FAVORITE.name) ? "✓ 98.5 FM · Montréal" : "98.5 FM · Montréal");
                    updateOffset();
                }
                again();
            }
            @Override public void failed(String message) { if (!active) return; connection.setText(message); again(); }
            @Override public void unavailable() { failed("Télé indisponible · ouvre SimpleCast TV"); }
        });
    }
    private void again() { main.removeCallbacks(poll); if (active) main.postDelayed(poll, 1000); }
    private void updateOffset() {
        offset.setText("Retard : " + seconds(delayMs) + " s");
        timeline.setState(bufferedMs, delayMs, audioState);
        buffer.setText(external && bufferedMs < delayMs ? "Son disponible dans environ " + ((delayMs - bufferedMs + 999) / 1000) + " s · remplissage en cours"
            : (bufferedMs / 1000) + " s disponibles sur 120 s");
    }
    private static String seconds(int value) { return String.format(Locale.CANADA_FRENCH, "%.3f", value / 1000.0).replaceAll("0+$", "").replaceAll(",$", ""); }
    private void enable(boolean enabled) { timeline.setEnabled(enabled); for (Button button : actions) button.setEnabled(enabled); restore.setEnabled(enabled && saved.contains("delayMs")); }
    private void saveOffset() {
        saved.edit().putInt("delayMs", delayMs).putString("name", station.name).putString("url", station.url).apply(); updateSaved();
    }
    private void updateSaved() {
        boolean exists = saved.contains("delayMs");
        savedLabel.setText(exists ? saved.getString("name", "98.5 FM") + " · " + seconds(saved.getInt("delayMs", 0)) + " s sauvegardées" : "Aucun réglage sauvegardé");
        restore.setText(exists ? "Rétablir " + seconds(saved.getInt("delayMs", 0)) + " s" : "Rétablir"); restore.setEnabled(supported && exists);
    }
    private void restoreOffset() {
        if (!saved.contains("delayMs")) return;
        delayMs = PcmDelayLine.clamp(saved.getInt("delayMs", 0)); updateOffset();
        String url = saved.getString("url", RadioDirectory.FAVORITE.url);
        if (PlaybackContext.validUrl(url)) choose(new RadioDirectory.Station(saved.getString("name", "98.5 FM"), url, ""));
    }
    private void search() {
        String term = query.getText().toString().trim();
        if (term.length() < 2) { searchNote.setText("Entre au moins deux caractères."); return; }
        int request = ++searchGeneration; results.removeAllViews(); searchNote.setText("Recherche…");
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(), 0);
        searchIo.execute(() -> {
            try {
                var stations = RadioDirectory.search(term);
                main.post(() -> {
                    if (isFinishing() || isDestroyed() || request != searchGeneration) return;
                    searchNote.setText(stations.isEmpty() ? "Aucune radio trouvée." : stations.size() + " résultat(s)");
                    for (var item : stations) {
                        Button result = button(item.name + "\n" + item.detail, false); result.setTextSize(13);
                        result.setOnClickListener(v -> { if (!supported) return; choose(item); searchPanel.setVisibility(View.GONE); }); results.addView(result, full(62));
                    }
                });
            } catch (Exception error) { main.post(() -> { if (!isDestroyed() && request == searchGeneration) searchNote.setText("Recherche indisponible. Réessaie plus tard; 98.5 FM reste accessible."); }); }
        });
    }
    @Override protected void onStart() { super.onStart(); active = true; sending = false; tv = new NativeTvClient(this); main.post(poll); }
    @Override protected void onStop() { active = false; delayQueued = false; revision++; main.removeCallbacksAndMessages(null); if (tv != null) { tv.close(); tv = null; } super.onStop(); }
    @Override protected void onDestroy() { searchGeneration++; searchIo.shutdownNow(); super.onDestroy(); }
    private JSONObject body(String key, Object value) { JSONObject result = new JSONObject(); put(result, key, value); return result; }
    private void put(JSONObject object, String key, Object value) { try { object.put(key, value); } catch (org.json.JSONException impossible) { throw new IllegalStateException(impossible); } }
    private LinearLayout column() { LinearLayout view = new LinearLayout(this); view.setOrientation(LinearLayout.VERTICAL); return view; }
    private LinearLayout row() { LinearLayout view = new LinearLayout(this); view.setGravity(Gravity.CENTER_VERTICAL); return view; }
    private TextView label(String text, int size, int color) { TextView view = new TextView(this); view.setText(text); view.setTextColor(color); view.setTextSize(size); return view; }
    private Button button(String text, boolean primary) {
        Button view = new androidx.appcompat.widget.AppCompatButton(this); view.setText(text); view.setAllCaps(false); view.setTextSize(14); view.setTextColor(primary ? BACKGROUND : TEXT);
        view.setMinWidth(0); view.setMinimumWidth(0); view.setPadding(dp(6), 0, dp(6), 0);
        ViewCompat.setBackgroundTintList(view, android.content.res.ColorStateList.valueOf(primary ? ACCENT : Color.rgb(39, 55, 71))); return view;
    }
    private LinearLayout.LayoutParams full(int height) { return new LinearLayout.LayoutParams(-1, dp(height)); }
    private LinearLayout.LayoutParams weighted(int height) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(height), 1); p.setMargins(dp(2), 0, dp(2), 0); return p; }
    private void space(LinearLayout parent, int height) { parent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height))); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
