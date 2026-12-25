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
| Current version | **1.29.0** (versionCode 37) |
| Package | `com.spotineil.app` (debug: `com.spotineil.app.debug`) |
| Languages | English, Spanish (`es`), Filipino/Tagalog (`fil`), Portuguese (`pt`, machine draft) |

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
| **Clean build leftovers after a build** | Disk space is tight. Once a build is finished and its APK handed off, run `./gradlew --stop`, then delete **generated output only**: every module's `build/`, the project `.gradle/` and `.kotlin/`, and in `%USERPROFILE%\.gradle\` the old Gradle-version caches (`caches\<old version>`), `caches\build-cache-1`, the `daemon\` logs, `jdks\*.zip*` leftovers, and wrapper dists that are not the current version. A clean tree is ~65 MB. The first build after a cleanup recompiles everything and is slower — expected. **Never** delete sources, `.git`, `local.properties`, the current-version cache (`caches\9.8*`, `modules-2`) or the current wrapper dist, and never touch the signing or mappings folders. Spotineil's panel repo (`Desktop\spotineil-web`) cleans the same way: `.next\` is generated output. |
| **No ripping, no login bypass, no ad blocking** | No cookie or account login to YouTube/Spotify, no circumventing reCAPTCHA or TOTP, no ad blocking. This is a hard line the owner has drawn, independent of what is technically possible. |
| **Test on the phone, trust the phone** | The emulator has known faults (see §8). If the owner reports a bug from their phone, the phone is right. |
| **Test every debug build on the emulator before hand-off** | No debug APK goes to the Desktop until it has been installed on `Spotineil_Lite`, launched, and walked through the screens the change touches, with logcat checked for crashes (`FATAL`, `AndroidRuntime`, `MWV`). Fix what the emulator finds, rebuild, and re-test before copying the APK over. Say plainly what the emulator cannot judge (sound, true video smoothness/sync, PiP, real rotation — §8); the phone is still the authority for those. Unit tests passing is not a substitute for opening the app. |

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

After every debug build, copy the APK to **`C:\Users\Admin1\Desktop\Spotineil-debug.apk`**. The
owner installs from the Desktop and expects the current debug build there every time.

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
./gradlew :app:assembleRelease -PappVersionName=1.26.2 -PappVersionCode=34
./gradlew --stop
```

`-PappVersionName` / `-PappVersionCode` override the defaults in `app/build.gradle.kts`; they are
also how you build a deliberately *older* debug APK to make the in-app Update dialog appear.

**Under PowerShell, quote each one** — `"-PappVersionName=1.26.2"` — or PowerShell splits the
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
- **The locale must be one YouTube Music accepts.** Android reports tags like `en-PH`, `en-CA`,
  `ar-SA` or a country it does not serve (`CN`, `MO`, `IR`), and YouTube Music answers those with
  HTTP 400 for every request — search, Home, charts and artist pages all fail. `youtubeLocale()`
  in `YouTubeLocaleSupport.kt` reduces the phone's language to a base tag YouTube has an interface
  for and its country to one of the regions YouTube Music serves (otherwise English (US)), and
  `DefaultInnerTubeCatalogRepository.retry()` switches the client to English (US) once and retries
  if a request is still refused. Do not pass `Locale.getDefault().toLanguageTag()` straight into
  `YouTubeLocale` again.
- `InnerTubeErrors.kt` maps the raw client failures (HTTP status, timeout, IO) to
  `SpotineilException`, so a refused request says the music service is having trouble instead of
  the catch-all "Something went wrong.".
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
timestamps already in the play log. Opens from Wrapped's header and from Your Library. **Daily timeline** (the map header's clock
button, or Settings → Listening: one day at a time with prev/today/next, start times, artwork,
listened durations with a "cut short" badge, day summary — minutes, songs, distinct artists,
top artist/song, busiest hour — tap a song to replay it; all from the same play log, nothing
uploaded) and **listening goals** (Settings → Listening: daily/weekly minute targets counted
like Wrapped's 30 s rule, streaks from the daily totals in `goalStreaks`, a card on the map and
timeline, and an optional daily reminder alarm in `app/.../ui/GoalsReminder.kt` (monochrome small icon,
tapping it opens the app, posted only after a `POST_NOTIFICATIONS` check — lint's
`MissingPermission` fails `:app` without it); reset moves a
baseline date, the log itself is kept).

**Music videos** — Song/Video switch on Now playing (its own centred row under the header —
beside the car/party/sleep/⋮ buttons it had ~75 dp and "Video" wrapped one letter per line); the song never stops while the video follows
it, lined up by comparing both soundtracks on the phone; tap for play/pause and full screen
(forced landscape, own controls, fill/fit); black-bar cropping; 1080p Wi-Fi / 720p mobile /
480p Data saver with automatic step-down. In **Listen Party** the host picks **Song** or
**Video** for the whole room on the party card (`PartyVideoSwitch` in `PartyScreen.kt`):
`core/ui/.../PartyVideo.kt` feeds the room's `video` flag into
`MusicVideoSession.setPartyVideo` only while the party screen is open (overriding each
phone's own choice without changing it), shows the current song's video above the party
controls from the moment it is ready (the card composes `PartyVideoPicture` as soon as
`PartyMusicVideo.ready` is set — the player only reports `showing` once a view draws it, so
waiting for `showing` before composing the view left it spinning forever; a spinner sits
over the box until the first picture, and when the video is missing or failed the card
shows the reason and a Try again button calling `PartyMusicVideo.retry`), and opens
`PartyFullScreenVideo` (the shared landscape frame, room transport disabled for guests
without control) from its full-screen button for every member.

`CoverImage` builds one `ImageRequest` per URL (`memoryCacheKey(url)`) and wraps the
image in `key(url)`, so artwork changes with the song at once instead of keeping the
previous painter's picture until the player is reopened.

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

**Player** — **10 cover styles** (`CoverStyle` in `core/model/.../Settings.kt`): Still, Living,
Vinyl, Disc, Beat, Tilt, Ripples, Cassette, Neon, Immersive — long-press the cover to change; Apple Music
animated artwork; an audio-reactive cover visualizer (**Off, Bars, Waves, Lights, Dots, All**), picked
from the same long-press sheet, which has a **Cover style | Cover visualizer | All** switcher and a
live preview on every choice, or from Settings (one "Cover visualizer" row, no switch); swipe to
skip; **Immersive** (the 10th style, also Settings → Appearance → **Immersive cover**, off by default;
both read and write the same stored style, and turning it off restores the style from before it, or
Still when there was none — `applyImmersiveCover`/`applyCoverStyleChoice` in `SettingsRepository.kt`,
unit-tested) is a **fixed full-screen layout, and only one player screen**: in Immersive a song
always opens the regular full player (`PlayerHost`/`FullPlayer` — the same screen the mini player
expands to, with the down-chevron / car / party / sleep / ⋮ header, the Song/Video row, the bottom
action row, and no Home/Search/Your Library bar over it), never `YouTubePlayerRoute`; a safety
redirect in `app/.../SpotineilApp.kt` closes that route and expands the full player if it is
already on screen (style picked while on it, restored back stack). The old `ImmersiveFixedLayout`
on the YouTube screen is kept for now only as a one-frame fallback behind that redirect — delete
it once the unified player is confirmed on a phone. Start radio / Play similar / Up next belong to
the non-Immersive YouTube screen, so they do not show in Immersive. The artwork (probed at
full size, `rememberHiResArtwork` in `core/ui/.../HiResArtwork.kt`: maxres → sd → original
thumbnail, Data saver caps at sd, because the small song thumbnail looks soft stretched wide; the
result is keyed by the song's artwork URL and starts from that URL, so a new song never keeps the
previous song's picture while the sharper one is probed — the old `produceState` kept the first
song's URL when the next song had no YouTube candidates or the probe failed) or
the tapped music video sits behind everything covering the whole portrait screen edge to edge
(`fill = true`, centre-cropped; the owner asked for this full-screen look again on 2026-12-16),
and the header, title/artist,
lyric line, action buttons, seek bar and transport sit *inside* it over a dark foot scrim (the shade
fades out while a music video is showing, reported by `NowPlayingCover(onVideoShowing)`, so the
video keeps its own colours and quality in Immersive just like the other styles). While a music
video shows in Immersive, the whole player overlay (header, Song/Video row with the Full screen
button, title, lyric line, seek bar, buttons) starts visible, and a tap on the video hides all of
it (`NowPlayingCover(onVideoTap)` → `videoUiHidden`/`hideVideoUi` in `FullPlayer`); only the song's
name, artist and the line being sung stay at the bottom over a dark gradient, and a tap again
brings everything back with a short fade. The Full screen button beside the Song/Video switch
shows in every cover style and in both Song and Video modes. The small play/full-screen controls
over the video are not
shown in Immersive (the overlay has the same buttons), so the video stays undimmed and a tap
hides the controls, never
scrollable, sized by the screen itself (on the full player the cover is a root-level full-size
layer behind the existing column, whose empty cover area is then just transparent space). The cover's tap (toggle
video), swipe-to-skip, long-press-for-the-cover-sheet and, on the full player, the customizable
gestures work on the empty artwork because the foreground column has no handlers of its own except
on its buttons (an earlier pinned design behind a *scrolling* column broke them; a second version
with the cover merely tall in the scroll was not full-screen enough for the owner, 2026-12-15).
Returning to the full player from the mini player in Immersive crashed the app (the cover used
negative padding after the shared-element modifier); the cover is now a plain root-level layer with
no shared element and no negative padding in Immersive. The visualizer is hidden in Immersive while
the stored choice is kept for the other styles. A Full screen button opens the landscape view (in
the YouTube screen's action row, on the full player beside the Song/Video switch). Switching to
Video shows only a real music video: lyric, audio, visualizer, karaoke and instrumental videos
never count (`NOT_A_MUSIC_VIDEO` in `MusicVideoMatch.kt`, even when the song itself is that
version), and when there is none the artwork says "No music video found for this song" instead of
showing some other video. Loading it is retry-hardened (`MWV` log tags): stream resolving retries
once on a completely fresh resolve, the quick timeline retries once on fresh streams before the
full compare (which has a 90 s timeout in `MusicVideoSession`), and a mid-playback player error
reopens once on fresh stream URLs at the current position instead of toasting at once — the
"Couldn't play the music video" toast and the switch back to the cover now come only after those
retries fail. **Video shows without waiting for the sound check** (`MusicVideoSession.show`): when
the offset is not known yet, the picture starts at the song's own position (`VideoTimeline.Same`,
offset 0) right after the stream resolve, and moves to the real offset when the quick check or
the full compare returns; a confirmed mismatch is still OutOfStep, and if no check works at all
it is Failed. The quick check needs only ~12 s of each soundtrack (`QUICK_MS`, margin 3 s) and
does not wait for `MusicFirst` (`outlinePart`). The quiet warm-up starts 0.5 s after the video
is found (`GET_READY_AFTER_MS`) on any connection unless Data saver is on (`mayGetReady`; the old
`onShown`/Wi-Fi-only gate is gone), and the next song is lined up 1.5 s after a video shows
(`NEXT_READY_AFTER_MS`). Cached longer: timeline 90 days, soundtrack outlines 7 days (kept after
a compare, not deleted), resolved video streams 30 min (expiry margin 1 min). Only a found video is cached (`musicVideo` in `DefaultInnerTubeCatalogRepository.kt`):
one empty or unlucky search is not remembered for a week. **When YouTube's SABR stream demands
attestation** ("SABR stream protection requires attestation", which no token provider here can
answer) the sound used to line a video up with its song comes from the video's plain audio file
link instead (`audioDirect` → `directSound` in `DefaultInnerTubeCatalogRepository.kt`, the same
audio-only extract song playback uses: 20 s timeout, 1 MB pieces so fewer pieces wait for
the music headroom, always from byte 0; `audioDirect` returns null on its own timeout instead of
hanging the resolve). The picture uses a direct file (`DirectVideo`) when the extractor gave an
http(s) link — a `sabr://` pseudo-URL never counts; a progressive lookup that always failed on the
emulator was dropped. `sound(...)` falls back to `SabrAudioStream` when no direct link exists.
Its **Full screen** button (beside the Song/Video switch on the full player) opens
`ImmersiveFullScreenLyrics`
(`core/ui/.../ImmersiveLyrics.kt`; the lyric line opens the lyrics panel instead, as in every
other style): forced landscape, the music video
itself playing as the background when "Video" is chosen and one is ready — with **no dim layer
while a video plays** (the left square video and the background video stay clear, and the words
have no dim over them; only the artwork background is still darkened) — the full-screen background
plays on the **main player** (its best size, so the big picture is as sharp as in the other
styles), and the small left square plays on a second, smallest-size **mirror player** opened
lazily only while the landscape view is up and synced to the main picture's own position and speed
in `MusicVideoPlayer.follow` (it follows `p.currentPosition`, not the song clock — a jump aims the
main picture ahead of the song on purpose, so the clock left the background seconds behind after a
seek; it seeks only when both players are `STATE_READY`, at most once per 1.5 s, copies the main
speed, and holds its frame while the main picture pauses or buffers; one decoder cannot feed two
views: they steal each other's frames and one turns into a slideshow; the dimmed artwork is the
background otherwise; the background used to be the smallest-size mirror, which made the
full-screen video look soft, so the two were swapped), and on the left ~40% the music video
itself on the mirror, fitted whole into a
smaller square (at most 30% of width / 52% of height), with the title/artist centred underneath,
or the "No music video found" message in its place when "Video" is chosen and there is none; in
"Song" mode the same square shows the song's cover through `LivingCover` with the chosen cover
style and visualizer (`visualizerInImmersive = true`, since Immersive keeps the visualizer off
in portrait; tag `immersive_cover`), so the left side is the enhanced cover experience while
the music video keeps its own player and full screen; the synced
lyrics on the right ~60% (extra top/bottom list padding so lines clear the status area and the
transport pill, which sits on its own dark pill backing) — current line large and bright,
auto-scrolling, tap to
seek — reusing the lyrics
appearance settings and the song's own sync offset (`LyricsSyncRepository.offsetFor`); the words
sit on a shade chosen in Settings → Appearance → Lyrics appearance → **Full-screen lyrics shade**
(`LyricsShade` in `core/model/.../Settings.kt`, saved as `lyrics_shade` in the settings DataStore:
Off, Light, Medium, Dark, Solid dark; Off by default so the video is completely clear); unsynced
lyrics are plain scrollable text, no lyrics say "Lyrics not available"; the transport pill also
carries back/forward 10 seconds and a hide/show-lyrics button — hiding leaves only the background
video or artwork on screen, its dark layer eased back so the video shows clearly, and the same
button brings the square and words back; tapping an empty area toggles
the controls (close + transport), the screen stays on, and Back or close returns to portrait;
**top player on scroll** (Settings → Playback → **Show cover at top when scrolling**, on by
default): once the square cover has scrolled fully off screen (measured with `boundsInRoot` and a
32 dp hysteresis, so it never flickers at the threshold) the same mini-player bar as at the bottom
slides in under the header (`TopPlayerElement` in `feature/discover/.../free/TopPlayer.kt`: cover,
title, artist, Play/Pause, Next, thin progress line; tap scrolls back to the top) and hides again
when the cover returns. There is no island/pill variant. It never covers the back button or the
Song/Video switch, and never shows with the
bottom/floating mini player (hidden while the Immersive full-screen lyrics are open, and on this
screen the mini player is not composed at all). While party mode is locked, the Immersive and
top-player transport and seek follow `PartyGate.locked` like the rest of the player; mini player — docked at the bottom by default, or (Settings → Playback → **Music Player
Display**, `MiniPlayerDisplay` in `core/model/.../Settings.kt`) a **floating icon** (animated
equalizer bars; tap to expand) or a **floating mini-player** bar (`FloatingMiniPlayer` in
`feature/player/.../FloatingMiniPlayer.kt`, hosted by `PlayerHost`): both draggable anywhere,
tap to open the full player, remembered spot saved as fractions in the settings DataStore,
hidden exactly where the docked bar hides (each drag starts from where the widget is drawn,
`animX/animY` — the gesture block is not restarted when the spot changes, so reading the
composition's target there made a second drag jump back to the first spot); both widgets dip on press, lift (scale + shadow) while
dragged, spring into their resting spot on drop, and the icon/bar size animates when expanding or
collapsing. Tapping the expanded bar opens the full player growing out of that exact spot
(`onOpenPlayer` hands the drawn rect to `PlayerHost`, which scales the player up around its
centre over ~300 ms; the docked bottom player keeps the shared-element fade and no scaling).
Clean taps are decided in the Initial pass (consuming the up away from the bar's right-end
buttons) so the content underneath a floating widget cannot also take the same tap. The floating player and the Home microphone share
their rects through `FloatingWidgetsState` (`core/data/.../repository/`), and whichever is
dropped second steps aside (`resolveFloatingOverlap` in `core/model/.../FloatingLayout.kt`,
unit-tested) so they can never rest on top of each other; **customizable player gestures**
(Settings → Playback → Player Gestures: double-tap artwork/right side, swipe up/down,
long-press artwork, each mapped to a `GestureAction` — any action works on long-press too,
through `NowPlayingCover(onCoverLongPress)`; defaults keep today's behaviour:
swipe down minimizes, long-press opens the cover sheet with the visualizer section one tap
away; double-tap waits briefly before the cover's video tap fires); **custom playback fades**
(Settings → Playback → Playback Fade: independent fade-in/out switches, 1–10 s durations,
fade-on-resume and fade-on-skip, all off by default) run by `DefaultPlaybackController` beside
the sleep-timer fade — one fade job owns the volume, it always restores to full, it stays out
of the sleep timer's way and of Crossfade/AutoMix auto-advances, and a locked party mode
pauses instantly instead of fading first; **intro/outro skipping** (per-song sliders in the
player's ⋮ menu, global on/off + defaults in Settings → Playback, stored by stable uri in
`SkipSegmentsRepository`; the controller watcher seeks past the intro once and moves on at the
outro only when approached from below by continuous playing, so manual seeks into the outro are
respected — a hand seek disarms the outro skip for that pass (`lastSeekAtEpochMs`/`SEEK_GRACE_MS`),
every seek is clamped 1.2 s short of the end so it can never end the song by itself
(`SEEK_FOOT_MS` in `DefaultPlaybackController.seekTo`), and both seek bars key their drag state by
song so a drag cannot carry into the next track);
**customizable player buttons** (Settings → Playback → Player Buttons: Minimal/Standard/
Advanced/Custom presets, visibility switches, drag-reordered bottom row with preview —
Previous/Play/Next always stay); queue
(reorder, remove, save as playlist; a **Played** list above Now playing shows songs that already
played in this queue and tapping one jumps back to it (`LocalEngine.playedIds`/`historyIndices`,
`PlaybackQueue.history`, max 50, newest first, cleared on a new queue; `playHistoryItem`); for
reorderable queues **Select** or long-press enters multi-select — select all, move to top/end or
remove the chosen upcoming songs (`QueueSelection.kt` pure helpers + `selectedMoveSteps`, applied
in `PlayerViewModel.moveQueueSelection*`/`removeQueueSelection`, `QueueSheet` selecting state;
current and history rows are never selectable, drag is off while selecting); car mode; **party mode** (car mode's big controls, skipping,
pausing and leaving it behind an optional 4-digit passcode — the locked controls show a small lock;
while locked, the media notification, lock screen, Bluetooth, Android Auto and widget buttons are
gated too, via the shared `PartyGate` flag the session player enforces — widget buttons just open
the app where the lock prompt is);
sleep timer with fade — minutes, End of track, **End of album** (`SleepTimerOption.EndOfAlbum`:
fades out at the end of the current song only when the next queue item's album differs or there is
none; a track change to another album fades out in 2 s; unreadable queue falls back to End of
track; `albumKey`/`isLastOfAlbum` in `SleepTimerPlan.kt`, pure) and **After 2, 3, 5 or 10 songs**
(`AfterSongs(count)`: counts down on each track change, publishes `songsLeft`, fades out at the
end of the last counted song; `isLastCountedSong`); `SleepTimerState` carries `endOfAlbum` and
`songsLeft`, and the Quick Settings tile turns these states off on tap; output picker; notification,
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
comes back paused at the spot it left (`QueuePersistenceRepository`, restored in
`DefaultPlaybackController`, which must set `localActive = true` or play/next/previous do nothing;
the queue is saved on track change and on pause and every 5 s while playing, so being killed
mid-song also restores the spot — verified on the emulator 2026-12-16).

**Opening Spotineil never starts music by itself.** The cold-start restore in
`DefaultPlaybackController` calls `LocalEngine.restore` (set the queue, `playWhenReady = false`,
then `prepare()`) and sets `localActive = true`; no startup path issues `play()`. Two paths used
to start music anyway: `SkipUnplayableListener` in `LocalPlaybackService.kt` called `player.play()`
when a stream failed even though the restored player was paused (an expired or unreachable stream
started the next song on launch), so it now returns at once when `!player.playWhenReady`;
`LocalEngine.togglePlayPause` re-prepares an idle player after a failed paused restore so the
manual Play button still works. `LocalPlaybackService.onTaskRemoved` pauses the raw `songPlayer`
(so a Party mode lock cannot refuse it) and calls `stopSelf()` when the task is swiped from the
recent-apps screen; minimizing or switching apps does not call it, so background playback keeps
working. Listen Party synchronization is untouched and still controls the player while a room is
joined. Verified on the emulator 2026-12-19: a saved invalid stream followed by a local tone
stayed paused on the invalid track with no playback; tapping Play skipped to the tone and played;
background playback and media play/pause keys worked; force-stop/reopen after playing and after
pausing restored the song paused at the saved spot; removing the task while playing paused it.
No device reboot or live Listen Party room was tested (no Google account on the emulator).

**Voice control** — the mic in car mode, in party mode and on Home understands a song to play
asked for in any way ("play Summer Crush", "play music summer crush on Spotineil", "I want to
listen to summer crush", "put on some jazz", or just the title "summer crush") and controls:
pause/resume, next/previous, forward/back N seconds or minutes ("forward 10 seconds", "back a
minute"), and a speed ("2x speed", "half speed", "normal speed"). A play verb can sit anywhere
in the line; the words "music", "song", "the", "by" and the app's name are dropped from the
search. A line with no control word and no greeting is treated as a title, so whatever the person
says is searched. After a leading "play", the rest is a title unless it is only "next/previous/last (song)", so "play Stop This Train" plays the song. A spoken "normal speed" (1×) clears the voice speed, so episodes return to their own speed. `VoiceCommands.parse` in `core/model` is pure
and tested (`VoiceCommandsTest`); `VoiceCommandRunner` runs the result on the player; a spoken
speed reaches the service as the `spotineil.VOICE_SPEED` session command and stays on through the
next songs until normal speed is said. **Library commands** (same parser and runner): **shuffle my
liked songs** (a shuffle word — shuffle, shuffled, random, randomly, mix up — plus a liked word —
liked songs, liked, likes, liked music, favorites, favourites — e.g. "play my liked songs shuffled")
plays Liked Songs shuffled (`VoiceResult.Shuffling`) or says there are none (`NoLikedSongs`);
**play my playlist X** ("playlist" or "play list" with a play verb; leading play/put on/start/
listen to/my/the/a/from/songs from/music from and the word "playlist" are stripped) matches a "Your
playlists" name with `VoiceCommands.matchPlaylist` (case-insensitive exact first, else one name
that contains the words or is contained in them; ambiguous = not found) and plays it in order, or
answers `PlaylistNotFound` / `PlaylistEmpty`; **like this song** / **unlike this song** ("like
this", "like it", "like the song", "heart this song", "add this song to liked songs", "save this
song to liked", "unlike this", "remove this song from liked songs"; "unlike" checked before
"like") use `LikedMediaRepository` on the current track (`Liked`/`AlreadyLiked`/`Unliked`/
`AlreadyUnliked`, `CannotLike` with no track, no media or a live stream). "play Liked" and "play
Like a Prayer" stay song searches. `VoiceCommandRunner` now also injects `LikedMediaRepository` and
`UserPlaylistSource` (`UserPlaylistRepository` implements the small interface, bound in
`DataModule`). The Assistant's "play X on Spotineil" uses the same path.
Nothing is recorded and nothing is sent.

**Lyrics and karaoke** — synced line-by-line lyrics (LRCLIB first, matched over cleaned
title/artist variants and scored candidates; when LRCLIB has nothing, the YouTube video's
caption transcript via innertubex becomes the timed lines — same Room cache, stored as LRC;
see `DefaultLyricsRepository`, `captionCuesToLines`, `pickLyricsCandidate` in `core/data`);
the sung line under the song name, in
the notification and on the lock screen; translated lyrics; tap a synced line to jump there
(long-press offers share-as-picture or **save line** into the personal collection);
**manual lyrics sync** — the Sync button in the lyrics pill nudges this song's lines earlier or
later (steppers + slider, Reset), saved per song (mediaId → ms) in `LyricsSyncRepository`
(`core/data`) and applied to highlighting, tap-to-seek and the lyric peek on this phone only;
**saved lyric lines** — the bookmark button in the same pill opens the collection sheet
(`SavedLyricsSheet`), grouped by song with artwork, share-as-image, delete and tap-to-play,
stored as JSON in the same repository (`SavedLyricLine` in `core/model`);
**lyrics appearance** (Settings → Appearance → Lyrics appearance with a live preview: highlight
style solid/gradient/underline/glow/word-by-word — word timings are estimated by splitting the
line, since LRCLIB has none — line animation fade/slide/scale/word-reveal/none, background
default/solid/dark/gradient/accent, layout full/focused/current-only/centered/karaoke, font via
the global font list or Follow app, size 80–160%, weight, active/inactive colors; defaults
reproduce the old panel, party/karaoke screens unchanged); karaoke with on-device vocal removal; **A–B repeat** in the karaoke header (`AbRepeat.kt` pure:
Off → A → B → Off, a B point under 1 s after A moves A, `shouldLoopBack` at and after B;
`PlaybackController.abRepeat`/`cycleAbRepeat`/`clearAbRepeat`; `DefaultPlaybackController`
watches every 200 ms and seeks back to A with a 200 ms guard, never while party mode is locked,
and clears the points when the song changes or the local route ends; not saved across restarts;
long-press clears; the A/B times show under the title as `m:ss`);
share a line as a picture. **The three buttons never disappear**: when a song has no lyrics,
Translate and Download stay on the panel and show "Lyrics not available" (no request is made),
and Karaoke opens its screen, which says the same in the middle. Translate shows "Already in your
language" when Google reports the song is already in the app's language.

**Sound** — crossfade or AutoMix, gapless within an album, 5-band equalizer with presets, own
curves saved by name and exported / imported as a small JSON file (and carried in the backup file),
volume leveling that raises quiet songs, skip silence, podcast speed 0.75×–2× — globally or **per
show** (`PodcastPlaybackRepository.setShowSpeed`, applied in `AudioEffectsController.applySpeed`).
**Hearing protection** (Settings → Playback): **Volume cap** (`hearingCapPercent`: 50/60/70/80/90/100,
100 = Off; stored phone-only in the settings DataStore, not in the backup) and **Loud listening
reminder** (`hearingWarningEnabled`, on by default). `LocalPlaybackService` watches the cap, sets
`HearingProtection.capFraction` and lowers the raw player at once when it is over the new cap;
the media session sees the player through `VolumeCapPlayer` (in `core/player/.../HearingProtection.kt`,
wraps the raw player before `LyricsSessionPlayer`), so fades, the sleep fade, party music level,
notification/Bluetooth/car volume all clamp to the cap; `TransitionController` multiplies both
players by `cap()`; `onAudioOutputGone` fades down from the current volume and restores to the cap.
`HearingGuard.kt` is pure (no Android): loud time builds only while playing at ≥80% of the phone's
media volume (after the cap), ticks are clamped to 0..10 s, 30 quiet minutes reset it, an hour
fires the warning once and resets; `DefaultPlaybackController` checks every 5 s (AudioManager
`STREAM_MUSIC`), emits `hearingWarning`, `PlayerHost` shows the dialog (Lower the volume →
`lowerVolumeHalf()` = `setVolume(cap × 0.5f)`, OK dismisses; waits while the app is closed).
**Mono audio** (`AudioSettings.monoAudio`, key `mono_audio`, off by default): `MonoDownmixAudioProcessor`
in `core/player/.../local/MonoAudio.kt` (stereo 16-bit or float only → mono average; both renderers
use `audioRenderers()` = mono processor then karaoke processor, main and crossfade tail alike;
takes effect from the next song). **Audio quality** (`AudioSettings.streamQuality`,
`AudioStreamQuality.Low/Normal/High`, default High, key `audio_quality`): `resolveStream(videoId,
quality)` maps Low → `AudioQuality.LOW`, Normal → `AudioQuality.AUTO`, High → `AudioQuality.HIGH`
(`audioQualityFor`); `YouTubeStreamDataSourceFactory` reads the setting eagerly and passes it to
`YouTubeStreamDataSource`; `ResolvedStreamCache` keys entries by quality name + video id so High
and Low never collide; downloads, `videoById`, `resolveVideo` and `audioDirect` stay High. A
`StreamQuality` `Log.d` line prints videoId, requested/mapped quality, directUrl flag, bytes and
estimated kbps. YouTube decides what it offers at each quality, so Normal may match High.

**Podcasts** — each episode keeps its position and shows "X left" or **Played** (finished within
30 s of the end); long-press to mark played / not played.

**Library** — Liked Songs, own playlists (each exportable to JSON or M3U and importable from either,
so a playlist moves to another phone without an account), full history with a filter, followed
podcasts, saved stations, on-device music files (deletable from the app), backup & restore to a file.
**Smart playlists** (Recently added, Never played, Top this month / year / all time, Forgotten gems)
built on the phone from the library and play log. **Custom smart playlists and playlists folders in the free library** — Your Library → Smart playlists lists the six built-in lists worked out from Liked Songs and the play log (`CustomSmartPlaylistRepository.builtInTracks`, not the account `library_items` table) plus the person's own lists with rules (artist, added year, played within N days, not played within N days, shortest/longest seconds; `filterSmartPlaylist` in `core/model/.../CustomSmartPlaylist.kt`, pure and unit-tested). Rules are saved as JSON in the `smart_playlists` DataStore (`CustomSmartPlaylistFile`), songs are computed every time the list opens, and custom lists ride in the backup file. Own playlists can sit in folders (`playlist_folders`, Room version 7): **New folder** in Your Library, expand/collapse inline, rename/delete (playlists stay in the main list), **Move to folder…** in each playlist row's menu; folders and `folderId` ride in the backup. A playlist can have its own cover picture (copied to `files/playlist_covers/<id>.jpg`, at most 512 px, JPEG 88; `setCover`/`clearCover`; the first song's artwork is the fallback; covers are local files and not in the backup). **Automatic backup** (Settings → Data) saves the normal backup file to a picked SAF file with an alarm (`AutoBackups` in `app/.../AutoBackup.kt`; `AutoBackupPlan` in `core/model/.../AutoBackup.kt` is pure; request code 4721; Daily/Weekly/Monthly; **Back up now**; a signed-in note about the Google account copy): the app re-arms it from `SpotineilApplication` on each start and when the setting changes, since Android alarms do not survive a reboot (no `RECEIVE_BOOT_COMPLETED`). These settings are phone-only, not in the backup. **Lyrics search** (Your Library → Find by lyrics) indexes the lyrics of Liked Songs and own playlists into `lyrics_index` (lower-case text, not cleared by Clear cache; 30-day retry window, 400 songs per pass, writes every 10; `LyricsSearchRepository`) and searches it with SQL LIKE (`%` and `_` escaped); `normalizeLyricsSearch` and `lyricsSnippet` are pure in `core/model/.../LyricsSearch.kt`. **Discovery extras in the free app**: follow an artist from the free artist page (`FollowedArtistsRepository` in `core/data`, DataStore `followed_artists`, pure model `core/model/.../FollowedArtist.kt` with `detectNewReleases`/`nextReleaseCheckAtMs`) — Your Library → **Followed artists** (`feature/discover/.../free/FollowedArtists.kt`) lists them and their new releases, Home shows a **New releases** shelf, and `NewReleaseReceiver` (`app/.../NewReleases.kt`, request code 4722, notification id 4723, channel `new_releases`) checks up to 10 artists a day at the local 09:00 while any is followed, re-armed from `SpotineilApplication` like the automatic backup (no boot receiver); the first check only records the album ids already there, and followed artists ride in the backup. **On this day** (Your Library → `feature/discover/.../free/OnThisDay.kt`, pure windows in `core/model/.../OnThisDay.kt`) shows the songs played on this date last year and last month (±1 day each) from the play log, podcasts left out. **Blocked from autoplay** (`AutoplayBlockRepository` in `core/data`, DataStore `autoplay_blocks`, pure `core/model/.../AutoplayBlocks.kt`): **Don't play this artist** / **Don't play this song** in the YouTube player keep them out of `FreePlayer` radio and autoplay, `YouTubePlayerViewModel` Start radio / Play similar and the made-for-you radio; Settings → Library → **Blocked from autoplay** lists them with Unblock and Clear all; phone-only, not in the backup. **Text-list playlist import**: `parseTextList` in `core/model/.../PortablePlaylist.kt` reads `Title - Artist` lines (200 max); `PlaylistTransferRepository.import` falls back to a YouTube search per line when the file is not JSON or M3U, adds songs via `into` as before and reports how many were not found. **Automatic playlist cleanup** (own playlist
⋮ → Clean up playlist: duplicates by stable id with keep-first default, unavailable detection
that never treats network trouble as unavailable, 90-day inactive suggestions; preview with
per-section select/deselect, confirm dialog, positional removal behind an undo snapshot,
optional duplicate auto-apply; switches in Settings → Library, reminder badge from the last
scan stamp; Liked Songs is never offered). A tick always means "remove" in all three sections
(extra duplicate copies start ticked), and removal goes **by mediaId** (unique per playlist,
the table's key) — never by scan index, which goes stale when a shared playlist syncs or a
row cannot be decoded, and then deleted the wrong song. **Keep downloaded** on Liked Songs and own playlists:
`AutoDownloader` saves songs added later, following the global Wi-Fi-only setting. On screens
600 dp and wider (`IsTwoPane()` in `core/ui/.../AdaptiveLayout.kt`) smart playlists open in a second
pane, and so do Liked Songs, History, Wrapped and the listening map in the free library (plus
Liked Songs and Local files in the logged-in library) — screens that need route arguments
(podcasts, own playlists, collections) and Downloads/Local files in the free library still open
full screen. The Songs tab of Local files is **paged** (`LocalTracksPagingSource` in
`LocalMediaRepository`; LIMIT/OFFSET are passed as `ContentResolver.QUERY_ARG_LIMIT`/`QUERY_ARG_OFFSET`, never
inside the sort order — Android 11+ MediaStore rejects that and the list comes back empty); grouping and the Downloads page still load their lists whole.
**Scrobbling was removed** in 1.22.0 — do not bring it back without the owner asking.

**Shared playlists** — a playlist in Your playlists can be shared with a short code (menu →
**Share and collaborate** → **Make a code**). Anyone who types that code in Your Library →
**Join a shared playlist** gets a copy on their phone and can add or remove songs. The phone sends
its whole list to the panel (`/api/v1/collab`, `/api/v1/collab/tracks`), which keeps `rev`; while
the playlist screen is open it polls every 4 s, takes the shared list when its `rev` is newer, and
otherwise sends the local list. The code and revision live in the `shared_playlists` prefs, not
Room; the songs stay in Room. Works without a Google sign in (the panel makes a guest row), and
needs the panel: when it cannot be reached the dialog says so and nothing changes. Last write
wins — there is no merge.
While the playlist is shared, the panel's `active_count` drives an "N people are editing now"
line (small green dot, shown when 2 or more touched it in the last 20 s) under the song count
and in the share dialog; older panels send no count and the line stays hidden. Song
**comments** (panel only, not in Room or backup) open from a bubble icon on each row when the
playlist is shared: a bottom sheet lists the newest 100 comments for that song, lets you add
one (1–200 characters), delete your own, and refreshes every 4 s while open. A 404 or network
failure shows "Comments are unavailable" and hides the input (`/api/v1/collab/comments`).

**Widgets** — nine: Your playlists, Player (2×2), Now playing (4×1), Now playing with progress
(4×2, cover + elapsed/total + progress bar + the current lyric line), Quick picks (Liked Songs,
then recently played), Mini player (2×1), Quick actions (4×1), Recently played (4×2), Lyrics
(4×2, the line being sung, with previous/play/next). Transport buttons on the player widgets run
in place through Glance callbacks (`TogglePlayAction`/`NextAction`/`PreviousAction` in
`WidgetCommon.kt`) without opening the app — only the cover and title/artist texts open the
player. A clickable card ancestor swallows the buttons' taps in RemoteViews, so never put
`clickable(open)` on a container that holds transport buttons. The current lyric line
(`NowPlaying.lyricLine`, from the same LRCLIB cache) also stands in for the artist line on the
short Now playing (4×1) and Mini player strips. `WidgetUpdater` refreshes all transport widgets
every 4 s while music plays. It drops the first value of each flow (`drop(1)`), so an app
launch does not redraw widgets that did not change. WorkManager reaches the app only through
Glance (widget sessions are work; `work-runtime-ktx` 2.7.1 is pinned in `app/build.gradle.kts` at
the version Glance already pulls in): the default `WorkManagerInitializer` is removed from the
manifest and `SpotineilApplication` supplies `getWorkManagerConfiguration()`, so WorkManager
starts on demand when a widget updates, not on every app launch. The Now playing with progress widget's bar is tap-to-seek
(`SeekToSegmentAction`: ten zones jump to that slice of the song), and the scrubber, the wide
Player layout and the Lyrics widget carry −10s/+10s buttons (`SeekByAction`); true drag-seek
is impossible in home widgets (Glance 1.1.1 has no slider, and the launcher never reports
SeekBar drags to the app), so tap zones plus fixed steps are the widget gesture.

**Quick Settings tiles** (`app/src/main/kotlin/com/spotineil/app/qs/Tiles.kt`; manifest `<service>` entries with `BIND_QUICK_SETTINGS_TILE`; a `TileEntryPoint` Hilt entry point gives the playback controller, `FreePlayer` and `LikedMediaRepository`): **Shuffle Liked** starts Liked Songs shuffled with `FreePlayer.playMixed(songs.shuffled(), 0)` without opening the app (empty Liked Songs opens Liked Songs; banned opens the app; locked party mode opens the player) and shows active while playing; **Sleep timer** steps Off → 15 min → 30 min → 60 min → End of track → Off through `nextSleepTileOption` (`core/player/.../SleepTile.kt`, pure and unit-tested; minutes other than 15/30/60 count as Off; `null` = Off), shows the state and the minutes left with the sleep sheet's rounding (`((endsAtMs - now) / 60_000).coerceAtLeast(0) + 1`), and refreshes its subtitle every 30 s while the panel is open; **Party mode** opens the app with `WidgetLink.PARTY_MODE`: `MainViewModel.openFromWidget` sends `WidgetLink.EXPAND` and (when a track is loaded) calls `PartyGate.requestStart()`, and `PlayerHost` collects `PartyGate.startRequested`, sets `partyMode = true; passcodeAsk = "set"` once the player is expanded with a track, then calls `consumeStartRequest()`. The tile shows active with "Locked" while `PartyGate.locked` is true, otherwise "Tap to start". In the logged-in Spotify shell the party tile only opens the app (`openRequests` are collected in the free shell only).
**Lock screen widgets** — `now_playing_widget_info.xml`, `player_widget_info.xml`, `lyrics_widget_info.xml` and `shortcuts_widget_info.xml` declare `android:widgetCategory="home_screen|keyguard"` (all four already have `targetCellWidth`/`targetCellHeight`); the larger widgets stay `home_screen` only. There is no app-side gate, button or SDK check: Android 13 and 14 phones do not offer third-party lock screen widgets, Android 15 added them for tablets, and Android 16 QPR1 and later offer them on some phones (Pixel "Widgets on lock screen", Samsung One UI 7 "Brief widgets") — the phone maker decides. A tap that opens the app asks for unlock first; the transport callbacks may work without unlock (unverified).
**Android Auto** — `LocalPlaybackService.LibraryCallback` root folders: Liked Songs, **Downloads** (`DOWNLOADS_ID` = `downloads`, `localMedia.downloads(settings.settings.first().downloads.folderName)`), Your playlists (each own playlist as a folder; an empty playlist returns an empty list), Recently played, On this device. `resolve()` falls back to the downloads list when MediaStore does not flag a downloaded `local:` track as music. Tapping a song plays that folder from the song; children are still paged. Spotify playlists are not offered in the car.

**Look** — themes System/Light/Dark/AMOLED black/Frosted glass/Soft glass/Midnight blue/Sepia
paper/High contrast, 8 accent colours, optional wallpaper colours (Android 12+), four languages or Automatic.
**High contrast** (`ThemeMode.HighContrast`, appended at the end of the enum; `highContrastScheme` in
`core/designsystem/.../theme/Theme.kt`) is flat pure black background and surfaces, pure white
`onBackground`/`onSurface`/`onSurfaceVariant` (no alpha), bright borders (`outline` white,
`outlineVariant` `#B0B0B0`) and a bright error with black `onError`. `primary` is the chosen
accent lightened towards white until `contrastRatio(primary, black) >= 7`; `onPrimary` is black
or white, whichever reads better. `contrastRatio` is the pure WCAG formula (pure Kotlin, no
Android calls) and `HighContrastThemeTest` in `core/designsystem/src/test/` checks the targets
for every accent: main text on background and surface at least 7:1, secondary text on surface
at least 4.5:1, primary on black at least 7:1 and `onPrimary` on primary at least 4.5:1. In this
theme the person's background picture/video is ignored (flat black), the Text color override is
ignored (always the scheme's own white), and the chosen Font and Text size still apply. The
theme label and preview swatch are in `SettingsScreen.kt` (`settings_theme_high_contrast`).

**Reduce motion** (`UserSettings.reduceMotion`, DataStore key `reduce_motion`, Settings →
Appearance; also carried in the account backup as `reduceMotion`, absent in old backups = off)
is passed to `SpotineilTheme(reduceMotion = ...)` in `MainActivity`, as
`settings.reduceMotion || systemAnimationsOff(context)` — the phone's Developer options
**Remove animations** (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`, read in `runCatching`)
turns it on too. `SpotineilTheme` provides `LocalReduceMotion` (a
`staticCompositionLocalOf { false }`; always the last parameter before `content`). When true:
`LivingCover`/`NowPlayingCover` draw the cover plain and still like `CoverStyle.Still` (no
drift, pulse, spin, bob, tilt, ripples, neon flare or visualizer) **without changing the
stored `cover_style`**, and `NowPlayingCover` swaps songs without the slide; `MotionArtwork`
shows the still artwork (`rememberMotionArtwork` returns null); `Skeleton.shimmer` is a flat
placeholder; `AppBackground` shows the video's first frame with no looping playback (and
ignores the background in High contrast); Wrapped drops the blob drift, parallax, intro
scale, float, count-up and staggered reveal (final values at once); the Goals reached badge
does not pop; Listen Party's backdrop stops the turning beams, pulse and twinkle; the
floating mini player equalizer bars are still and there is no press/drag scale (dragging still
works); the Home microphone has no listening rings or press scale; Immersive lyrics drop the
line enter animation and colour fade and scroll to the song without the glide (scrolling,
highlighting and tap-to-seek stay — they are information). Short fades under 200 ms stay.
What stays on: playback, transport, seek, queue, notification/lock-screen controls, Listen
Party sync, video, and every feature — only decoration stops.

**Frosted glass** (the theme called Soft glass before 1.26.1) keeps the old look: a deep navy
gradient with soft blobs of the accent, violet and cyan (`glassBackdrop`), with translucent, lightly
outlined panels (`LocalGlass`, `glassScheme`, `glassPanel`). **Soft glass** is new (`LocalSoftGlass`,
`softGlassScheme`): its own neutral charcoal backdrop (`softGlassBackdrop`) with panels at only a
few percent of white (1.5–7%), and the bottom bar, mini player and player console drop their dark
scrim too, so the person's own picture or video — or the charcoal when there is none — is what the
app is drawn on. The two are meant to look clearly different: Frosted glass keeps the navy gradient
and 6–16% white panels, Soft glass keeps the faintest edge of one. Both put a
transparent `background`/`surface` into the scheme; `opaqueBackground()` returns their solid base
(`GlassBase` / `SoftGlassBase`) for the full player, and dialogs, sheets and menus use their own
mostly opaque overlays (`dialogContainer`, `sheetContainer`, `menuContainer`). **The person's own
background** (Settings → Appearance → Background) is picked with Android's document picker for a
picture or a video, the read permission is persisted, and the choice is stored phone-only in the
settings DataStore (`background_uri`, `background_is_video`; it is not in the account backup).
`AppBackground` (`app/.../ui/AppBackground.kt`, wrapping the root `Surface` in `MainActivity`) draws
it behind everything: a picture through Coil, a video through a muted, looping ExoPlayer on a
`TextureView` cropped to fill, paused when the app leaves the foreground. A scrim over it (black
45% in a dark theme, white 55% in a light one) keeps the text readable;
`SpotineilTheme(customBackground = true)` makes a non-glass theme's background and surface
transparent and skips the glass gradient, while immersive screens still paint their own art.
**A new install starts in English**, whatever the phone's language: `seedNewInstallDefaults()` in
`SpotineilApplication` runs once on the first launch after installing (a `language_seeded` marker in
the `app_defaults` prefs, plus `firstInstallTime`/`lastUpdateTime` so an updated phone is never
touched), gives AppCompat the locale before any screen exists so the first frame is already English,
and stores the choice through `SettingsRepository.setLanguageIfUnset`, which never overwrites a
picked value or one restored from the account backup. A phone that updates keeps the language it
had; Automatic is still in Settings → General → Language.

**Languages** are English, Spanish, Filipino/Tagalog and Portuguese. Each locale has a
`values-<tag>/strings.xml` in every module that has strings (14 modules: `app`, `core/designsystem`,
`core/player`, `core/ui`, `feature/album`, `feature/artist`, `feature/discover`, `feature/home`,
`feature/library`, `feature/player`, `feature/playlist`, `feature/profile`, `feature/search`,
`feature/settings`) with the same keys, order, comments and placeholders; placeholders such as
`%1$s`/`%1$d` are exact, `\'`/`\"` and `…` are kept, and plurals use one/many/other (Portuguese
CLDR). The language list is `AppLanguage` in `core/model/.../Settings.kt` (new languages append at
the end); the label is in `SettingsScreen.kt` (`AppLanguage.label()`) with `settings_language_<tag>`
in the settings module's `values/`, `values-es/`, `values-fil/` and `values-pt/` (language names stay
in their own language: English, Español, Tagalog, Português).
`app/src/main/res/xml/locales_config.xml` lists `en`, `es`, `fil`, `pt` for Android 13+ per-app
language settings (`android:localeConfig` on `<application>`, with `generateLocaleConfig = false`
in `app/build.gradle.kts` so AGP does not make a second one). The account backup stores the enum
name, so `AppLanguage.entries.firstOrNull { it.name == v }` finds it (no separate list test). New
installs still start in English (`seedNewInstallDefaults`, unchanged).
**To add a language** (candidates: Indonesian, French, German, Vietnamese, Japanese):
1. Copy every module's `values-pt/strings.xml` to the new `values-<tag>/` folder (14 folders).
2. Translate every `<string>` and `<plurals>` in place; keep keys, order, comments, placeholders,
   plural categories (one/many/other), `&apos;`/`…` and brand names (Spotineil, Spotify, YouTube
   Music, Listen Party, Wrapped, AutoMix).
3. Append `<Name>("<tag>")` at the end of `AppLanguage`, add its branch in `AppLanguage.label()`,
   and add `settings_language_<tag>` to the settings module's `values/`, `values-es/`,
   `values-fil/`, `values-pt/` and the new folder.
4. Add `<locale android:name="<tag>"/>` to `app/src/main/res/xml/locales_config.xml`, then build,
   lint (`MissingTranslation`, `StringFormatInvalid`, `ExtraTranslation`, `UnusedResources` in the
   new locale), check keys and placeholders per module with a script, and walk the screens on the
   emulator with the language picked.
Translations are machine drafts: a native speaker must review them before release; never add a
locale folder that is under 100% translated. Portuguese (`values-pt`) is the worked example.

Settings →
Appearance also sets **Text size** (six sizes: Small, Normal, Large, Larger, Extra large,
Huge — `TextSize.scale` 0.88–1.6 in `core/model/.../Settings.kt`, the last two appended at the
end: `XLarge(1.4f)`, `Huge(1.6f)`), **Font** (Manrope, Sans serif, Serif, Monospace, Cursive) and **Text
color** (Default, White, Cream, Grey, Black, Mint, Sky, Lavender, Gold, Rose).
`appFontFamily` / `appTypography` in `core/designsystem/.../Type.kt` rebuild the type scale in the
chosen font and size; `SpotineilTheme` also provides `LocalTextScale` (the chosen scale) and the
`scaledSp(base)` helper in `core/designsystem/.../theme/Theme.kt` (`scaleSp(base, scale)` is the
pure function, unit-tested in `TextScaleTest`). Explicit `fontSize = N.sp` outside
`core/designsystem` must use `scaledSp(N.sp)` so it follows Text size: the full-screen lyrics and
karaoke screen, party chat bubbles and party lyrics, the Wrapped story numbers and recap hero,
the free search box and Home tiles. The Glance home widgets
(`app/src/main/kotlin/com/spotineil/app/widget/`) cannot read the Compose theme, so they keep
their fixed `sp` sizes and are the documented exception. Exported pictures keep fixed sizes so
the file stays the same: the 1080×1920 Wrapped share card and the 1080×1080 lyric share image.
Lyric line sizes multiply the already-scaled type scale by the Lyrics appearance size, so they are
clamped to 12–72 sp (translations 10–48 sp) to stay readable at Huge × 160% × karaoke layout.
`SpotineilTheme` folds the chosen colour into the scheme's `onSurface`,
`onBackground` and `onSurfaceVariant`, so every screen follows at once — unless its contrast with the theme background is under 3:1 (White on Light, Black on Dark), then the theme's own colour stays so text never vanishes. Fixed colours on ordinary surfaces were replaced with scheme colours (the free search box now uses `surfaceContainerHigh`/`onSurface`); white stays only where text sits on artwork, video or a dark artwork-tinted bar (party themes, Wrapped story cards, karaoke/full-screen lyrics, mini player bars, cards over cover art) with a `// over artwork, always light` comment. Fixed-height rows and buttons with text (quick tiles, search tiles, mini player bar, welcome/offline buttons) use `heightIn(min = …)` so labels grow instead of clipping. The three values live in the settings DataStore
(`text_size`, `font`, `text_color`) and are passed in from `MainActivity`. Each choice in the Theme,
Font and Text color dialogs shows a small preview beside it (a chip of the theme's colours, "Aa" in
the font, a chip of the colour), so the person sees what they pick before they pick it. Settings
also has a **search**: the magnifier beside the title turns the title into a field, rows match
their localized title and description (`context.getString`), headers hide while searching, and an
empty result says "No settings found". Settings itself is **category-based** like a phone's
Settings app: the root page shows the account card, one row per category (Account, Appearance,
Playback, Downloads, Listening, Library, Data, General) and the support footer; each category
opens its own page (Back returns to the root), and search ignores the page and shows matching
rows under their category headers — a header appears only once one of its rows matches
(`pendingHeader`), and the player-button reorder list stays out of search results. The
reorder list keeps a local copy while dragging and saves the whole order
(`setBottomButtonOrder`), like the playlist screen. The per-category rows live in `settingsSection` blocks in
`SettingsScreen.kt` (`SettingsPage` enum); About and Downloads storage remain their own routes. The Google account row shows the **Google profile picture**
when there is one (the in-app picker supplies it at once; after a browser sign-in it comes from the
panel's `picture` field once deployed), with the account-circle icon as fallback. An outlined
**Visit the Spotineil site** button above Support the developer opens `https://spotineil.vercel.app/`;
**Share Spotineil** sits below the Support the developer button in the same footer. The same
`openSupportPage` (now public in `SettingsScreen.kt`) is used by the **Support the Developer**
popup: after 100 accumulated minutes of actual playback (`SupportPromptState` in
`core/model/.../SupportPrompt.kt`, `ListeningTimeRepository` in `core/data`), `MainShell` in
`SpotineilApp.kt` shows `SupportDeveloperDialog` on a calm screen. `DefaultPlaybackController`
counts only `track != null && isPlaying && !isBuffering && !isLoading` in its app-scope loop and
saves the total in the `listening_support` SharedPreferences file; the popup waits while the full
player/Immersive/landscape lyrics/video, Listen Party, PiP, offline screen, song menu or a launch
dialog is open, and after **Maybe Later** or close it waits for another 100 minutes. Opening the
support page stops future prompts. No payment code is in the app.

**Settings and Account must always show on the first attempt** (`SettingsRoute` /
`SettingsViewModel` in `feature/settings`):

- `navigateToSettings()` always passes `launchSingleTop = true`, so a double tap or a second
  Settings entry never stacks on the back stack.
- `navigateToSettings()`, the Settings Back arrows and sub-page opens (`popBackWhenSettled()`,
  `navigateWhenSettled()`), the bottom bar tab taps and system Back (a `BackHandler` at the
  end of `MainShell`, after the NavHost so it wins while enabled) all wait while a transition
  is running: `visibleEntries.value.size > 1`, or the current entry is not `RESUMED`.
  Opening Settings, pressing Back and tapping Settings again during Navigation Compose's
  700 ms fade (or any navigate/pop/Back during a transition) makes `NavHost` draw nothing at
  all — only the bottom bar stays, no top bar, no crash — until a tab is tapped. The exiting
  screen is still tappable during the fade and `popBackStack()` then pops the screen under it
  (back to Settings: two pops empty the back stack). `Lifecycle.RESUMED` alone is not enough
  — the entry is already `RESUMED` while the old screen fades out — hence the `visibleEntries`
  check. Reproduced on the emulator; the guards remove it. Do not remove the guards or put raw
  `navigate`/`popBackStack` calls back in these handlers.
- `MainShell` closes the expanded player overlay (`playerExpanded = false`) when the current
  destination is `SettingsRoute`, so a restored or pending full-player overlay never covers
  Settings or its Account page.
- `SettingsViewModel.state` is collected eagerly (`SharingStarted.Eagerly`) through `reload`
  (`flatMapLatest`), with `loaded` and `loadFailed` flags and `retryLoad()`. `SettingsRoute` shows
  a spinner with `settings_loading` until the first value arrives, and `MessageState` with
  `settings_load_failed` + `settings_retry` (calls `retryLoad()`) when the read fails. The top bar
  stays visible, so Back always works. Do not go back to a blank `UserSettings()` default with no
  loading state: that is the black-screen case.
- `storageSummary` runs its `map` on `Dispatchers.IO` (`flowOn`) and has a `catch` that emits the
  empty summary, so a failed file-size read never stops the flow.
- `PanelAccountRow` / `PanelAccountViewModel` keep the saved account in `PanelRepository.account`
  (read from SharedPreferences, no network, no re-auth on open); Google sign-in and account
  refresh calls are wrapped in `runCatching` so a failure shows the existing message instead of
  stopping the app.
- The loading, error and retry strings live in the four settings `strings.xml` files
  (`values`, `values-es`, `values-fil`, `values-pt`): `settings_loading`, `settings_load_failed`,
  `settings_retry`.

The **Home top row is fixed**: the profile (Settings) button on the left — it shows the Google
profile picture when there is one (`ProfileButton` in `FreeUi.kt`, fed by `panel.account` in
`FreeHomeViewModel`), the account initial otherwise, a person icon when signed out — then the scrolling filter
pills, then the notifications bell. Only the pills scroll; the row uses
`FilterPills(contentPadding = ...)` inside `Modifier.weight(1f).clipToBounds()`, so no pill slides
under the bell. The **microphone is a round floating button** (`FloatingVoiceButton` in `FreeHome.kt`)
over the shelves: a tap opens speech, press and move to carry it anywhere (no long-press — the same
immediate drag as the floating mini player, with press/drag scale, shadow lift and a spring settle
on drop; a scroll that starts on the mic moves the mic instead). Its
place is kept in the screen (`remember`), not in the settings DataStore, and it cannot be
dropped under the bottom bar or mini player (`maxY` subtracts `LocalBottomContentPadding`). While the speech screen is
open the mic pulses two rings outwards and a "Spotineil is listening" pill sits above the mini
player; both stop when speech comes back or cannot open.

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
leaves the current account signed in. The account row re-reads the saved account when the screen
resumes, so the new email shows at once after the browser.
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

**Listen Party** — Your Library → **Listen Party** opens a full-screen room of its own (the bottom
bar and mini player hide on it): create one from the queue playing on this phone, or join a
friend's with a short code, up to **100 people**. Everyone's phone plays the same song. The queue,
current song, play/pause and position live on the panel: the host reports every 2 s (`PartySync`),
guests follow (switch song, play/pause, seek when drift passes ~2.5 s, replace their upcoming list
through `setUpNext`) and walk the room's own timeline from the panel's clock and each song's length
(`projectParty` in `core/data/.../panel/PartyProjection.kt`), so the party keeps going when the
host leaves the app. A host who comes back adopts the room's timeline before pushing again, so
guests are not reset. Creating asks for a **party name** and **Public or Private** (Private by
default): a public party shows in the setup screen's **Public parties** list (name, people,
current song, theme colour; refresh button plus auto-refresh every 5 s while setup is open; full
rooms hidden) and joins with one tap, no code shown or typed, while a private party stays
code-only. The host can rename the party and switch visibility later in **Party settings**.
Three tabs: **Queue** (the host can tap a song to jump to it; **Add a song** searches YouTube
Music, and a host's pick is **Play next** or **Add to end** — both sync to the room at once
with an "Added to the queue" message, as do the host's play/pause/next/seek, instead of waiting
for the next poll), **Requests** (a guest's pick waits for the host, who approves or declines;
the approved song joins the **end** of the queue; approval is on by default) and **Chat** (every
bubble shows its sender's name, your own included; tapping an emoji puts it in the message box
for you to send or delete — nothing auto-sends; chat and requests are deleted when the room
ends, and a member leaving keeps their messages). The party's **Now Playing** card shows the
current sung lyric line under the song, and tapping it (or the music-note button) opens a
full-screen karaoke-style lyrics view (cover-colour gradient, previous/current/next lines with
the current one animated, progress bar, host play/pause) following the room's position at a
250 ms tick; the host's tap on a line seeks the party there, guests read along, and plain
(unsynced) lyrics show as a quiet list with no seeking. Guests whose local player has already
advanced past the projection accept their local song instead of being yanked back
(`partyFollowDecision` in `PartyProjection.kt`), so the party keeps moving while the host is
away and on songs whose lengths are unknown.
The host owns **Party settings**: a party-only look (Disco, Neon, Sunset, Retro, Chill, Mono —
it never changes the rest of the app), **Approve songs first**, the party name and who can join.
The host's **Music video** switch on the Now Playing card sets the room's `video` mode (saved
on the panel, sent as `video` in snapshot and `POST /api/v1/party/settings`): when on, every
phone in the party shows the current song's music video above the card controls (the cover
stays while it loads or when the song has no video), and anyone can tap the full-screen
button to watch it sideways; guests without control can watch full-screen with the room
transport disabled. A seek (playing **or** paused) is pushed to the room at once
(`shouldPushPartyState` compares the position with the last landed push using
`PARTY_SEEK_PUSH_MS` / `PARTY_PAUSED_SEEK_PUSH_MS`), the party bar uses the local player's
real duration, and `projectParty` keeps guests on the current song for `PARTY_END_GRACE_MS`
(2 s) past its length so a forward seek near the end never jumps to the next song before the
host's next push arrives. Leaving the party screen clears the room override and returns the
phone's own Song/Video choice.
**Want this next** — each upcoming queue row (not the playing song, not played songs) has a
tiny thumb-up pill (`party_want_next`) that sends a vote to `POST /api/v1/party/votes`
(keyed by `media_id`, so it survives queue rebuilds). The pill shows the count when > 0,
filled in the party accent when this phone voted, outline otherwise; the host sees the voters'
names in small text under the row (`%1$s want this next`, first three names then "+N").
Voting never reorders the queue; the host still decides. When the panel does not send a
`votes` array (`hasVotes` false) the pill is hidden.

**Party recap** — when the party ends (host **End party**, a guest's room ending, or the
60 s empty-room sweep), the phone fetches `GET /api/v1/party/recap` once and shows a dark
**Party recap** screen instead of setup: room name, date, song count, host, top adders as
chips, and the played songs with cover, title, artist and "Added by X" ("Added by the host"
when unknown). **Share** draws a 1080×1920 PNG card (`sharePartyRecap`, like `shareWrapped`)
and opens Android's share sheet; **Done** or Back dismisses it (`dismissRecap`). A new party
starts with no recap shown; an older panel answers 404 and the recap screen never appears.

**Chat replies and join/leave notices** — the panel now sends `kind` (`chat`/`system`),
`reply_to`, `reply_name` and `reply_text` on messages, all trailing with defaults. System
rows ("Ana joined", "Ben left") draw as small centered dim text with no bubble and no
actions. Long-press a bubble for **Reply**; the composer shows "Replying to X" with a close
button until the message is sent or the reply is cancelled. Reply bubbles show a small quote
block (name + trimmed text) above the message; the reply is sent as `reply_to` on
`POST /api/v1/party/chat`.

**Backing out is leaving**: the back arrow, system Back, the Android Home button and closing
the app all leave the party — the phone drops out of the member list at once (`PartySync` leaves
on the process-lifecycle stop; a killed app is covered by the panel's membership window, since a
cold start never restores membership). A guest who returns is asked for the code again; a host
is not — setup shows a **Your party** card (only that shortcut persists, in the `listen_party`
prefs) and one tap rejoins as host at the room's current position. While a phone plays its own
(non-party) song, `PartySync` never pushes it into the room or drags the player back
(`partyAudioActive` in `PartyRepository`); opening the party screen or rejoining adopts the room
again — the personal song fades out and is closed, and the party song fades in at the room's
current position (`switchToPartySong` in `PartySync`, volume via `PlaybackController.setVolume`; the fade-back-in runs `NonCancellable`, so leaving mid-fade never leaves the volume low; songs read from the panel are dropped unless their uri is `ytmusic:` or `http…`, since they come from other people's phones) —
so personal playback and party playback stay separate while the party carries on without
that phone, and joining always lands this phone on the party song. A room with no users auto-ends on the panel after **60 seconds** (empty-room sweep;
the public list hides empty rooms at once). The menu has **Leave party** (the room keeps playing
for everyone else) and, for the host, **End party** (deletes the room, queue, chat and requests
for everyone). **Google sign-in is required** in the app: with nobody signed in, setup shows a sign-in card
instead of the create/join cards, and `PartyRepository` refuses create/join too. The **party
display name** defaults to the Google account's name (then the email's first part) and anyone can
change it any time from the ⋮ menu → **Your name** (saved in the `listen_party` prefs as
`display_name` and re-sent with the join, which the deployed panel already applies to the member
row, so new chat bubbles use it at once; renames work against today's panel). There are now
**twelve looks** (Ocean, Galaxy, Forest, Candy, Fire and Aurora added to the original six).
Guests can **ask for a look** from the Requests tab; the host approves or declines it like a song
request (the panel then applies the theme). When approval is off and the panel sends
`can_control`, guests get the host's transport, seek slider, queue jumps and **Add to end** (no
Play next), and their phones report room state like the host does (`PartySync` guest branch) —
hidden entirely until the panel sends the flag. The app talks REST to `/api/v1/party` through
Vercel (which proxies to the standalone Render party service, `spotineil-party`) and, with
`PARTY_WS_URL` set, a WebSocket **straight to that service** (`/api/v1/party/ws`, header
`x-api-key`): every accepted room change arrives as a fresh snapshot within a round-trip,
ordered by the panel's `revision` (snapshots older than the last applied are dropped,
`isOlderPartyRevision` in `PartyProjection.kt`), with the 2 s REST poll as the automatic
fallback while the socket is down (reconnect backoff 1, 2, 4, 8 s, then 15 s, in
`PartyRepository`; the service's pings refresh this phone's presence, so no polls are needed
for the member list or the empty-room sweep while connected). The host reports state
immediately on every playback event (song change, play, pause) and at least every second
while playing (`shouldPushPartyState` throttles re-pushes so the phone's own broadcasts
cannot loop it), and opening the setup screen wakes the service once
(`PartyRepository.wakeUp`, direct Render call with the Vercel path as fallback). Blank
`PARTY_WS_URL`, or an older panel with no socket, leaves the app on polling only. Nothing
here is needed for normal playback.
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
| Immersive (the one full player) + landscape lyrics/video | Root-level full-screen cover layer in `feature/player/.../PlayerComponents.kt` (`FullPlayer`, button wired in `PlayerHost.kt`), opened for every song in Immersive by `SpotineilApp.kt` (`openYouTubePlayer` + safety redirect); `ImmersiveFixedLayout` in `feature/discover/.../free/YouTubePlayer.kt` kept only as a one-frame fallback behind that redirect; `core/ui/.../ImmersiveLyrics.kt` (`ImmersiveFullScreenLyrics`; landscape pill ±10 s + hide/show lyrics via `onSeekBy`); floating tap handling + origin-open animation in `feature/player/.../FloatingMiniPlayer.kt` (`onOpenPlayer`, Initial-pass tap) and `PlayerHost.kt` (origin scale); fill mode + no-music-video message in `core/ui/.../NowPlayingCover.kt` (`fill`); sharp artwork in `core/ui/.../HiResArtwork.kt` (`rememberHiResArtwork`) |
| Top player on scroll (mini bar under the header) | `feature/discover/.../free/TopPlayer.kt` (`TopPlayerElement`) |
| Music-video matching (official only; lyric/audio/etc. excluded) | `core/data/.../innertube/MusicVideoMatch.kt` (`pickMusicVideo`, `NOT_A_MUSIC_VIDEO`) |
| Seek clamp + outro watcher disarm on manual seek | `core/player/.../DefaultPlaybackController.kt` (`seekTo`, `SEEK_FOOT_MS`/`SEEK_GRACE_MS`), seek-bar drag keyed by song in `YouTubePlayer.kt` and `feature/player/.../PlayerComponents.kt` |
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
| YouTube Music locale/region + error text | `core/data/.../innertube/YouTubeLocaleSupport.kt` (what YouTube accepts, fallback en/US), `InnerTubeErrors.kt` (HTTP/timeout → `SpotineilException`); used by `InnerTubeModule.owner()` and `DefaultInnerTubeCatalogRepository.retry()` |
| App-icon shortcuts (dynamic, per build package) | `SpotineilApplication.registerShortcuts`, `WidgetLink` destinations in `app/.../widget/WidgetCommon.kt` |
| Automatic podcast downloads + download cap | `core/player/.../download/PodcastAutoDownloader.kt`, cap enforcement in `core/player/.../youtube/YouTubeDownloader.kt` (`enforceStorageCap`) |
| Voice search (Auto/Assistant + car mic) | `LocalPlaybackService` LibraryCallback `onSearch` (browse search) and `withUris` ("play X" arrives as one item carrying only `requestMetadata.searchQuery`), `CarModeScreen` mic in `feature/player/.../LyricsExtras.kt` |
| Voice commands (car, party and Home mic) | `core/model/.../VoiceCommand.kt` (parser), `core/player/.../VoiceCommandRunner.kt` (runs it), `core/player/.../VoiceMessages.kt`, mics in `PlayerHost.kt` and `feature/discover/.../FreeHome.kt`, speed command in `LocalPlaybackService` / `AudioEffectsController.setUserSpeed` |
| Lyrics widget | `app/.../widget/LyricsWidget.kt`, refresh loop in `WidgetUpdater.kt` |
| Widgets (Glance) | `app/src/main/kotlin/com/spotineil/app/widget/` |
| Quick Settings tiles (Shuffle Liked, Sleep timer, Party mode) | `app/src/main/kotlin/com/spotineil/app/qs/Tiles.kt` (`TileEntryPoint`, `SpotineilTile`, `ShuffleLikedTile`, `SleepTimerTile`, `PartyModeTile`), manifest services, `ic_tile_sleep` / `ic_tile_party`; sleep cycle `nextSleepTileOption` in `core/player/.../SleepTile.kt`; party start flag `PartyGate.requestStart` / `startRequested` / `consumeStartRequest` (`core/player/.../local/PartyGate.kt`), `WidgetLink.PARTY_MODE` and its `PlayerHost.kt` collector |
| Own-playlist voice source | `UserPlaylistSource` in `core/data/.../repository/UserPlaylistRepository.kt` (implemented by `UserPlaylistRepository`, bound in `DataModule`), used by `VoiceCommandRunner` |
| Settings UI / VM | `feature/settings/.../SettingsScreen.kt`, `SettingsViewModel.kt` |
| New-install default language (English) | `SpotineilApplication.seedNewInstallDefaults` (`language_seeded` marker in the `app_defaults` prefs + `isFreshInstall`), `SettingsRepository.setLanguageIfUnset` in `core/data/.../repository/SettingsRepository.kt`; pinned in `SettingsSeedDefaultsTest` |
| Themes (frosted and soft glass, midnight, sepia, accent palettes) | `core/designsystem/.../theme/Theme.kt` (`glassScheme`, `softGlassScheme`, `LocalGlass`, `LocalSoftGlass`, `glassBackdrop`, `opaqueBackground`), `ThemeMode` in `core/model/.../Settings.kt`, labels/previews in `feature/settings/.../SettingsScreen.kt` |
| Chosen background picture/video | `app/.../ui/AppBackground.kt` (Coil picture / looping muted ExoPlayer `TextureView`), `MainActivity` root, Settings → Appearance row and dialog in `feature/settings/.../SettingsScreen.kt`, `SettingsRepository.setBackground` (`background_uri`, `background_is_video`) |
| Google account row (sign in, switch account, sign out) | `feature/settings/.../PanelAccountRow.kt` |
| Panel client, account sync, sign in | `core/data/.../panel/{PanelClient,PanelRepository,PanelSignIn}.kt` |
| Shared playlists (code, sync, join) | `core/data/.../repository/SharedPlaylistRepository.kt`, `feature/discover/.../UserPlaylists.kt`, `FreeLibrary.kt`, panel `src/lib/collab.ts` + `src/app/api/v1/collab/` |
| Listen Party (full-screen room, chat, requests, themes, guest timeline, votes, recap, replies) | `feature/discover/.../free/party/{PartyScreen,PartyRecap,PartyViewModel}.kt`, `core/data/.../panel/{PartyRepository,PartyProjection,PanelClient}.kt`, `core/model/.../PartyRecap.kt`, `app/.../PartySync.kt`; REST via the Vercel proxy plus a direct Render socket, revision-ordered (see §11); panel routes `src/app/api/v1/party/{votes,recap}/route.ts` |
| Party/account panel follow-up (not deployed) | `Desktop\Spotineil-party-account-panel-prompt.md` — picture field, Google-only parties, new look keys, theme requests, `can_control` + guest state pushes |
| DLNA casting (discovery, file server, AVTransport) | `core/player/.../dlna/{DlnaDiscovery,DlnaCaster}.kt`, Devices sheet in `feature/player/.../PlayerSheets.kt` |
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
| Custom smart playlists (free library), built-in lists for free users | `core/model/.../CustomSmartPlaylist.kt` (`filterSmartPlaylist`, `CustomSmartPlaylistFile`), `core/data/.../repository/CustomSmartPlaylistRepository.kt`, `feature/discover/.../free/SmartPlaylists.kt` |
| Playlist folders + own cover picture | `core/data/.../db/Database.kt` (`PlaylistFolderEntity`, `folderId`/`coverPath` on `user_playlists`), `UserPlaylistRepository.kt` (`folders`, `createFolder`, `moveToFolder`, `setCover`), `feature/discover/.../free/FreeLibrary.kt`, `UserPlaylists.kt` |
| Automatic backup (local file on a schedule) | `core/model/.../AutoBackup.kt` (`AutoBackupPlan`), `app/.../AutoBackup.kt` (`AutoBackups`, `AutoBackupReceiver`), manifest `.AutoBackupReceiver`, rows in `feature/settings/.../SettingsScreen.kt` / `SettingsViewModel.kt` |
| Lyrics search (index + screen) | `core/model/.../LyricsSearch.kt`, `core/data/.../repository/LyricsSearchRepository.kt`, `lyrics_index` in `Database.kt`, `feature/discover/.../free/LyricsSearch.kt` |
| Followed artists + new releases | `core/model/.../FollowedArtist.kt` (`detectNewReleases`, `nextReleaseCheckAtMs`), `core/data/.../repository/FollowedArtistsRepository.kt`, `app/.../NewReleases.kt` (`NewReleases`, `NewReleaseReceiver`), `feature/discover/.../free/FollowedArtists.kt` |
| On this day | `core/model/.../OnThisDay.kt` (`onThisDayWindows`), `PlayLogRepository.onThisDay`, `feature/discover/.../free/OnThisDay.kt` |
| Blocked from autoplay | `core/model/.../AutoplayBlocks.kt`, `core/data/.../repository/AutoplayBlockRepository.kt`, player menu in `feature/discover/.../free/YouTubePlayer.kt`, row/dialog in `feature/settings/.../SettingsScreen.kt` / `SettingsViewModel.kt` |
| Keep downloaded | `core/player/.../download/AutoDownloader.kt`, `core/ui/.../KeepDownloaded.kt` |
| Podcast progress + per-show speed | `core/data/.../PodcastPlaybackRepository.kt` |
| Room database (version 7, AutoMigrations, schemas in `core/data/schemas/`) | `core/data/.../db/Database.kt` |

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
| **1.29.0** | 2026-12-25 | Listen Party votes, recap and share card, chat replies, join/leave notices, shared playlist presence and comments; new releases from followed artists, On this day, block from autoplay, import a text list; custom smart playlists, playlist folders, playlist covers, automatic backup, lyrics search; hearing protection, mono audio, A–B repeat, queue history and multi-select, sleep timer End of album / After N songs, audio quality; Quick Settings tiles, lock screen widget category, Android Auto Downloads, more voice commands; high contrast theme, reduce motion, bigger text sizes, Portuguese; fixed lighter startup, Settings black screen, opening the app no longer starts music by itself |
| **1.28.0** | 2026-12-18 | Listen Party video mode, seek bar matches the stream, Immersive cover follows the song, Support the Developer popup |
| **1.27.0** | 2026-12-17 | Listen Party real-time sync over WebSocket, faster host reporting |
| **1.26.2** | 2026-12-16 | Immersive cover is the one full player however a song is opened; portrait Immersive music video fills the whole screen again and a tap hides the controls, keeping only the song name, artist and lyric line at the bottom; Full screen button in every cover style and both Song and Video modes; Immersive videos stay bright (shade fades) with a Full-screen lyrics shade setting; music videos show faster (picture starts at offset 0 while the 12 s sound check runs, earlier warm-up, longer cache) and direct audio is used when YouTube demands attestation; landscape video background on the best-size player with the left mirror following the picture's own position; landscape Immersive ±10 s and hide-lyrics buttons, floating player expand animation; queue saved every 5 s; retry once on fresh stream URLs for video load and mid-play errors |
| **1.26.1** | 2026-12-15 | Themes back to the familiar set: the old see-through theme is now **Frosted glass** (same look) and a clearer **Soft glass** joins it; **your own picture or video behind every screen** (Settings → Appearance → Background, video loops muted and pauses with the app); new installs start in English; Search and Home fixed on phones whose language or country YouTube Music refuses (locale normalizer + one-time English (US) fallback), failed requests now say what happened instead of "Something went wrong.", first search waits longer on a slow connection; Share Spotineil moved under Support the developer; **Immersive cover** (fixed full-screen artwork, sharp hi-res art, landscape full-screen lyrics/video with a synced mirror player); **cover at the top when scrolling**; music videos retry stream resolve, quick compare and mid-play errors once on fresh URLs (and the retry now keeps the fresh stream); only real music videos count ("No music video found" otherwise); seeks clamp 1.2 s short of the end and a manual seek into the outro is respected; seek-bar drags are keyed by song |
| **1.26.0** | 2026-12-13 | Settings by category with search, intro/outro skip, daily timeline and listening goals, lyrics appearance, lyrics sync and saved lines, player buttons, gestures and fades, floating mini player, playlist cleanup, Google picture, Google-only parties with names, six more party looks, theme requests, guest control; fixed: Song/Video switch wrapping, cleanup removing the wrong song, floating player jumping on a second drag, empty search headers, button reorder, long-press gestures, lyrics buttons off small screens |
| 1.25.0 | 2026-12-12 | Listen Party, shared playlists, voice control (pause/next/seek/speed), floating Home mic, DLNA casting of local files, text size/font/colour, Midnight blue and Sepia themes, caption lyrics fallback, widget lyric line and seek; fixed: titles with control words ("play Stop This Train") paused instead of playing, "normal speed" forced episodes to 1×, volume stuck low after leaving a party mid-fade, unreadable text colours |
| 1.24.0 | 2026-12-11 | YouTube links open in the app, headphone-unplug fade, tap-to-seek lyrics, app-icon shortcuts, automatic podcast downloads, download storage limit, lyrics widget, car-mode and Assistant voice, queue in the account backup, party lock outside the app, Access Suspended screen; fixed: Google sign-in not showing until leaving the page (`singleTask`), account switch wiping the library on a failed read, restore clearing before reading, empty paged Local files on Android 11+; heartbeat no longer sends the song |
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
it on purpose. **Every debug build is tested here before hand-off** (§2, §10): start it in the
background as part of handing over a build, window visible, install the new APK, walk the changed
screens, then close it and say so. The owner may still prefer to test on their own phone as well —
the phone stays the authority for sound, true video smoothness/sync, PiP and real rotation.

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
3. **Emulator smoke test (§2, §8) — before the APK is handed over:** stop Gradle, start
   `Spotineil_Lite` in the background (window visible; call adb by its full path
   `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe` when it is not on PATH), install the new
   APK, launch it, and walk the screens the change touches, tapping by uiautomator label (§8)
   and saving screenshots. Clear logcat before launching and check it after for `FATAL`,
   `AndroidRuntime` and `MWV`. Any crash, exception or wrong screen: fix it, rerun the affected
   tests, rebuild, reinstall, and walk it again. Only then copy the APK to
   `C:\Users\Admin1\Desktop\Spotineil-debug.apk`. If the emulator cannot run, say so plainly in
   the report instead of handing over an untested build as tested.
4. If you added strings: check `values-es/`, `values-fil/` and `values-pt/` of the same module.
5. `./gradlew lintDebug --continue` if you touched manifests, permissions or resources.
6. **Stop and report** what you built, what the emulator showed, and what only the phone can
   still judge. **Wait for go.**
7. Once the APK is handed off, clean the generated outputs (§2, "Clean build leftovers after a build") so the laptop keeps its space.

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

- **Lighter startup (WorkManager on demand)** — the app itself never used WorkManager; it came only
  with Glance (home-screen widget sessions are work), and its default startup initializer started
  it and its `SystemJobService` on every launch. Now `AndroidManifest.xml` removes
  `androidx.work.WorkManagerInitializer`, `SpotineilApplication` supplies
  `getWorkManagerConfiguration()`, and `WidgetUpdater` drops the first value of each state flow so
  a launch no longer redraws every widget. Emulator (`Spotineil_Lite`, 2026-12-23): the merged
  manifest has no `WorkManagerInitializer`; the new APK opened Home with no app
  `FATAL`/`AndroidRuntime`/ANR line, and a cold launch after force-stop showed the Glance
  `SessionWorker` run and finish `SUCCESS` through the on-demand setup (a Spotineil Mini widget was
  on the home screen from earlier testing, so that widget work is expected; the case with no widget
  placed was not tried). The old startup ANR was seen under emulator memory pressure and did not
  come back, but a home widget still makes WorkManager start when its session runs, so a very slow
  phone with a widget can still be slow. Widget redraws on song play/pause, liked songs and history
  were not re-walked on the emulator after this change; nothing tried on a real phone.
- **Player and sound (hearing protection, mono audio, A–B repeat, queue history and multi-select,
  sleep timer End of album / After N songs, audio quality)** — unit-tested (`HearingGuardTest`,
  `AbRepeatTest`, `SleepTimerPlanTest`, `MonoAudioTest`, `QueueSelectionTest`,
  `AudioQualityMappingTest`, `SleepTileTest`, `PlayerViewModelTest`) and walked on the emulator
  `Spotineil_Lite` (2026-12-23) with the debug build: Settings → Playback showed **Volume cap**
  (picked 70%, it stayed 70% after reopening the dialog), **Loud listening reminder** (on),
  **Audio quality** (picked Low, then Normal) and **Mono audio** (switched on). Logcat
  `StreamQuality` lines on new songs showed `requested=Low mapped=LOW` (48 kbps),
  `requested=Normal mapped=AUTO` (137 kbps) and `requested=High mapped=HIGH` (128 kbps). The queue
  sheet showed a **Played** list, tapping a played song played it again, **Select** mode selected
  two songs, **Move to top** reordered them and **Remove** deleted the selected song. The karaoke
  header A–B button set A and showed the `A m:ss · B --:--` line, and the points cleared on the
  next song. The sleep sheet listed End of track, End of album and After 2 songs; **After 2 songs**
  showed "Stopping after 2 more songs" and playback paused on a later song; choosing **End of
  album** did not show its active line clearly on the slow emulator. No `FATAL`/
  `AndroidRuntime` crash or `MWV` line in logcat for the app (System UI ANR dialogs appeared
  during the walk, the known emulator fault, not the app). **Not judged on the emulator**: the
  sound of the volume cap, the mono mix, the B→A jump of A–B repeat by ear (only `AbRepeatTest`
  checks the jump rule), the audible sleep fade, the loud-listening reminder dialog (needs an
  hour at 80% or more volume; only `HearingGuardTest` covers the time rule) and **Move to end**.
  Nothing tried on a real phone.
- **`./gradlew build` cannot go green** — ~85 pre-existing lint errors in `core:player` (§3).
- **High contrast theme and Reduce motion** — `HighContrastThemeTest` checks the contrast targets
  for every accent; the debug build was walked on the emulator (`Spotineil_Lite`): High contrast
  Settings → Appearance, the Theme dialog (High contrast is the ninth entry and fits), Home, Now
  playing, Wrapped (empty state) and Listen Party setup (sign-in card; no Google account on the
  emulator) drew as flat black with white text and the lightened accent; Reduce motion stayed
  switched on after reopening Appearance, the Now playing cover stayed still across two
  screenshots, and with it switched off the Living cover moved again between two screenshots. No
  `FATAL`/`AndroidRuntime` app crash in logcat. **Not yet tried on a real phone**: every cover
  style under Reduce motion, the full-screen landscape lyrics with Reduce motion, the background
  video's still first frame, bottom-sheet and party-room motion, and battery/cost of the still
  background video are unjudged on the emulator (the emulator has no Google account for a live
  party room and no audio playback smoothness to judge).
- Emulator audio gaps — cause unknown, needs a phone to judge.
- Volume leveling judged only by ear.
- Car mode and karaoke polish — not systematically tested.
- Listening map and the two new widgets (Now playing with progress, Quick picks), and the
  equalizer / playlist file import — only compiled; not yet tried on a phone. Party mode has been
  tried on the phone (the owner's exit-passcode bug is fixed in the current build).
- **Text size, Font, Text color, the two new themes (Midnight blue, Sepia paper), the floating
  Home microphone with its listening animation, and the lyrics buttons kept on screen for songs
  without lyrics** — the emulator walk (2026-12-19) covered Huge (1.6×) with Manrope and Default
  text colour on Home, Search (typed query + suggestions), Library, Listening map, Daily timeline,
  Now playing, Lyrics panel, Karaoke full-screen, Wrapped recap + top-artist story card, Listen
  Party setup, and the Theme, Text size, Font and Text color dialogs; Gold + Serif at Huge was
  checked on Settings, Appearance, the Search box/suggestions and Wrapped. No `FATAL`/
  `AndroidRuntime` app crash. Not checked at Huge: the Listen Party room/chat and lyrics sheet
  (the emulator has no Google account), Queue, Liked Songs, own playlist, Downloads, the floating
  icon/bar mini player, release notes dialog, bottom sheets/snackbars, every cover style incl.
  Immersive, and the exported share images. Inline `sp` sizes and fixed colours over artwork now
  follow the settings as described in §5 "Look"; Glance widgets still do not. Nothing was tried
  on a real phone.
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
- **Chromecast / DLNA (feature 19)** — DLNA push is built (SSDP discovery + a small HTTP file
server with a 15 s read timeout + AVTransport SOAP in `core/player/.../dlna/`, listed in the Devices sheet) but compiled
only: never tried against a real TV/speaker. It can only send downloaded/on-device files — a
`ytmusic://` catalog stream only resolves on the phone (`RoutingDataSourceFactory`), so a
Chromecast or DLNA speaker cannot fetch it. Google Cast (the Cast SDK and its devices) is **not**
built; that row still opens Android's own cast settings.

**Social and Listen Party round (votes, recap, chat replies, join/leave notices, shared-playlist
presence and comments)** — built and compile on all three repos, but none of it has been
tried on a real phone, against the live panel, or with two phones. The emulator has no
Google account, so Listen Party rooms, chat, voting and the recap could not be exercised
there. The new panel parts (tables `party_votes`, `party_played`, `party_recaps`,
`shared_playlist_comments`, columns `party_messages.kind`/`reply_to`, routes
`POST /api/v1/party/votes`, `GET /api/v1/party/recap`, `/api/v1/collab/comments`, snapshot
fields `votes`, `added_by`, `kind`/`reply_*`, `active`/`active_count`) are **deployed**
(2026-12-25: `spotineil-web` `fc572a6` pushed to production, `spotineil-party` `c443aa6` built
on Render, the web migration ran). Still no test on a real phone or with two phones.

**Shared playlists** — the panel routes, the app side and the dialogs are built and compile
(panel `npm run build` passes, app modules compile), but nobody has tried a code on two phones,
nor against the live panel. The 4 s poll and the last-write-wins rule are unverified. **Listen
Party** — the v1 panel routes (create/join, `GET`, `state`, `tracks`, `DELETE`) are deployed.
The **v2 app** (dedicated screen, chat, requests with host approval,
party themes, 100-person cap, leave vs end, guest timeline projection) is built and compiles, but
its new panel routes and columns are **not deployed**: `/api/v1/party/chat`,
`/requests`, `/requests/decide`, `/settings`, `/leave`; `require_approval`, `theme`,
`party_messages`, `party_requests`; snapshot `server_now`, `member_count`, `host_present`,
`messages`, `requests`. Against today's panel, chat/requests/settings show "The party service
needs an update", approval is not enforced, and the room still dies 30 minutes after the host's
last push. Nobody has tried a two-phone party or the cap; `PartyProjection` is unit-tested
(`PartyProjectionTest`) only. The follow-up app round (party name, Public/Private with the
public list, the host "Your party" rejoin card with no code, back/Home/exit counting as leaving,
emoji into the chat box instead of auto-send, sender names on every bubble, the lyrics line and
sheet on the party card, immediate queue sync, and personal playback kept separate from party
playback) is built and compiles, but its panel half — `is_public`, `GET /api/v1/party/public`,
name/visibility in settings, the 60-second empty-room sweep and the playback clock separated
from queue edits — is only written up as a paste-ready prompt
(`Desktop\Spotineil-listen-party-public-panel-prompt.md`); it is not applied to `spotineil-web`
and not deployed. None of the new party behaviour (public discovery/join, auto-end, back-equals-
leave on a real phone, host shortcut rejoin, lyrics sync) has been tried on a phone or against
the live panel yet. The newest app round (the Google-only party gate, party display names and
rename from the ⋮ menu, six new looks, guest theme requests, and guest open control behind the
panel's `can_control`) is built and compiles but likewise untried on a phone; renames work
against today's panel (the join route updates the member name), while the new look keys, theme
requests and `can_control` answer "The party service needs an update" or stay hidden until
`Desktop\Spotineil-party-account-panel-prompt.md` is applied. The same goes for the Settings
search, the Visit-the-site button and the Google picture (the picker path supplies it at once;
the browser path needs the panel to return `picture`). The same goes for the **floating mini
player modes** (Settings → Music Player Display): the overlap math is unit-tested
(`FloatingLayoutTest`), but dragging feel, tap-vs-drag behaviour, the mic step-aside on a real
phone, and the remembered spot across rotation/restarts have not been tried on a device yet.
- **Listen Party real-time sync (1.27.0)** — the socket, revision ordering, wake call and
  faster host reporting are built and unit-tested (`PartyProjectionTest`: revision drop rules
  and the push cadence), and the server half (Render broadcasts, per-member snapshots,
  revision bumps) passed local two-client socket tests against a throwaway database before
  this build. On the emulator the 1.27.0 debug build was installed and walked to the party
  setup screen (which fired the direct wake call, `200` in logcat) but stopped at the Google
  sign-in card — the emulator has no Google account, so create/join/chat/requests and a
  two-phone party have **not** been tried with this build, on a phone or against the live
  Render service, and no drift comparison against the old polling build has been measured.
  The socket also cannot be exercised until the server changes are deployed (web schema
  first, then the Render service); until then the app falls back to polling by design.
- **Immersive cover, the top bar, the seek fix and first-search reliability** — the owner tried
  the first Immersive build on their phone (2026-12-15) and asked for: no island pill (bar only),
  Up next hidden in Immersive, the music video in landscape, no lyric/audio videos shown as
  "Video", forward seeks that sometimes skipped the song, and new-user search failures. A second
  round, also from the phone, replaced the separate pinned-background Immersive design (its
  gestures never fired behind the scrolling column, and it did not exist on the regular full
  player reached via the mini player) with the same layout as the other styles on both players,
  probed hi-res artwork, and the landscape video as background and in the left square (no cover
  image there). Built:
  the top element is only the mini-player bar (the cutout decision was removed), Immersive is now
  the one full player only (a song opens `PlayerHost`/`FullPlayer` however it is started — first
  play or mini player — with the down-chevron / car / party / sleep / ⋮ header, the Song/Video
  row, the bottom action row and no bottom bar over it; `YouTubePlayerRoute` is kept out of
  Immersive by `SpotineilApp.kt`, with a safety redirect if it is already on screen; the full
  player's negative-padding/shared-element cover crashed the app on return via the mini player
  and is gone), landscape shows the ready music video surface as its
  dimmed background with
  the fitted video square on the left (or the "No music video found" message in its place),
  lyric/audio/visualizer/karaoke/instrumental videos never match as a music video
  (`NOT_A_MUSIC_VIDEO`, unit-tested in `MusicVideoMatchTest` together with the on/off restore in
  `ImmersiveCoverSettingsTest` and the hi-res candidates in `HiResArtworkTest`), seeks are clamped
  short of the end and disarm the outro skip, and the Innertube locale fallback now also fires on
  403. Still **not re-tried on a phone** after these fixes. What to check: the app no longer closes
  on back-then-return via the mini player in Immersive (repeatedly, and after switching style while
  open); Immersive is the same full player however a song is opened (first play from Home/Search
  and reopening from the mini player look identical, cover the bottom bar, and switching the style
  to Immersive while the YouTube player is open redirects without a crash or a loop), with the
  header over the artwork, controls readable over bright/dark covers and video in every theme
  (white foreground over the scrim), fitting small screens and large text without scrolling or
  clipping, with long-press, swipes,
  tap-for-video and the customizable gestures landing on the empty artwork; the Continue listening
  card saving the spot and resuming there in Immersive; and sharpness of the
  probed artwork (including
  a video with no maxres image, and over a custom background) on small screens, large text and
  two-pane; the landscape video surface handing over between portrait and landscape (and back)
  without a frozen or doubled picture — the landscape full-screen background now plays on the
  main player (best size) while the small left square plays on a second, smallest-size mirror
  player synced in `MusicVideoPlayer.follow` to the main picture's own
  position and speed (seeking only when both players are ready, at most once per 1.5 s; following
  the song clock instead left it seconds behind after a seek, because a jump aims the main
  picture ahead on purpose — a shared surface texture also made the left copy a slideshow: the
  two views steal each other's frames), which must be verified on a
  phone for smoothness, sync and cost (the mirror opens lazily only in landscape and releases on
  close; if it stutters there, drop its resolution further or fall back to background-only); the
  "No music video found" message for songs with only a
  lyric/audio version; seeking
  forward (drag, ±10 s buttons, lyric-line taps, with outro skipping on and off, playing and
  paused) never advancing the song by itself; and a truly fresh install searching successfully on
  phones set to English (Philippines), Filipino (PH), Spanish, Arabic (Saudi), Chinese (mainland)
  and English (US) — the accepted language/region lists were last checked 2026-12-14 and may go
  stale, which is what the one-time English (US) fallback in `retry()` covers.
  **Emulator smoke test 2026-12-16 (`Spotineil_Lite`, this build):** installed and walked through
  Immersive first-play vs reopening (identical full player), the landscape ±10 s buttons and
  hide/show lyrics (background-only, dim eased back), the floating icon tap → bar, bar drag and
  Play button, tapping the bar opening the player growing out of the bar's spot (caught
  mid-animation in a screenshot), and kill-mid-song → relaunch restoring the spot (0:33 → 0:32)
  after the 5 s periodic queue save was added for it. No `FATAL`/`AndroidRuntime`/`MWV` in
  logcat; the early System UI ANRs were the documented emulator boot overload (§8). Still
  **phone-only**: sound, true video smoothness/sync (landscape was tested in Song/artwork mode,
  not with a playing music-video mirror), PiP, real rotation, and how the origin animation
  feels. Tester note: tap by uiautomator label or a pixel-measured centre — eyeballing
  screenshot coordinates missed the 98 px floating icon by ~90 px three times (it has no
  semantics node), which looks exactly like a tap-through bug.
  **Evening video-fix retest 2026-12-16 (same AVD, clean build):** direct audio is confirmed
  working on the emulator (`audioDirect … usable=true`; the attestation failure is gone), but
  preparation could not finish within a song on the slow guest (the quick and full soundtrack
  compares need more CPU than the emulator gets; a song ending cancels it), so a real Video
  switch was **not** seen on the emulator. 301 unit tests pass, `lintDebug` (core:ui,
  feature:player, feature:discover, feature:settings) and detekt are green, and the final smoke
  launch had no `FATAL`/`AndroidRuntime`/`MWV`. **Phone check needed**: switch to Video on a song
  that failed before and confirm it follows the song with the direct-audio change; if a slow
  phone is like the emulator, the first preparation needs time (or a retry).
  **Video-start speed-up 2026-12-16 (in 1.26.2):** the picture now starts at offset 0 while
  the sound check runs (option 1), the quick check is 12 s, the warm-up starts at 0.5 s on any
  connection unless Data saver is on, outlines/streams/timelines stay cached longer. Unit tests
  and a debug build pass; the visible effect (fast first picture, one correction jump on videos
  with a long intro) is not yet seen on the emulator or a phone.
  **Immersive video brightness 2026-12-16 (in 1.26.2):** the portrait Immersive shade now fades
  out while a music video shows (artwork keeps its shade), the landscape Immersive screen has no
  dim layer over a video at all (background, left square and lyrics clear; artwork still dimmed),
  and the lyrics shade is a user setting (`LyricsShade`, Settings → Appearance → Lyrics appearance →
  Full-screen lyrics shade, Off by default). Compiled and unit-tested; the look is not yet seen
  on a phone.
  **Immersive video quality + portrait tap-hide 2026-12-16 (in 1.26.2):** the portrait Immersive
  video now covers the whole screen edge to edge again (`fill = true`, centre-cropped), as the
  owner asked; earlier it was changed to fit the screen width whole because the crop looked soft
  on the phone. In landscape full screen the background uses the main (best-size) player and the
  small left square uses the smallest-size mirror (swapped). In portrait Immersive the overlay
  starts visible while a video plays (title, lyric line, Full screen button included); a tap on
  the video hides the controls with a short fade and leaves only the song's name, artist and the
  line being sung at the bottom over a dark gradient; a tap again shows everything. The small
  video controls are not used in Immersive. The Full screen button beside the Song/Video switch
  now shows in every cover style and in both Song and Video modes. Compiled and unit-tested; not
  yet seen on a phone.
The same goes for **manual lyrics sync offsets, saved lyric lines, customizable player
gestures and custom playback fades**: compiled, linted and unit-tested where pure (serde +
controller compile; the fake in `PlayerViewModelTest` covers the new settings calls), but
gesture conflicts (double-tap vs the cover's video tap, vertical swipes vs cover skip),
fade timing by ear, and the saved-lines sheet have not been tried on a phone yet. The same goes
for the **category-based Settings** (row `testTag`s kept, but anything tapping a row straight
from the root page now needs one extra tap into its category), **intro/outro skipping**,
**daily timeline and listening goals** (streak math is unit-tested in `ListeningGoalsTest`;
the reminder alarm is compiled only), **lyrics appearance**, **player button layout**, and
**playlist cleanup** (unavailable detection leans on `videoById` returning null for a missing
video, so a false positive is possible — which is why nothing is ever removed unapproved).
- A plain M3U written by another app only plays here when its lines are YouTube links or direct
  audio URLs; Spotineil's own M3U keeps every song exactly.
- **The YouTube Music locale fix (1.26.1)** — the language/country mapping and the error text are
  unit-tested (`YouTubeLocaleSupportTest`, `InnerTubeErrorsTest`) and the app compiles, but search
  has not been tried on a phone set to English (Philippines) or to a country YouTube Music does
  not serve (Macau, mainland China). The safety-net retry after a 400 is unverified on a device;
  the accepted language and country lists were checked against WEB_REMIX on 2026-12-14 and may
  change. The **Share Spotineil** move (footer below Support the developer, not in General —
  the row was still in General in the first Immersive builds) is compiled only, not seen on a phone.
- **The English default for new installs (1.26.1)** — the seed, the `language_seeded` marker and
  the fresh-install check (`firstInstallTime` vs `lastUpdateTime`) are compiled, and the seed helper
  is unit-tested (`SettingsSeedDefaultsTest`, 6 tests), but nobody has uninstalled and installed on a
  phone yet. What to check there: a fresh install on a Spanish/Filipino phone opens in English,
  Settings → General → Language shows English, picking Automatic, Español or Tagalog and reopening
  keeps it (no English flash), and installing over an existing app leaves its language alone. The
  DataStore is written with `runBlocking` on the first launch only, so that first cold start may be
  a few milliseconds longer (the language does not flash: AppCompat has it up front).
- **The 1.26.1 themes and background** — **Frosted glass** and **Soft glass** (`Theme.kt`) and the
  Settings → Appearance → Background picker with `AppBackground` are compiled and linted, and the
  settings are unit-tested where pure, but none of it has been seen on a phone. What to check:
  Frosted glass looks exactly like the old Soft glass; Soft glass shows the backdrop through its
  panels; a picked picture and a picked video both appear behind every screen; the video fills the
  screen without bars, loops and pauses when the app is left; text stays readable over a bright
  picture; the full player still covers the background; and the choice survives a restart (the
  persisted permission) and does not ride into the account backup.
- Full 4K video download — never confirmed end to end.
- Animated cover fallback behaviour — unverified.
- **Google account sign in** — the browser round trip, the automatic return to the app and the
  library replaced when a different account signs in are built and compile, but the owner has not
  confirmed them on a phone. Sign out, Switch account (in the dropdown beside the account) and the
  Settings rows were compiled only; the dropdown layout has not been seen on a phone yet. The row
  updates itself: `PanelRepository` listens to the saved prefs keys and pushes every new account
  into `account`, so a sign-in finished in the browser or the picker shows at once, with no screen
  change and no scroll (`refreshAccount` stays as a fallback, and the row polls it for a minute
  after the browser opens). Panel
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

- **Feature 5 — widgets and system (tiles, lock screen widgets, Android Auto Downloads, voice commands)**:
  unit tests pass (`SleepTileTest` 5, `VoiceCommandsTest` 14 incl. the new phrases and `matchPlaylist`,
  `VoiceCommandRunnerTest` 8, `PlayerViewModelTest` 5 with the new `FakeUserPlaylists`); `app:lintDebug`
  and `core:player:lintDebug` show no MissingTranslation (core:player still has only its 85 old
  `UnsafeOptInUsageError` findings). Emulator walk (`Spotineil_Lite`, API 33, debug build): all three
  Quick Settings tiles appear in the edit list and the panel with their icons and labels; Shuffle Liked
  with no liked songs opened Liked Songs, and after a song was liked it restarted playback at 0:00 and
  the tile showed active ("Playing"); the Sleep timer tile stepped Off → 15 → 30 → 60 → End of track →
  Off, showed "15 min left" and "14 min left", and a timer set from the tile showed in the player's
  sleep sheet ("Stopping in about 12 min"); a 5-minute timer picked in the sheet then showed Off in the
  tile after the player paused (the sheet's 5-minute pick and the tile's cycle beyond the 15/30/60 match
  rule were not seen settling — check on a phone); the Party mode tile opened the full player with the
  "Set a 4-digit passcode" dialog and showed active "Locked" after the passcode was set; no
  `FATAL`/`AndroidRuntime`/`MWV` in logcat for Spotineil. `dumpsys appwidget` confirmed
  `widgetCategory=3` (home_screen + keyguard) for the debug build's Now playing, Player, Quick actions
  and Lyrics widgets; the other five stay `1`. **Not tested here**: the lock screen itself (the API 33
  emulator has no lock screen widget picker — only a phone that offers lock screen widgets can judge
  it), the Android Auto tree (no car or Desktop Head Unit; only the service and browse code compile
  and the download/playlist paths are unit-tested logic only), a real microphone (the emulator has no
  audio input, so the new spoken commands were not said into the mic; the heart tapping on the player
  showed like/unlike changes the heart, and the runner was tested with fakes), tile behaviour on a
  real launcher/phone, tile refresh timing while the panel stays open (the tile refreshes on open,
  150–600 ms after a tap, and every 30 s for the sleep timer), and the logged-in Spotify shell (the
  party tile only opens the app there; not tried, no Spotify account on the emulator).

**When in doubt: stop, report what you found, and wait for the owner's go.**
