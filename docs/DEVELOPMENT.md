# Development

## Modules

- `app`: Android phone browser, automatic player/source selection, and SimpleCast TV controls. No Google Cast SDK or phone media relay.
- `tv`: Native Android TV / Google TV receiver using AndroidX Media3. Its local HTTP server carries control messages only.
- `protocol`: Shared URL validation, request context, and supported video envelope decoding.

The phone keeps application ID `ca.sebed.castsimple` so existing installations can be updated. The TV app uses `ca.sebed.simplecast.tv`.

The TV persists its paired controller token and listening port in private preferences. Stream errors and normal app restarts preserve pairing while the TV's network address stays the same. Pairing another controller rotates the token; clearing the TV app's data removes it. The receiver still runs only while the TV app is open.

Automatic sending refreshes live iframe players, prioritizes playing and visible players by rendered area, and prefers associated sources, site-provided fallback encodings, the current source, and full HLS masters. The optional source picker remains available for ambiguous pages or unsupported encodings. A local receiver fixture verifies one-tap sending without contacting a real TV.

## External radio and delay

`RadioPlayback` owns a second, audio-only ExoPlayer on the TV. Video audio tracks are disabled while the radio is selected. `RadioDelayProcessor` feeds decoded 16-bit PCM through the shared `PcmDelayLine`, a frame-aligned circular buffer with a 0–120,000 ms delay. The buffer retains 120 seconds plus one sample frame to avoid overwriting the oldest frame at the maximum delay. Stereo at 48 kHz uses about 23 MB; no audio is stored on disk or sent through the phone. Format changes and receiver shutdown reset the buffer.

`audio` selects a station or original sound, `audio-delay` adjusts the delay, and authenticated `status` responses expose audio state, requested delay and available history. Returning to original sound keeps the muted radio buffering; selecting the same URL reuses its player and history. Video stop releases it, and radio failure restores original audio without changing video state. Phone 0.5.0 disables its audio controls on older receivers that lack the audio status field.

The phone stores a single explicitly saved station/offset in private `simplecast-audio` preferences. Directory searches discover Radio Browser mirrors through DNS, bound response sizes and result counts, and send neither listening events nor station-click reports. 98.5 FM uses a public station redirect rather than a fixed CDN node.

## Browser filtering

The phone filters known ad hostnames locally using the bundled, unmodified AdAway hosts snapshot (CC BY 3.0; attribution in `app/src/main/assets/licenses/adaway.txt`). A document-start script hides explicitly named ad elements in all frames while preserving video and player containers. WebChromeClient suppresses JavaScript dialogs while filtering is enabled. The remembered menu switch disables hostname/cosmetic filtering and script-dialog suppression, then reloads the page; new-window blocking and automatic cross-site takeover protection remain active. The blocklist is bundled and is not downloaded at runtime.

Some players use an invalid PDF object (`data:application/pdf;base64,aG1t`, the three bytes `hmm`) with `onerror="window.sandDetect()"` to check for iframe sandboxing. Android WebView lacks a PDF viewer and triggers this error even in an unrestricted frame. A document-start compatibility listener suppresses only this exact probe's error handler; actual sandbox permissions and ordinary media errors remain unchanged.

Popup requests receive a detached WebView with scripting, network, file access, and content access disabled; all navigations and resource responses are blocked. It is never added to the UI, is limited to two instances, and is destroyed on close or after two seconds. This preserves blank-window probes and prevents some scripts from falling back to a top-level advertising redirect. Only the known ad-library cache entry for a failed popup probe is reset; cookies and unrelated site storage are preserved.

## TV networking

A shared Cronet engine is loaded asynchronously from Google Play services and used by Media3 for ordinary HTTP requests. Initialization and first-request waiting are bounded, and devices without a usable provider fall back to `DefaultHttpDataSource`. The engine and its callback executor are shared across activity restarts; no Chromium native library is bundled. Cronet telemetry is disabled through its manifest metadata holder. Existing manifest-token handling still restricts `X-Token` to the original manifest origin and does not attach it to segment requests.

## Native playback context

The phone sends the complete stream URL and observed referrer, origin, and user agent to the paired TV. An observed `X-Token` header is forwarded only for manifests on the stream's original HTTP origin, including its scheme and port. Redirects are handled explicitly to avoid sending that token to another origin; segment requests do not receive it. Browser cookies and account authorization headers stay in the browser.

The TV downloads video itself and restores supported PNG/WebP transport envelopes (including raw MPEG-TS stored in KWP1 RGB pixels), including MPEG-TS appended after a WebP image's declared boundary. Ordinary video remains streamed; authenticated manifests are limited to 1 MiB. Neither this path nor the TV control server relays video through the phone.

## Build and package

Use JDK 17+ and Android SDK 36. Set `JAVA_HOME` and configure `ANDROID_HOME` or the ignored `local.properties` file as needed.

```sh
sh ./gradlew packageRelease
```

This runs JVM unit tests and release Lint checks, builds both apps, and updates `dist/SimpleCast.apk` and `dist/SimpleCast-TV.apk`. It does not install apps, create a commit, or publish a release. APKs use the local Android development signing key; retain that key to update installations signed with it.

On Windows, replace `sh ./gradlew` with `gradlew.bat`. On memory-constrained machines, add `--max-workers=1` and lower `org.gradle.jvmargs` through your local Gradle configuration.

## Tests

JVM tests run without a device:

```sh
sh ./gradlew :protocol:test :app:testDebugUnitTest
```

Detector tests require Node.js 18+:

```sh
node --test tests/detector.test.cjs
```

Android instrumentation tests exercise real WebView navigation and native video decoding. Run these only on dedicated test devices: they open activities and can interrupt playback. The TV playback fixture is a small synthetic video; it has no dependency on a streaming site.

```sh
sh ./gradlew :app:connectedDebugAndroidTest
sh ./gradlew :tv:connectedDebugAndroidTest
```

When multiple devices are connected, set `ANDROID_SERIAL` to the intended device before running a module's tests. The real TV pairing test requires explicit `tvEndpoint` and `tvPin` arguments. The external native playback test requires a `sourceFile` argument pointing to an on-device JSON file containing `url`, `mime`, and `headers`. These hardware diagnostics skip by default. Remove temporary source files after testing; never check their stream tokens into Git.

Keep local SDK paths, signing keys, diagnostic captures, playback tokens, and device addresses out of version control. Generated `build/` directories are ignored. Only the two intentional distribution APKs belong in `dist/`.
