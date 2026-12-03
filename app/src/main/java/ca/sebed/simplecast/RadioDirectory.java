package ca.sebed.simplecast;

import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import org.json.JSONArray;

/** Only explicit radio searches contact the directory. No listening/click telemetry is submitted. */
final class RadioDirectory {
    static final class Station {
        final String name, url, detail;
        Station(String name, String url, String detail) { this.name = name; this.url = url; this.detail = detail; }
    }
    static final Station FAVORITE = new Station("98.5 FM", "https://playerservices.streamtheworld.com/api/livestream-redirect/CHMPFMAAC.m3u8", "Montréal · Français");
    static List<Station> search(String query) throws Exception {
        String term = query.trim();
        if (term.length() < 2 || term.length() > 80) throw new IllegalArgumentException("Entre de 2 à 80 caractères.");
        List<String> mirrors = new ArrayList<>();
        for (InetAddress address : InetAddress.getAllByName("all.api.radio-browser.info")) {
            String host = address.getCanonicalHostName();
            if (host.endsWith(".api.radio-browser.info") && !mirrors.contains(host)) mirrors.add(host);
        }
        Collections.shuffle(mirrors);
        if (mirrors.isEmpty()) mirrors.add("all.api.radio-browser.info");
        Exception failure = null;
        for (String host : mirrors.subList(0, Math.min(3, mirrors.size()))) {
            HttpURLConnection connection = null;
            try {
                URL url = new URL("https://" + host + "/json/stations/search?name=" + URLEncoder.encode(term, "UTF-8")
                    + "&hidebroken=true&limit=20&order=clickcount&reverse=true");
                connection = (HttpURLConnection) url.openConnection(); connection.setConnectTimeout(7000); connection.setReadTimeout(7000);
                connection.setRequestProperty("User-Agent", "SimpleCast/0.5 (Android radio search)");
                if (connection.getResponseCode() != 200) throw new java.io.IOException("Annuaire indisponible");
                String json;
                try (var input = connection.getInputStream()) { json = new String(SegmentDecoder.readLimited(input, 1024 * 1024), StandardCharsets.UTF_8); }
                JSONArray array = new JSONArray(json); var result = new LinkedHashMap<String, Station>();
                for (int i = 0; i < array.length() && result.size() < 20; i++) {
                    var row = array.optJSONObject(i); if (row == null) continue;
                    String stream = row.optString("url_resolved");
                    if (stream.isEmpty()) stream = row.optString("url");
                    String name = row.optString("name", "Radio").trim();
                    if (!PlaybackContext.validUrl(stream) || name.isEmpty()) continue;
                    result.putIfAbsent(stream, new Station(name.substring(0, Math.min(100, name.length())), stream,
                        row.optString("countrycode") + " · " + row.optString("codec")));
                }
                return new ArrayList<>(result.values());
            } catch (Exception error) { failure = error; }
            finally { if (connection != null) connection.disconnect(); }
        }
        throw failure == null ? new java.io.IOException("Annuaire indisponible") : failure;
    }
}
