# Android — [[00-INDEX]]

Open the Android project in Android Studio. The app uses Kotlin, Compose Material 3, Java 17 and Android API 26–36. Keep Gradle 8.14.5, AGP 8.13.2, Kotlin 2.2.21 and Compose BOM 2025.10.01 aligned. The version catalog pins Palette independently. JNA ships as an AAR.

## Building after Rust changes

Install JDK 17, Rust MSVC, Visual Studio C++ tools, Android SDK Platform 36, Build Tools 35, Platform Tools and the NDK. Configure JAVA_HOME, ANDROID_HOME and ANDROID_NDK_HOME. Make Cargo and platform tools available on PATH.

Run the following from the repository root in PowerShell. **After a UniFFI change, rerun android/build-rust.ps1 before :app:assembleDebug** for each target ABI. The script generates Kotlin from the host library and builds the corresponding Android shared library. Both must use the same record layout.

```powershell
cargo install cargo-ndk --locked
rustup target add aarch64-linux-android
powershell -NoProfile -ExecutionPolicy Bypass -File android/build-rust.ps1
gradle -p android :app:assembleDebug
adb devices
adb -d install -r android/app/build/outputs/apk/debug/app-debug.apk
```

For an emulator, install the matching Rust target and pass the corresponding ABI to the native build script.

## Library and audio properties

LibraryModel shares one MusicLibrary. Indexing runs on Dispatchers.IO and holds its database mutex. SQLite lives in app files and artwork in the cache. MediaStore supplies folders after permission approval. Scoped storage can restrict direct paths on Android 10. Document URIs still require FileSource. Preserve the original extension when copying CSV or JSON imports into private storage.

Lofty supplies the detected file format, audio bitrate in kbps and sample rate in Hz. The codec field describes the detected format and may identify a container for multiplexed formats. SQLite stores the track as JSON. Older records deserialize with an absent sample rate. Rescan to populate it. UniFFI exposes nullable codec, bitrateKbps and sampleRate. Compose omits missing values. Track details use the cleaned display path.

Playlist IDs are ordered. removeTrack uses a zero-based position. importPlaylist replaces a playlist with the resolved tracks even when the result is empty. Metadata matches use title and artist.

## Playback and Compose

OpenFyMediaService owns two ExoPlayer instances and one MediaSession. MainActivity connects its MediaController from onStart to onStop. Media3 supplies the notification and system transport controls. [Background playback](https://developer.android.com/media/media3/session/background-playback)

PlaybackHistory records a play once per item transition once playback is active, including background playback. Pause and resume share a count. Private preferences store counts by library ID and the last 30 distinct IDs. Home resolves up to ten available tracks per history section. Monthly play counts use the local calendar month and library ID. The service checkpoints active listening milliseconds per track and month every 15 seconds and on pauses, transitions, deck swaps and shutdown. Home shows monthly hours and minutes and ranks the top five monthly tracks and leading artist by plays. Artist profiles use lifetime counts and recorded listening time. Selecting a row starts its section at the selected index. Search filters title, artist and album in memory. Favorites use the Rust library.

The Compose theme supplies a white foreground outside Scaffold. Now Playing tints the dark background with 25% of the dominant color from a small software bitmap. Missing artwork uses a fixed dark fallback. The slider seeks on release. Swipe left on the mini-player to advance and right to go back.

The queue uses playlist indices so duplicate tracks can be edited independently. The current item stays available during edits. Clear upcoming removes entries after the current index. Shuffle changes traversal order. Play next switches to linear order to honor the requested insertion.

## Settings and sound

The shared Scaffold hosts Home, Sources, Library and Settings above a persistent mini-player and navigation bar. Home and Library share inline search. Settings expands playback, appearance, storage and about groups. Library grids adapt to available width. Full playback overlays the shell. Private audio preferences store the language, fade duration, effect switch, preset, bass, treble and five band levels. Compose uses a configuration context for the selected language. The empty language tag follows the system. English resources are the default and French uses values-fr.

With crossfade disabled, Media3 advances normally. For a 1–12 second fade the service prepares the next item at zero volume and ramps both decks against the outgoing position. Each track contributes at most half its duration. Repeat-one and unknown durations use normal playback. Queue changes, seeks and manual pauses cancel the overlap. At handoff the service restores queue indices and shuffle order around the incoming item, transfers focus and the session, and records playback history.

The service follows the active session on playback and deck swaps. Sleep deadlines use audio preferences. End-of-track mode disables overlap and pauses at item end. Selected paths persist separately for sequential rescans. Removing a source only changes future scans.

Both decks request the same generated audio session ID. Equalizer levels map to device bands within hardware limits. BassBoost and Virtualizer are optional. Unsupported effects fail independently.

## Device checks

Scan audio with and without artwork. Verify contrast, scrub position, timestamps, navigation insets, favorites, duplicate queue edits and shuffle. Confirm playback history after background transitions and process restart. Check lock screen controls, Bluetooth and headset disconnection.

## Android updates

APK and recording downloads share a Material linear indicator and localized decimal megabyte counts. The updater uses the final HTTP content length or the selected release asset size. Without either, it shows received bytes in decimal megabytes with an indeterminate bar. Manifest transfers do not contribute to APK progress.

Local builds default to 0.1.0 (1). Main and master pushes and manual runs publish OpenFy.apk and update-manifest.json starting at v0.1.0. Each run increments the latest patch and uses the workflow run number as versionCode.

Each online launch checks GitHub immediately. Cached release metadata supplies the badge while the request runs. The verified APK stays in cache during the permission flow. A pending preference lets the activity resume installation after access is granted. Manual checks remain available. Confirmed downloads prefer OpenFy.apk, follow allowlisted HTTPS redirects and verify any manifest SHA-256 before FileProvider shares the APK with Android. Manifest errors or mismatches block installation.

Set OPENFY_KEYSTORE_BASE64, OPENFY_KEYSTORE_PASSWORD, OPENFY_KEY_ALIAS and OPENFY_KEY_PASSWORD as CI secrets for signed releases. Gradle receives OPENFY_KEYSTORE_PATH for the decoded file. Missing secrets select debug builds. In-place upgrades require the same certificate across runs.

## Collections and sources

Library groups local tracks by album and album artist, or by artist. Playlist details resolve ordered IDs including duplicates. The controller cycles through off, all and one. Downward overscroll dismisses Now Playing.

Register MusicSourceProvider implementations in musicSources. Internet Archive searches weekly Netlabels releases and checks CC0 again in item metadata before listing public MP3 files. Preview uses a temporary player while local playback is paused. Sources displays received and expected decimal megabytes with the percentage calculated from byte counts. Downloads stage in cache, verify byte count and publish through MediaStore in Music or a selected Music subfolder on Android 11+. Older versions use app storage. The library scans the saved file and refreshes SQLite results.

Verify preview interruption, transfer failure, duplicate names, folder access and playback after a restart on a device.

## Display and offline preferences

Private display preferences persist the selected primary color, AMOLED surfaces and offline mode. The activity restores network access policy before composing the library. Offline mode removes source previews and blocks source and update requests. Switching offline disconnects registered HTTP transfers.

## Artist information, lyrics and storage

Track titles and artist names share the row playback action. Only full-screen Now Playing links the artist name and menu action to the library profile, dismissing expanded playback. Online profiles send the artist name through NetworkAccess to Deezer for an exact name match and Wikipedia for an introductory extract. English and French extracts persist separately in private preferences. Coil reads local portraits keyed by artist name and uses them when cover decoding fails. Profiles show gradient initials until a photo loads.

Now Playing reads a sibling file with the same base name and .lrc extension on the IO dispatcher. Each timestamp becomes a sorted millisecond cue. The player position drives highlighting and scrolling after seeks and transitions. Scoped storage may deny access to adjacent text files.

Storage totals include scanner artwork, portraits, Coil disk entries, library.db and its sidecars, and accessible files recorded at download completion since tracking began. Image cleanup targets hash-named covers, portraits and Coil caches. Rescan to restore extracted covers. The snackbar reports the measured disk size difference.

## Catalog extensions and library navigation

Settings groups expand vertically. Album credits display artist names as plain text. Lists above 20 tracks map right-edge drag positions to queue indices, accounting for the detail header.

GitHub Extensions accepts owner/repository and reads openfy.json from HEAD over HTTPS without redirects. A definition such as `{"license":"CC0-1.0","genre":"ambient"}` is limited to 4096 bytes and one to three alphanumeric words for the genre. Only the repository and filter persist. Sources applies the filter to the built-in Archive query. Archive controls licensing and download URLs.

The media service creates native effects only for enabled, positive sessions. Session callbacks and deck handoffs recheck the active ID. Check OpenFyFX logs for missing sessions and unsupported effects.

## Library display and playback gestures

The activity registers the accelerometer with the connected controller while started and shake skip is enabled. The audio preference defaults to off. Two acceleration peaks separated by a dip trigger a skip during active playback with a next item. A 1.5 second cooldown limits repeats.

Browsing and search keep the first row for each trimmed, lowercased title and artist with matching duration in milliseconds. Unknown durations retain individual IDs. Playlists and current playback resolve the complete index.

Online artwork refresh runs in the library view model on Dispatchers.IO. It rescans files with missing covers and requests new Deezer portraits for distinct track and album artist names. Existing portraits survive failed downloads. A revision invalidates Compose image views after refresh. Offline mode disables the action.

## Folders, smart playlists and normalization

The Folders chip uses full parent paths from the complete index, including duplicate recordings. CollectionBrowser shares track selection and queue playback across folders and playlists. Smart lists use the last 30 days of first indexing, SQLite favorites and zero lifetime plays. Legacy tracks acquire an indexing date and ReplayGain tags on rescan.

The optional playback switch reads track gain in dB from MediaItem extras. Each deck uses its own gain before the fade multiplier. Gain is limited to -24 through +6 dB with a -6 dB preamp and a unity ceiling. Untagged audio receives the preamp alone.

## Portable library backup

Storage uses CreateDocument and OpenDocument for a ZIP containing library.db and history.json. MusicLibrary.snapshot and restore serialize database access. Restore requires confirmation, stages bounded entries in private cache, validates history and imports SQLite rows transactionally before committing playback preferences. These stores have separate commits. Audio, artwork and settings are excluded. Existing paths must still resolve. Check damaged archives, cancellation, playback across transitions and restore after restart on hardware.
