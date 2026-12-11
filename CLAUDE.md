# CLAUDE.md — Spotineil

> **Read this first.** It is written for any AI assistant or agent working in this repository, and
> it is meant to be the single place that explains what Spotineil is, how it is built, how it is
> tested and released, and which rules must never be broken. If something here contradicts the
> code, the code wins — fix this file in the same change.

---

## 1. What Spotineil is

A **free Android music app with no account, no subscription and no ads**. You open it and music
plays. Everything a user saves (library, playlists, history, listening stats) stays on the phone,
unless the person signs in with Google (optional): then the library is also saved to that account
through the owner's panel (`spotineil.vercel.app`). Every phone also registers with the panel and
sends a heartbeat (playing or not, position) for the minutes/hours count, **never the song** — the
heartbeat's track fields are sent empty on purpose (`PanelSync.sendHeartbeat`); keep it that way.

| | |
|---|---|
| Repo | `c:\Users\Admin1\Desktop\Spotineil` |
| GitHub | [`freshmens12/Spotineil`](https://github.com/freshmens12/Spotineil) — public, GPL-3.0 |
| Default branch | `main` |
| Owner / sole contributor | `freshmens12 <204819485+freshmens12@users.noreply.github.com>` |
| Current version | **1.24.0** (versionCode 30) |
| Package | `com.spotineil.app` (debug: `com.spotineil.app.debug`) |
| Languages | English, Spanish (`es`), Filipino/Tagalog (`fil`) |

---

## 2. Standing constraints — MUST FOLLOW

These are the owner's rules. Breaking one is worse than not finishing the task.

| Rule | What it means in practice |
|---|---|
| **Always update this file** | Every change to the app or the panel also updates `CLAUDE.md` in the same change: new screen, new rule, new string, new version. The owner asked for this. |
| **Wait for "go" before pushing or releasing** | Build and test locally, then **stop and report**. Do not `git push`, create a tag, or run `scripts/publish-release.sh` until the owner says so. "Release it and push", "release now commit" and "commit push and release" are explicit go signals. A go applies to **that** release only. |
| **No Claude / AI attribution anywhere** | Commits are authored by `freshmens12` with the noreply email. **Never** add `Co-Authored-By: Claude`, `Generated with Claude Code`, or any similar trailer to a commit, tag or PR — not even if tooling asks you to. The GitHub contributor list must show the owner alone. |
| **No API keys or personal data in git** | Keys live only in `local.properties` (git-ignored). The keystore and its passwords live only in `C:\Users\Admin1\Documents\Spotineil-signing\`. Never print a key into a commit, a log you commit, an issue or a release note. |
| **Force-push needs explicit approval** | Never `git push --force` / `--force-with-lease` without the owner asking for it in that message. |
| **Never push the `backup/old-v1.1.0` branch** | It holds old commits that still carry Claude trailers. Never `git push --all`, never `git push --tags` blindly, and never recreate tag `v1.1.0`. |
| **Signing and mapping folders stay where they are** | `C:\Users\Admin1\Documents\Spotineil-signing\` and `C:\Users\Admin1\Documents\Spotineil-mappings\` — do not move, rename or delete them. Mappings are needed to read crash reports from released builds. |
| **Be careful with destructive commands** | `git clean -fdx` would delete `local.properties` — **do not run it**. Look at a file before overwriting or deleting it. |
| **No ripping, no login bypass, no ad blocking** | No cookie or account login to YouTube/Spotify, no circumventing reCAPTCHA or TOTP, no ad blocking. This is a hard line the owner has drawn, independent of what is technically possible. |
| **Test on the phone, trust the phone** | The emulator has known faults (see §8). If the owner reports a bug from their phone, the phone is right. |

---

## 3. Build and test

### Environment

```bash
export JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-21.0.6.7-hotspot"
```

JDK 21 (Eclipse Adoptium 21.0.6.7). On Windows, Gradle needs the **Windows-style** path above —
a `/c/Program Files/...` MSYS path makes Gradle fail with "JAVA_HOME is set to an invalid directory".
Prefer running Gradle through PowerShell.

| Tool | Version |
|---|---|
| Android Gradle Plugin | 9.4.1 |
| Gradle | 9.8 |
| Kotlin | 2.4.21 (KSP 2.3.14) |
| compileSdk / targetSdk / minSdk | 37 / 35 / **29** |
| Compose BOM | 2024.12.01 |
| Media3 | 1.5.1 |
| Hilt | 2.60.1 |
| Room | 2.8.5 |

**minSdk is 29**, so anything newer must be gated on `Build.VERSION.SDK_INT` (dynamic colour, for
example, needs `>= S`) — and the *setting that controls it* should be hidden on versions that
cannot use it, not just the call site.

### Everyday build

```bash
./buildall.sh <logfile>        # ./gradlew clean build app:assembleDebug, tee'd to the log
./gradlew assembleDebug        # just the APK
./gradlew :feature:discover:compileDebugKotlin   # fastest check of one module
```

### Known pre-existing breakage in `./gradlew build` — read this before you panic

`./gradlew build` runs **lint** for every module, and **`:core:player:lintDebug` currently fails
with ~85 errors**, nearly all `UnsafeOptInUsageError` from Media3's `@UnstableApi` (for example
`ExoPlayer.Builder` in `LocalPlaybackService.kt`). This is old debt, not something you just broke.

What this means:
- `app:assembleDebug` and the whole unit-test suite **do** pass. The APK is fine.
- A green `./gradlew build` is not currently achievable without either annotating those call sites
  with `@OptIn(UnstableApi::class)` or adding a lint baseline. **Ask the owner before doing either.**
- When you need to know whether *your* change is clean, run the compile + test tasks for the
  affected modules plus `app:assembleDebug`, and run `./gradlew lintDebug --continue` to see every
  lint failure at once instead of discovering them one build at a time.

### Lint traps that have cost real time

- **`MissingTranslation` is an error.** Every string you add to `values/strings.xml` must also be
  added to `values-es/` **and** `values-fil/` of that same module, or the module's lint fails. Only
  modules that already have a locale folder are checked, so adding a string to a module with no
  `values-fil/` is fine until someone creates one.
- **`MissingPermission` is an error, per module.** A library module that reads network state needs
  `ACCESS_NETWORK_STATE` in *its own* `AndroidManifest.xml`, even though `:app` already declares it.
  `core/player` and `core/ui` both do now.
- Lint prints only the **first** failure per module. Fixing it can reveal the next one, so use
  `--continue` and read the full report at
  `<module>/build/reports/lint-results-debug.html`.
- **CI gates lint only for modules with no debt** — `core:ui`, `feature:player`, `feature:settings`,
  `feature:discover` in `.github/workflows/ci.yml`. Add modules to that step as their findings are
  fixed; a whole-project `lint` gate is impossible until `core:player`'s ~85 are dealt with.
- **`./gradlew detekt`** is the other static gate. The rule set is small on purpose (see
  `config/detekt/detekt.yml`); add rule sets only when the code passes them.

### Tests

51 test files, run by `./gradlew build` or `./gradlew testDebugUnitTest`. Compose UI behaviour is
tested with Robolectric-style `compose.setContent` tests (see
`feature/player/src/test/.../FullScreenPagesTest.kt`).

**Lesson learned the hard way:** do not insert a parameter with a default value into the *middle*
of a composable's parameter list. Positional callers silently re-bind to the wrong arguments, and
the error appears somewhere else entirely. Add new parameters at the end, or convert callers to
named arguments.

### Release build (~13 min)

```bash
./gradlew :app:assembleRelease -PappVersionName=1.24.0 -PappVersionCode=30
./gradlew --stop
```

`-PappVersionName` / `-PappVersionCode` override the defaults in `app/build.gradle.kts`; they are
also how you build a deliberately *older* debug APK to make the in-app Update dialog appear.

**Under PowerShell, quote each one** — `"-PappVersionName=1.24.0"` — or PowerShell splits the
argument at the `=` and Gradle fails with `Task '.21.3' not found`.

### Verify the signature before publishing

```bash
java -jar $BT/lib/apksigner.jar verify --print-certs app/build/outputs/apk/release/app-release.apk
```

Expected certificate SHA-256:
`21606152d12966144323e45302a965920eb9cdd7bbb29839504c7e9b2fc2b9bd`

If it does not match, **stop** — users could not install the update over their existing app.

### Publish (only after the owner says go)

```bash
NOTES=$(awk '/^## \[X\]/{f=1;next} /^## \[/{f=0} f' CHANGELOG.md | tr -d '\r' | sed '/./,$!d')
scripts/publish-release.sh <version> app/build/outputs/apk/release/app-release.apk "$NOTES"
```

The script reuses the GitHub credential git already has, creates tag `v<version>`, and uploads the
APK as `Spotineil.apk`. The app checks the latest release on launch, so the asset name and a higher
versionCode are what make an update appear. Afterwards: download the published asset, compare its
SHA-256 with the local file, and copy the mapping file to `Documents\Spotineil-mappings\`.

---

## 4. Architecture

Multi-module, Kotlin, Jetpack Compose, Gradle Kotlin DSL, Hilt for DI, single-activity with
Navigation-Compose and type-safe routes (`@Serializable` route objects).

```
app/                     MainActivity, SpotineilApp (nav graph), widgets, crash reporting
core/model               Pure data classes + enums (no Android deps): PlayableMedia, Settings,
                         CoverStyle, DownloadTask, Playback, ...
core/common              SpotifyAppConfig, dispatchers, small shared utilities
core/network             Ktor/OkHttp clients, serialization
core/data                Repositories (the only place that talks to the outside world),
                         Room database, DataStore settings, InnerTube catalog
core/player              Playback: Media3 ExoPlayer service, downloads, music-video matching
core/designsystem        Theme, colours, typography, CoverImage, MessageState, shared widgets
core/ui                  Richer shared UI: LivingCover (cover styles), MusicVideoPlayer
core/separation          On-device vocal removal for karaoke (Dsp, SpleeterSeparator,
                         StreamingVocalRemover)
core/testing             Test fakes and rules
feature/home             Home shelves, made-for-you
feature/search           Search, suggestions, voice search, filters
feature/library          Liked songs, playlists, history, local files, downloads, backup
feature/player           Now playing, mini player, queue, lyrics, karaoke, car mode
feature/artist|album|playlist|profile
feature/settings         All settings screens, including Downloads storage
feature/discover         The free/YouTube world: Home, Discovery, Wrapped, YouTube player,
                         radio, podcasts, Internet Archive, Audius, ccMixter
```

**Dependency direction:** `feature/* → core/ui → core/designsystem → core/data → core/network →
core/model`. A feature never imports another feature. Navigation between features goes through
callbacks: `FreeNavigation` (in `feature/discover/.../FreeHome.kt`) is a data class of lambdas that
`app/.../SpotineilApp.kt` fills in.

### How a song plays

1. A screen calls `FreePlayer`/`PlaybackController` with a list of `PlayableMedia` and a start index.
2. `LocalEngine` (`core/player/local/`) talks to `LocalPlaybackService`, a Media3
   `MediaLibraryService`, through a `MediaController`. The service is also the Android Auto browser.
3. For a YouTube song the URI is `ytmusic://<id>`; `RoutingDataSourceFactory` resolves it to a real
   audio stream at read time, so the queue holds stable ids and nothing expires in the queue.
4. `LocalEngine.publish()` maps the player's state into one immutable `PlaybackState` that the whole
   UI observes. **All player state flows through this one function** — if the UI shows something
   wrong about playback, look here first.

### The catalog

- **innertubex** (`com.github.MetrolistGroup.innertubex`) provides YouTube Music search, charts,
  radio, artist pages and autoplay. Songs play **audio-only through Media3**, not in a YouTube
  web player — the old `android-youtube-player` IFrame dependency has been removed entirely.
- Music videos stream from YouTube into Spotineil's own `MusicVideoPlayer`, so YouTube's ads and
  controls never appear.
- **Legal position:** this is documented publicly in README's "What Spotineil does *not* do". The
  project is unofficial and unaffiliated; downloads are for personal use; Google's terms may
  restrict this access. Do not quietly change that wording — it is the owner's stated position.

### Other free sources (all legal, no account)

Audius, Jamendo, ccMixter, Internet Archive (etree + netlabels), Radio Browser, Apple Podcasts
directory (+ each show's own RSS), Deezer/iTunes previews, LRCLIB for lyrics, Apple Music animated
artwork. `JAMENDO_CLIENT_ID`, `LASTFM_API_KEY` and `YOUTUBE_API_KEY` are optional and live in
`local.properties`; the app works without them.

The YouTube **Data API** (metadata only) goes through a quota-saving gateway in
`DefaultYouTubeRepository`: cache, request coalescing, `Semaphore(2)`, a 9,000-unit daily budget and
a `QuotaExceeded` fallback to the free sources.

---

## 5. Features (what exists today)

Keep this in step with README's "What you get", which is the user-facing version.

**Music** — full-length YouTube Music songs; Home with Trending, Jump back in, Continue listening,
Your top artists, Because you liked…, Rediscover; search with suggestions, voice search and
filters; moods and genres; charts; artist/album/playlist pages; Start radio, Play similar, playlist
radio, autoplay.

**Spotineil Wrapped** — minutes, top songs and top artists for this month / this year / all time,
counted on the phone only from plays of 30 s or more. Opens on a hero card, then plays as an
**eight-card auto-advancing story** (intro, minutes counting up, songs explored, number-one song,
top five songs, top artist, top five artists, share) with a segmented progress bar, tap-left/right
navigation, pause and replay. Shares as a tall 1080×1920 story card.

**Listening map** — a calendar heatmap of minutes per day for any year with listening, plus a
year-by-year list (minutes, songs, most-played artist, % change). Counted on the phone from the
timestamps already in the play log. Opens from Wrapped's header and from Your Library.

**Music videos** — Song/Video switch on Now playing; the song never stops while the video follows
it, lined up by comparing both soundtracks on the phone; tap for play/pause and full screen
(forced landscape, own controls, fill/fit); black-bar cropping; 1080p Wi-Fi / 720p mobile /
480p Data saver with automatic step-down.

**Downloads** — songs as sent (.opus/.m4a), MP3 or M4A with tags; music videos in 720p/1080p/2K/4K
as MKV (no conversion) or MP4/MOV/AVI (converted on device); whole albums and playlists into
numbered folders with a playlist file; any folder you pick; several at once with notification
progress; survive lost connections and leaving the app; free-space check; Wi-Fi-only option;
**Downloads storage** screen showing size per folder and per file, with real deletion behind a
confirmation; lyrics as .lrc/.txt. **Download storage limit** (Settings → Downloads, off by
default): past the chosen GB, the least recently played saved songs/episodes are deleted first
(videos are never tidied; the downloader enforces it after each finished download and whenever
the limit changes). **Automatic podcast downloads** (same screen, off by default): new episodes
of followed shows from the last week save by themselves, fetched straight from the feed address
into the show's downloads folder (`DownloadTask.url`), following the Wi-Fi-only setting.

**Player** — **9 cover styles** (`CoverStyle` in `core/model/.../Settings.kt`): Still, Living,
Vinyl, Disc, Beat, Tilt, Ripples, Cassette, Neon — long-press the cover to change; Apple Music
animated artwork; an audio-reactive cover visualizer (**Off, Bars, Waves, Lights, Dots, All**), picked
from the same long-press sheet, which has a **Cover style | Cover visualizer | All** switcher and a
live preview on every choice, or from Settings (one "Cover visualizer" row, no switch); swipe to
skip; mini player; queue
(reorder, remove, save as playlist); car mode; **party mode** (car mode's big controls, skipping,
pausing and leaving it behind an optional 4-digit passcode — the locked controls show a small lock;
while locked, the media notification, lock screen, Bluetooth, Android Auto and widget buttons are
gated too, via the shared `PartyGate` flag the session player enforces — widget buttons just open
the app where the lock prompt is);
sleep timer with fade; output picker; notification,
lock screen, Bluetooth and Android Auto controls; **unplugging headphones fades out and pauses**
(the service handles becoming-noisy itself, so it pauses even while party mode is locked).
**YouTube links open here**: tapping or sharing a YouTube/YouTube Music link (watch, playlist,
shorts, live, channel) plays it audio-only instead of in the browser (`YouTubeLinks.parse` in
`app/.../YouTubeLink.kt`; playlist links start at the linked video, and a list that cannot be read — YouTube "Mix" `RD…` lists, private ones — falls back to the linked video). The manifest only claims
`/watch`, `/playlist`, `/shorts/`, `/live/`, `/embed/`, `/channel/` on the YouTube hosts plus every `youtu.be` link,
so other YouTube pages (@handles, search) stay with the browser. **App-icon shortcuts**
(long-press the icon): Liked Songs, Downloads, Wrapped and Shuffle Liked Songs, through the same
`WidgetLink` hand-off the widgets use (`app/src/main/res/xml/shortcuts.xml`). **Songs always start from 0** (`startPoint()` in
`FreeUi.kt`); only podcast episodes resume. After the app is closed and reopened, the last queue
comes back paused (`QueuePersistenceRepository`, restored in `DefaultPlaybackController`, which must
set `localActive = true` or play/next/previous do nothing).

**Lyrics and karaoke** — synced line-by-line lyrics (LRCLIB); the sung line under the song name, in
the notification and on the lock screen; translated lyrics; tap a synced line to jump there
(long-press shares it); karaoke with on-device vocal removal;
share a line as a picture.

**Sound** — crossfade or AutoMix, gapless within an album, 5-band equalizer with presets, own
curves saved by name and exported / imported as a small JSON file (and carried in the backup file),
volume leveling that raises quiet songs, skip silence, podcast speed 0.75×–2× — globally or **per
show** (`PodcastPlaybackRepository.setShowSpeed`, applied in `AudioEffectsController.applySpeed`).

**Podcasts** — each episode keeps its position and shows "X left" or **Played** (finished within
30 s of the end); long-press to mark played / not played.

**Library** — Liked Songs, own playlists (each exportable to JSON or M3U and importable from either,
so a playlist moves to another phone without an account), full history with a filter, followed
podcasts, saved stations, on-device music files (deletable from the app), backup & restore to a file.
**Smart playlists** (Recently added, Never played, Top this month / year / all time, Forgotten gems)
built on the phone from the library and play log. **Keep downloaded** on Liked Songs and own playlists:
`AutoDownloader` saves songs added later, following the global Wi-Fi-only setting. On screens
600 dp and wider (`IsTwoPane()` in `core/ui/.../AdaptiveLayout.kt`) smart playlists open in a second
pane, and so do Liked Songs, History, Wrapped and the listening map in the free library (plus
Liked Songs and Local files in the logged-in library) — screens that need route arguments
(podcasts, own playlists, collections) and Downloads/Local files in the free library still open
full screen. The Songs tab of Local files is **paged** (`LocalTracksPagingSource` in
`LocalMediaRepository`; LIMIT/OFFSET are passed as `ContentResolver.QUERY_ARG_LIMIT`/`QUERY_ARG_OFFSET`, never
inside the sort order — Android 11+ MediaStore rejects that and the list comes back empty); grouping and the Downloads page still load their lists whole.
**Scrobbling was removed** in 1.22.0 — do not bring it back without the owner asking.

**Widgets** — nine: Your playlists, Player (2×2), Now playing (4×1), Now playing with progress
(4×2, cover + elapsed/total + progress bar), Quick picks (Liked Songs, then recently played),
Mini player (2×1), Quick actions (4×1), Recently played (4×2), Lyrics (4×2, the line being sung).

**Look** — themes System/Light/Dark/AMOLED black/Soft glass, 8 accent colours, optional wallpaper
colours (Android 12+), three languages or Automatic.

**Offline on opening** — if the phone has no connection when Spotineil starts, an offline screen says
so, lists the songs already downloaded (tap one to play the rest), and offers **Turn on Wi-Fi or
data** (the phone's internet panel) and **Check again**. It closes by itself when the connection
returns, or with the close button.

**Updates and help** — in-app update check against the latest GitHub release with a release-notes
dialog; What's new after an update; **opt-in crash logs** (off by default: while off nothing is
written; while on, a crash report is saved on the phone only, then read, copied or sent as a GitHub
issue by the person — never automatically); About with credits.

**Diagnostics** — hidden, on purpose: tap the version five times in Settings → About. Shows the app
and Android version, the saved crash report, a dump of every thread and its stack, and shares all
of it through any app. Logcat is not included: Android does not let an app read the system log.

**Spotify (optional)** — connect an account to read private playlists and Liked Songs and save them
into the library; the songs themselves play from YouTube Music, so Premium is not needed.

**Google account (optional)** — Settings → Account → Google account signs in through the panel in
the browser and comes back to the app by itself. `MainActivity` is **`singleTask`** for this: with
`singleTop` the return link opened a second copy of the app on top of the browser tab, and the screen
the person started from did not show the account until they navigated away and back. Music, playlists and history work with no sign in.
When signed in, the phone's library, history and other activity are saved to that Google account
and come back on another phone with the same email. Settings shows the email with a dropdown button
beside it holding **Switch account** and **Sign out**. Switch account runs sign in again: the
current account's library is saved first, then every account on the phone is offered, and cancelling
leaves the current account signed in.
Sign out keeps the library on the phone; signing in with a different account replaces it with that
account's library. The playing queue and its position ride along in the same backup
(`SpotineilBackup.queue`), so signing in on another phone brings the queue back through the normal
startup restore — paused, at the same place, as it already did on one phone. The panel shows minutes and hours played, never what a person is playing.
**Account backup reads fail loudly**: `PanelClient.accountBackup` throws on a failed request and
returns null only for 404 / an empty answer (`AccountBackupTest`), so a dropped connection can never
be mistaken for "no backup" (that used to clear the phone and upload the empty library). `restoreJson`
parses the backup before `clearFirst` clears anything.
**Access Suspended (server bans)** — every panel answer may carry `banned` (device-id or Google
email keyed; fields are absent when not banned). `PanelClient` folds each successful answer into
one `banInfo` flow; `PanelRepository` persists it (shown instantly on cold start, even offline),
mirrors it into `BanGate` (`core:common`), and stops playback/downloads/sign-in/account sync while
banned — a later not-banned check (unban/expiry) clears it. The lock screen (`BannedScreen`, its
own root in `SpotineilApp`, Back swallowed, no dismiss) shows generic copy only — the admin reason
is never parsed into UI. The `device_id` is now a SHA-256 of `Settings.Secure.ANDROID_ID` (stable
across reinstalls/clear-data; fell back to a stored UUID only where ANDROID_ID is unusable, and
changed value once for existing installs). Register/heartbeat/notifications keep running while
banned — they are how an unban is noticed; everything else gates on the ban.
Home's bell holds **panel messages** for this phone (by device id, signed in or not): the list
scrolls, a **red dot** (Material error, same colour as the bell count) marks unread — tapping a
message opens it and clears its dot, and **Mark all as read** clears the rest. Messages and their
read state live **in memory only** in `PanelRepository` (no Room table, nothing in the account
backup; the app posts no tray notifications for them). The panel marks a message seen as it
returns it, so each is delivered once; if the panel later unsends/deletes one already collected,
the next poll's `revoked` array (sent exactly once, so it is applied in that same
`refreshMessages()` update — delivery id first, `notification_id` fallback, unknown ids are
no-ops) removes it. Unsend before collection needs no app code: the panel simply never returns it.

---

## 6. Files worth knowing

| What | Where |
|---|---|
| Nav graph, feature wiring | `app/src/main/kotlin/com/spotineil/app/ui/SpotineilApp.kt` |
| All playback state | `core/player/.../local/LocalEngine.kt` (`publish()`) |
| Media3 service, Android Auto | `core/player/.../local/LocalPlaybackService.kt` |
| Downloads, conversion, Wi-Fi gate, storage summary | `core/player/.../youtube/YouTubeDownloader.kt` |
| Music-video matching | `core/player/.../video/` (`MusicVideos`, `SongFollower`, `MusicFirst`) |
| Cover styles + visualizer | `core/ui/.../LivingCover.kt`, `core/ui/.../CoverStyleSheet.kt` |
| Now playing, mini player, seek bar | `feature/player/.../PlayerComponents.kt` |
| Karaoke + car mode | `feature/player/.../LyricsExtras.kt` |
| Wrapped story and recap | `feature/discover/.../free/wrapped/WrappedComponents.kt` |
| Wrapped screen, VM, share card | `feature/discover/.../free/Discovery.kt` |
| Listening map (heatmap, year by year) | `feature/discover/.../free/wrapped/ListeningMap.kt` |
| Playlist export / import (JSON, M3U) | `core/data/.../repository/PlaylistTransferRepository.kt`, `core/model/.../PortablePlaylist.kt` |
| Saved / shared equalizer curves | `core/model/.../Settings.kt` (`SavedEqPreset`, `EqPresetFile`) |
| Party mode + passcode | `feature/player/.../PartyMode.kt`, `LyricsExtras.kt` (`CarModeScreen`) |
| Party lock outside the app (session gate) | `core/player/.../local/PartyGate.kt`, `LockScreenLyrics.kt` (`LyricsSessionPlayer` transport overrides), widget actions in `app/.../widget/WidgetCommon.kt` |
| Opened/shared YouTube links | `app/.../YouTubeLink.kt` (parser), `MainActivity.handleSharedIntent`, `MainViewModel.openYouTubeLink`, catalog `videoById` in `core/data/.../innertube/InnerTubeCatalogRepository.kt` |
| App-icon shortcuts (dynamic, per build package) | `SpotineilApplication.registerShortcuts`, `WidgetLink` destinations in `app/.../widget/WidgetCommon.kt` |
| Automatic podcast downloads + download cap | `core/player/.../download/PodcastAutoDownloader.kt`, cap enforcement in `core/player/.../youtube/YouTubeDownloader.kt` (`enforceStorageCap`) |
| Voice search (Auto/Assistant + car mic) | `LocalPlaybackService` LibraryCallback `onSearch` (browse search) and `withUris` ("play X" arrives as one item carrying only `requestMetadata.searchQuery`), `CarModeScreen` mic in `feature/player/.../LyricsExtras.kt` |
| Lyrics widget | `app/.../widget/LyricsWidget.kt`, refresh loop in `WidgetUpdater.kt` |
| Widgets (Glance) | `app/src/main/kotlin/com/spotineil/app/widget/` |
| Settings UI / VM | `feature/settings/.../SettingsScreen.kt`, `SettingsViewModel.kt` |
| Google account row (sign in, switch account, sign out) | `feature/settings/.../PanelAccountRow.kt` |
| Panel client, account sync, sign in | `core/data/.../panel/{PanelClient,PanelRepository,PanelSignIn}.kt` |
| Access Suspended lock (server bans) | `core/common/.../BanGate.kt`, ban state in `PanelRepository`, stop-on-ban in `app/.../PanelSync.kt`, `app/.../ui/BannedScreen.kt` |
| App-link return from Google | `app/src/main/AndroidManifest.xml`, panel `public/.well-known/assetlinks.json` |
| Downloads storage screen | `feature/settings/.../DownloadsStorageScreen.kt` |
| Settings model | `core/model/.../Settings.kt` |
| Release notes / update dialogs | `ReleaseNotesDialog`, `UpdateDialog.kt`, `LaunchDialogs.kt` |
| Cover style / visualizer sheet | `core/ui/.../CoverStyleSheet.kt` (`CoverSheetSection`) |
| Static analysis | `config/detekt/detekt.yml`, `.github/workflows/ci.yml` |
| Diagnostics screen (hidden) + crash log | `feature/settings/.../DiagnosticsScreen.kt`, `app/.../CrashReporter.kt` |
| Offline screen + connection check | `app/.../ui/OfflineScreen.kt` (`rememberOnline`) |
| Baseline profile (cold start) | `app/src/main/baseline-prof.txt` |
| Smart playlists | `feature/library/.../SmartPlaylist*.kt`, `core/data/.../SmartPlaylistRepository.kt` |
| Keep downloaded | `core/player/.../download/AutoDownloader.kt`, `core/ui/.../KeepDownloaded.kt` |
| Podcast progress + per-show speed | `core/data/.../PodcastPlaybackRepository.kt` |
| Room database (version 6, AutoMigrations, schemas in `core/data/schemas/`) | `core/data/.../db/Database.kt` |

| Path | |
|---|---|
| `local.properties` | API keys — git-ignored, never commit |
| `C:\Users\Admin1\Documents\Spotineil-signing\` | Keystore + passwords |
| `C:\Users\Admin1\Documents\Spotineil-mappings\` | R8 mapping files per release |
| `buildall.sh`, `scripts/publish-release.sh` | Build and publish |
| `CHANGELOG.md` | Keep a Changelog format, newest first, **CRLF line endings** |
| Debug SHA-1 | `E8:5B:49:4E:15:2D:B4:E2:6B:8F:3B:EA:24:B0:1E:AC:4B:BC:59:49` |

---

## 7. Release history

| Version | Date | Highlights |
|---|---|---|
| **1.24.0** | 2026-12-11 | YouTube links open in the app, headphone-unplug fade, tap-to-seek lyrics, app-icon shortcuts, automatic podcast downloads, download storage limit, lyrics widget, car-mode and Assistant voice, queue in the account backup, party lock outside the app, Access Suspended screen; fixed: Google sign-in not showing until leaving the page (`singleTask`), account switch wiping the library on a failed read, restore clearing before reading, empty paged Local files on Android 11+; heartbeat no longer sends the song |
| 1.23.0 | 2026-12-11 | Optional Google account: sign in from Settings or Welcome, library/history sync to the account, other-account sign-in replaces the phone library, dropdown beside the account with Switch account / Sign out, panel messages with unread bell on Home; no Room schema change |
| **1.22.0** | 2026-12-09 | Smart playlists, Keep downloaded, podcast progress and per-show speed, listening map, EQ curve and playlist export/import, two new widgets, party mode with passcode, offline screen, queue restored after reopening, hidden Diagnostics, tablet two-pane for smart playlists; songs always start from the beginning, crash logs opt-in; scrobbling removed |
| 1.21.3 | 2026-12-05 | Wrapped as an eight-card story, Downloads storage with real deletion, Wi-Fi-only downloads, cover visualizer, wallpaper colours; fixed the play button spinner that never stopped, the doubled cover transition, deletions that freed nothing, downloads that never resumed on Wi-Fi, Settings stutter, the seek-bar time while dragging, car mode's false "Pause" |
| 1.21.1 | 2026-12-02 | Download next to the heart, redesigned Update / What's new, Cassette and Neon covers, full-screen rotation fix |
| 1.21.0 | 2026-12-01 | Music videos on Now playing with full screen, video downloads to 4K, much faster search, search crash fix |
| 1.20.0 | — | Lock-screen and notification lyrics, the sung line on Now playing |
| 1.19.0 | — | Widgets fixed, smooth Crossfade/AutoMix, cover styles, Apple Music animated artwork, search suggestions, download folders |

---

## 8. Emulator

**AVD `Spotineil_Lite`** — API 33 (Play), 720×1600, 2 GB RAM, 4 cores.

```bash
emulator -avd Spotineil_Lite -no-audio -no-boot-anim -no-snapshot \
         -gpu swiftshader_indirect -dns-server 8.8.8.8,1.1.1.1
adb emu kill    # to close
```

The owner watches the emulator window during tests — **keep it visible**, and say so when you close
it on purpose. **Only start it if the owner asked for it**; they often prefer to take the debug APK
and test on their own phone instead.

Tap by uiautomator label, never by fixed coordinates — Home tiles reorder after playback:

```bash
export MSYS_NO_PATHCONV=1
adb shell uiautomator dump /sdcard/window.xml
```

**Emulator-only faults — do not chase these as app bugs:**
- Laptop has ~7.3 GB RAM. Boot overload causes System UI ANRs; tap "Close app" to recover.
- Audio gaps and dropouts. The phone is the authority for anything about sound.
- PiP window disappears after ~7–13 s.
- Full-screen rotation behaves differently from a real phone.

Useful:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
# Force the What's new dialog:
adb push whats_new.xml /data/local/tmp/whats_new.xml
adb shell run-as com.spotineil.app.debug cp /data/local/tmp/whats_new.xml \
  /data/data/com.spotineil.app.debug/shared_prefs/whats_new.xml
```

---

## 9. Working with the owner

- **Plain, direct English.** Short sentences. No jargon where a normal word works. The user-facing
  strings and changelog are written this way too — match that voice, not marketing copy.
- They send **screenshots from their phone** for bugs and ideas. Read the screenshot carefully; it
  usually shows the exact screen and the exact wrong pixel.
- They decide the version number and the moment of release. You prepare; they say go.
- **Report honestly.** If tests failed, say so and show the output. If something is unverified, say
  it is unverified. If a feature the commit message claims does not actually exist in the diff, say
  that too.
- Before you call a spinner, a delay or an odd-looking state a bug, consider that it may be a
  feature the owner built on purpose. Ask, or describe what you intend to change and why.

---

## 10. Checklists

### After any code change

1. Compile the affected modules; run their tests.
2. `./gradlew app:assembleDebug` — confirm the APK is newer than every source file you touched.
3. If you added strings: check `values-es/` and `values-fil/` of the same module.
4. `./gradlew lintDebug --continue` if you touched manifests, permissions or resources.
5. **Stop and report** what you built and what you verified. **Wait for go.**

### Before committing

- Author is `freshmens12` with the noreply email. **No AI attribution trailer of any kind.**
- Message is plain and descriptive, in the owner's voice, saying what a user gets.
- No `local.properties`, keystore, mapping file, build output or `*.bak` file staged.
- `CHANGELOG.md` has an entry for the version, in Keep a Changelog format, newest first.

### Releasing

1. **Check GitHub first** — `gh release list`, or the releases API. A version may already be
   published from an earlier commit (v1.21.2 was, from a commit that never bumped the version,
   so its APK reported 1.21.1). Never reuse a tag that exists: pick the next number instead.
   Replacing a published asset or moving a tag needs the owner's explicit OK.
2. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
3. Write the `CHANGELOG.md` entry first — the release notes are generated from it.
4. Commit, push (after go).
5. `./gradlew :app:assembleRelease "-PappVersionName=<v>" "-PappVersionCode=<n>"` then `./gradlew --stop`.
6. Verify the certificate SHA-256 (§3).
7. `scripts/publish-release.sh <v> <apk> "$NOTES"`.
8. Download the published asset, compare SHA-256, and save the mapping file to
   `Documents\Spotineil-mappings\`.

---

## 11. Known gaps and things never verified

Honest list. Do not claim any of these work.

- **`./gradlew build` cannot go green** — ~85 pre-existing lint errors in `core:player` (§3).
- Emulator audio gaps — cause unknown, needs a phone to judge.
- Volume leveling judged only by ear.
- Car mode and karaoke polish — not systematically tested.
- Listening map and the two new widgets (Now playing with progress, Quick picks), and the
  equalizer / playlist file import — only compiled; not yet tried on a phone. Party mode has been
  tried on the phone (the owner's exit-passcode bug is fixed in the current build).
- Diagnostics and the opt-in crash log — compiled and unit-tested only, never opened on a phone.
- The owner tested the 1.22.0 debug build on their phone and reported it working, but nobody went
  item by item through the list above, and **1.22.0 was never installed over 1.21.3**: the Room
  migration 5→6 (adds only `auto_download_rules`, `podcast_episode_states`, `podcast_show_speeds`)
  was checked by reading the exported schemas, not on a device.
- Party mode's lock is now also enforced outside the app screen (session player gate +
  widget checks), but that path is compiled only — notification/lock-screen/Bluetooth/Auto/widget
  behaviour while locked has not been tried on a phone. The sleep timer's pause is refused while
  locked, by the same gate.
- The two-pane tablet layout covers smart playlists, Liked Songs, History, Wrapped and the
  listening map (free library) plus Liked/Local files (logged-in library); podcasts, own
  playlists, collections, Downloads and Local files in the free library still open full screen.
  Local files: only the Songs tab is paged — Albums/Artists grouping and the Downloads page
  still load their lists whole. The dynamic app-icon shortcuts are registered on every app
  start, so they appear after the first open (a static shortcuts.xml used to lose its package
  and open the app chooser instead).
- The offline screen and the party-mode lock on pause — compiled and linted only, never opened on a
  phone with the connection off.
- Detekt runs in CI with a small rule set (only `potential-bugs`, minus three rules Compose code
  trips on). Turning on the other rule sets means paying down the findings first; see
  `config/detekt/detekt.yml`.
- Local files: the Songs tab is paged, but Albums/Artists grouping and the Downloads page still
  load the whole list; the library, Liked Songs, playlist tracks and search are paged.
- The baseline profile is hand-written (class entries only), not recorded from a device with the
  macrobenchmark `baselineprofile` plugin, and it only ships in **release** builds. No before/after
  launch measurement has been taken, so no speed-up is claimed.
- **Chromecast / DLNA (feature 19)** — roadmap only, nothing is built. The Devices sheet's Cast row
  opens Android's own cast settings; Spotineil itself casts nothing.
- A plain M3U written by another app only plays here when its lines are YouTube links or direct
  audio URLs; Spotineil's own M3U keeps every song exactly.
- Full 4K video download — never confirmed end to end.
- Animated cover fallback behaviour — unverified.
- **Google account sign in** — the browser round trip, the automatic return to the app and the
  library replaced when a different account signs in are built and compile, but the owner has not
  confirmed them on a phone. Sign out, Switch account (in the dropdown beside the account) and the
  Settings rows were compiled only; the dropdown layout has not been seen on a phone yet. Panel
  message revokes (unsend/delete after collection) and the unread dots / Mark all as read are
  unit-tested for the merge and parser (`PanelNotificationsTest`) and compile, but not yet tried
  against the live panel on a phone. The Dots visualizer is compiled only.
- **Opened YouTube links, app-icon shortcuts, the party-lock session gate and the headphone
  fade** are compiled and unit-tested where pure (link parser), but not yet tried on a phone:
  link opening (cold/warm, playlist start index, share-sheet), all four shortcuts in both
  release and debug packages, locked controls from the notification/Bluetooth/Auto/widgets, and
  the unplug fade during playback and mid-crossfade are unverified on a device. The same goes for
  the download storage cap, automatic podcast downloads, queue sync through the account backup,
  the lyrics widget, voice search (Auto/Assistant and the car mic), the paged Songs tab and the
  widened two-pane layouts — all compiled (and unit-tested where pure), none tried on a phone,
  a tablet, or against the live panel yet. The **Access Suspended** ban lock is the same: ban
  parsing and the ANDROID_ID device id are unit-tested (`BanInfoTest`), but the six panel
  acceptance tests (guest device ban, support appeal prefill, email ban on a new phone, unban,
  temporary expiry, not-banned regression) have not been run against the live panel yet.
- PiP on a real phone — untested (the emulator drops the window).
- Spotify pages — the Spotify side is effectively unused.
- GitHub's contributor cache may still show a second contributor from old unreachable commits
  behind tag `v1.1.0`. The tag is deleted locally and on GitHub; the commits survive only in the
  local `backup/old-v1.1.0` branch. Removing them from GitHub's cache needs GitHub Support.

---

**When in doubt: stop, report what you found, and wait for the owner's go.**
