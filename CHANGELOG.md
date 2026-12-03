# Changelog

## Phone 0.5.0 / TV 0.2.0

- Show actual buffered history, the listening position and the live edge in an accessible, draggable audio timeline with explicit fill progress.
- Add a dedicated **Changer l’audio** screen with 98.5 FM, optional Radio Browser search, and a blue-grey theme.
- Play external radio directly on the receiver with a bounded two-minute PCM history; adjust by 5 s, 1 s, 500 ms, or 42 ms without restarting the video.
- Save and restore the selected station and offset; keep radio history warm while original audio is selected.
- Restore original sound on radio errors, synchronize pause/stop controls, and retain TV pairing.
- Add deterministic buffer tests and real-device coverage for audio controls, saved offsets, receiver compatibility, and independent TV audio playback.

## TV 0.1.4

- Decode KWP1 PNG pixel envelopes directly on the TV, fixing generic I/O errors for supported HLS streams using this transport.
- Validate payload bounds and MPEG-TS packet alignment while preserving existing PNG and WebP support.

## TV 0.1.3

- Use Chromium networking from Google Play services for direct TV streaming, improving compatibility with servers that reject the standard Android HTTP client.
- Keep native HTTP as a fallback when the Chromium provider is unavailable; no phone relay or bundled Chromium engine is added.
- Disable Cronet telemetry explicitly and preserve TV pairing during the update.

## 0.4.4

- Enable two-finger pinch zoom in the phone browser without adding on-screen zoom buttons.

## 0.4.3

- Prevent a specific invalid-PDF sandbox probe from replacing otherwise working embedded video players in Android WebView.
- Contain popup requests without displaying or fetching them, preventing popup blockers from redirecting the player page instead; bound and automatically release contained windows.
- Reset only the known ad-library cache entry for failed popup probes, preserving unrelated site storage and actual sandbox restrictions.
- Add real WebView coverage for PDF compatibility, automatic and clicked popup containment, and ordinary media errors.

## 0.4.2

- Add a bundled AdAway hostname blocklist, cosmetic filtering of identifiable banners in pages and frames, and suppression of JavaScript advertising dialogs.
- Preserve video containers and embedded players during cosmetic filtering, including players added dynamically.
- Add a remembered ad-filter switch under the menu for sites that need an exception; no VPN or external filtering service is used.

## 0.4.1

- Distinguish an unreachable TV from a stream playback error, with instructions to reopen SimpleCast TV and a retry action that preserves pairing.

## 0.4.0

- Simplify the phone app to one workflow: open a site, play its video, and send it to the paired SimpleCast TV with one tap.
- Select the playing video and its source automatically, favoring the current source, full HLS masters, and site-provided alternate encodings.
- Keep an optional source picker under the menu and playback errors, with persistent TV pairing and pause/stop controls.
- Remove standard Google Cast, phone relaying, their dependencies, and foreground playback permissions.
- Refresh the welcome screen, help, and usage documentation for Android TV and Google TV.

## 0.3.4

- Ignore empty video/source placeholders that resolve to the page URL, preventing HTML pages from appearing as MP4 streams.
- Read complete `videoUrl` sources from bounded JSON media arrays and definitions without treating metadata endpoints as video files.

## 0.3.3

- Exclude HLS/DASH media fragments and initialization files from selectable streams, including those served with an MP4 content type.
- Preserve full manifests and complete MP4 sources, avoiding container parsing errors caused by casting a fragment on its own.
- Detect alternate streams in bounded player source metadata and identify site-provided fallback versions, allowing a different encoding to be selected when the TV only plays audio.

## 0.3.2

- Preserve SimpleCast TV pairing credentials and its control port across normal receiver restarts (TV 0.1.2).
- Keep playback failures separate from pairing, so another stream can be selected without entering a new PIN.
- Return to the TV welcome screen with Back after a playback error, without closing the receiver.
- Handle invalid media setup without crashing the TV receiver, and add error recovery and pairing persistence tests.

## 0.3.1

- Forward observed `X-Token` manifest headers to SimpleCast TV 0.1.1, fixing sources that require a temporary stream token in addition to the URL.
- Keep manifest tokens on the original HTTP origin, including redirects, and exclude them from video segment requests.
- Recognize MPEG-TS segments appended after the declared WebP image boundary.

## 0.3.0

- Add SimpleCast TV 0.1.0 for direct Android TV and Google TV playback, with local discovery, code pairing, and phone controls.
- Forward the source site's referrer, origin, and user agent to the TV without relaying video through the phone.
- Decode supported PNG/WebP video envelopes on the TV or through the optional phone relay.
- Keep the phone relay disabled by default and require explicit selection to start it.
- Block popups and selected advertising scripts while preserving embedded players.
- Refresh player lists after iframe changes and prioritize associated streams and recent URLs.
- Preserve newly detected URLs when the stream catalog reaches capacity.
- Report available Cast errors and native TV playback errors, and refresh the bundled demo sources.
- Add a shared playback module, regression tests, and a `packageRelease` task for both APKs.
