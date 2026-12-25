# Changelog

All notable changes to this project are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/).

## [1.29.0] - 2026-12-25

### Added
- **Listen Party queue voting**: a small thumb-up pill on upcoming songs ("Want this next") sends a vote to the panel and shows the count; your own vote is filled, the host also sees the voters' names under the row. The queue order never changes by itself. Hidden when the panel sends no votes.
- **Party recap and share card**: when a party ends, the phone fetches the recap once and shows the played songs, top people who added songs, host and date; Share draws a 1080×1920 PNG card and opens the share sheet. No recap on an older panel (404).
- **Party chat replies and join/leave notices**: long-press a chat bubble to reply (the reply shows a small quote of the original); the composer shows who you are replying to with a close button. Join and leave notices appear as small centered text.
- **Shared playlist presence**: "N people are editing now" with a small green dot under the song count and in the share dialog when two or more people touched the playlist in the last 20 s.
- **Shared playlist song comments**: a comment button on each row of a shared playlist opens a sheet with the song's comments (newest 100), lets you add one (up to 200 characters) and delete your own; refreshes every 4 s while open. Panel only; an older panel hides it.
- **High contrast theme**: a flat black theme with pure white text, bright borders and an accent that is lightened until it reads clearly on black. It ignores a chosen background picture or video and the Text color setting, and keeps your Font and Text size.
- **Reduce motion**: a switch in Appearance that stops decorative movement: moving cover styles and the cover visualizer, animated artwork, skeleton shimmer, the moving background video, Wrapped scale/float/count-up, party light beams and glow, the floating mini player bars and press scale, the Home microphone rings, and lyric line transitions. Scrolling, highlighting and all features still work. The theme list in Settings and the appearance controls follow.
- **Bigger text sizes**: Appearance → Text size now offers **Extra large** (1.4×) and **Huge** (1.6×) besides Small, Normal, Large and Larger. Full-screen lyrics and karaoke, party chat and party lyrics, the Wrapped story and recap numbers, the free search box and Home tiles now follow the Text size setting too. Fixed-height tiles, buttons and the mini player bar grow with the text instead of clipping, and lyric lines stay within a readable size when the app text size and the lyrics size are both large.
- **Text colour and Font reach more screens**: the free search box now uses the theme colours and chosen text colour instead of a fixed white box; fixed white text stays only over artwork, video or a dark scrim (party themes, Wrapped story cards, karaoke, mini player bars).
- **Portuguese language**: a new Language option, **Português**, with translations of every screen in all 14 modules and an entry in Android 13+ per-app language settings. The translations are machine drafts and still need a native review; the recipe for the next language is in `CLAUDE.md`.
- **Quick Settings tiles**: three new tiles for the phone's Quick Settings panel. **Shuffle Liked** starts your Liked Songs shuffled without opening the app (when nothing is liked yet, it opens Liked Songs). **Sleep timer** steps through Off, 15, 30 and 60 minutes and End of track, shows how many minutes are left, and stays in step with the sleep timer in the player. **Party mode** opens the player and shows the passcode dialog to start party mode, and says **Locked** while party mode is locked.
- **Lock screen widgets**: the small widgets (Now playing, Player, Lyrics and Quick actions) can also be offered on the lock screen on phones that support lock screen widgets. Android 13 and 14 phones do not offer third-party lock screen widgets, and Android 15 added them only for tablets; Android 16 QPR1 and later offer them on some phones, depending on the phone maker.
- **Android Auto**: a **Downloads** folder in the car shows only the songs you saved, next to Liked Songs, Your playlists, Recently played and On this device.
- **More voice commands**: say “shuffle my liked songs”, “play my playlist Road Trip”, “like this song” or “unlike this song” to the mic on Home, in car mode or in party mode. Spotineil answers in a short line, for example “Playing playlist “Road Trip””, “You have no liked songs yet” or “Added “…” to Liked Songs”.
- **Hearing protection**: Settings → Playback now has a **Volume cap** (Off, 90%, 80%, 70%, 60% or 50%) that keeps every playback volume below the full volume of the phone — fades, the sleep fade and crossfade included — and a **Loud listening reminder** switch. After an hour of listening at 80% or more of the phone's volume, the player shows a reminder with **Lower the volume** and **OK**. The cap starts Off and the reminder starts On.
- **Mono audio**: a switch in Settings → Playback that mixes left and right channels, so both are heard in one earphone. The crossfade tail player follows it too. Takes effect from the next song.
- **A–B repeat in karaoke**: a repeat button in the karaoke header sets point A, then point B, and loops playback from B back to A for practice. Long-press clears it; changing the song also clears it. A small line shows the A and B times.
- **Queue history and multi-select**: the queue sheet now has a **Played** list above Now playing — tap a song to play it again. For on-device queues, **Select** (or long-pressing a row) enters selection mode: select all, move the selected songs to the top or the end, or remove them. The current song and played songs are never selected.
- **More sleep timer ends**: the sleep sheet now offers **End of album** (stops when the next song is from another album or the album ends) and **After 2, 3, 5 or 10 songs** (counts down songs and fades out at the end of the last one). The sleep timer tile treats them like End of track: one tap turns them off.
- **Audio quality**: Settings → Playback → **Audio quality** offers Low, Normal or High (default High) for songs streamed from YouTube Music, to save mobile data. Lower quality uses less data; the change applies from the next song. Downloads, music videos and local files are unchanged. YouTube decides what it offers at each quality, so Normal may sound the same as High on some songs.
- **Custom smart playlists**: Your Library → **Smart playlists** now has the six built-in lists (Recently added, Never played, Top this month / year / all time, Forgotten gems) worked out from Liked Songs and your play log, plus **New smart playlist**: pick an artist, the year a song was added, played in the last N days, not played in the last N days, and the shortest and longest length. The list is worked out on the phone every time it opens; Edit and Delete are in the menu of the person's own lists. Custom smart playlists ride in the backup file.
- **Playlist folders**: Your Library → **New folder** makes a folder; a folder opens and closes its playlists inline and can be renamed or deleted (its playlists stay in Your playlists). Each playlist's menu has **Move to folder…** with No folder, every folder and New folder. Folders and each playlist's folder ride in the backup file.
- **Playlist cover picture**: a playlist's menu can **Choose cover picture** (kept as a small file inside the app, so it survives restarts) or **Remove cover picture**. Without one, the first song's artwork shows. The cover shows in Your Library, the Add to playlist sheet and the playlist header. Covers stay on the phone and are not in the backup.
- **Automatic backup**: Settings → Data → **Automatic backup** saves the backup file to a local file you pick, **Daily**, **Weekly** or **Monthly**, with **Back up now** and the time of the last backup. A note says your library also saves to your Google account while you are signed in. Android alarms do not survive a reboot, so the app re-arms it on each start.
- **Lyrics search**: Your Library → **Find by lyrics** checks the lyrics of your Liked Songs and own playlists (the same LRCLIB and caption lookup the player uses) and finds a song by a word in its lyrics, showing the matching line. Tap a result to play it. The index is kept by Clear cache.
- **New releases from followed artists**: follow an artist on their page (**Follow** / **Following**) and open Your Library → **Followed artists** to see them and their new albums and singles; new ones also show on Home as **New releases**. Spotineil checks followed artists once a day at about 09:00 and posts a notification when something new appears; the first check only remembers what is already there. Nothing leaves the phone, and followed artists ride in the backup file.
- **On this day**: Your Library → **On this day** shows the songs you played on this date last year and last month, most played first, with Play and Shuffle for each. Worked out on the phone from the play log only.
- **Block from autoplay**: in the YouTube player, **Don't play this artist** and **Don't play this song** keep them out of radio, Play similar and the automatic queue. Settings → Library → **Blocked from autoplay** lists them with **Unblock** and **Clear all**. Phone-only, not in the backup.
- **Import a text list**: Your Library → **Import playlist** now also reads a plain text file of `Title - Artist` lines and searches each song on YouTube Music, adding the ones it finds and saying how many it could not find.

### Fixed
- **Lighter startup**: the home-screen widgets' background job service (WorkManager) no longer starts on every launch. It starts only when a widget needs an update, and a widget is not redrawn on launch unless its song, liked songs or history changed.
- **Settings and Account no longer open on a black screen**: opening Settings (or its Account page) now always shows the page on the first try. Repeated taps on a Settings button no longer open two Settings pages on top of each other, a still-open full player overlay no longer covers Settings, and the saved settings are read before the page draws. While they load, the page shows a loading spinner instead of an empty screen; if the read fails, it shows a message with **Try again**, and Back still works. A failed download-size measurement no longer stops the storage summary, and the Google sign-in row reports a failure instead of stopping the app. Opening Settings again right after Back no longer leaves an empty page with only the bottom bar: a tap that arrives while a page is still fading in or out is now ignored instead of starting a navigation in the middle of the transition.
- **Opening Spotineil no longer starts music by itself**: a stream error on the saved song restored at launch could make the player skip ahead and start playing without a tap. A failed stream while paused now stays paused. Closing Spotineil from the recent-apps screen stops playback, while minimizing the app or switching apps keeps background playback running. Reopening restores the last song paused where it stopped, and tapping Play starts it as usual.

## [1.28.0] - 2026-12-18

### Added
- **Support the Developer popup**: after 100 minutes of actual music playback, Spotineil can show a friendly card asking whether the listener would like to support the developer. **Support the Developer** opens the existing support page from Settings, and **Maybe Later** or the close button dismisses it. Listening time is counted only while music is really playing, continues in the background, and is saved across sessions. The popup waits while the full player, Immersive, full-screen lyrics or video, Listen Party, PiP, offline screen, song menu or a launch dialog is open.
- **Listen Party video mode**: the host can switch the room between **Song** and **Video** on the party card. Every phone in the party shows the current song's music video, with a full-screen button that turns the phone sideways. Guests without room control can watch full-screen but cannot change the room's playback. Turning the party to Song restores each phone's own Song/Video choice.
- **Listen Party seek bar matches the stream**: the party card now uses the player's real song length, so the end of the bar is the end of the song.

### Fixed
- **Immersive cover follows the song**: the sharp artwork lookup now resets to the new song's own picture at once, so Immersive and the landscape full-screen lyrics no longer keep the previous song's cover after Next, Previous, auto-advance or picking another song.
- **Dragging the party seek bar forward no longer skips to the next song**: a seek is reported to the room at once whether the song is playing or paused, and guests stay on the current song through its end while the update arrives.
- **Listen Party music video now plays on every phone**: the party card composes the video view as soon as the video is ready, so the spinner no longer stays forever. A loading circle sits over the picture until it shows; when the song has no video or the video fails, the card says so and offers **Try again** instead of loading endlessly.
- **Cover artwork follows the song at once**: the cover image is a fresh picture per artwork URL, so Next, Previous, auto-advance, picking from the queue or a party song change always shows the right artwork without reopening the player.

### Changed
- **Full-screen lyrics left side shows the cover style**: in Song mode the left square of the sideways full-screen view now shows the song's cover in the chosen cover style with the chosen visualizer, instead of only the title and artist. The music video keeps its own layout and full screen.

## [1.27.0] - 2026-12-17

### Added
- **Listen Party real-time sync**: party changes (host play/pause/seek and song changes, chat, requests, settings, joins and leaves) now reach every phone in the room over a live connection within about a second instead of at the next poll, with snapshots ordered so a late answer can never rewind the room. When the connection is down the app polls as before, and older builds keep working with no update.

### Changed
- **Party hosts report faster**: the host phone now reports play, pause and song changes immediately and keeps the room's position fresh every second while music plays, so guests drift less. Opening the Listen Party setup also wakes the party service first, so creating or joining does not wait on it starting.

## [1.26.2] - 2026-12-16

### Added
- **Immersive full screen controls + floating player animation**: in the sideways Immersive view, the bottom pill gains back/forward 10 seconds and a hide-lyrics button — hiding leaves only the background video (or artwork) showing, more clearly than before, and tapping again brings the words back. Tapping the floating mini-player bar now opens the full player growing out of the bar's own spot on screen.

### Changed
- **Immersive is the same full player however you open it**: starting a song in the Immersive cover opens the one full player (the same screen the mini player expands to, with the car, party and sleep buttons in the header), so Immersive looks exactly the same however you open it.

### Fixed
- **Immersive music video fills the whole portrait screen**: in the portrait Immersive cover the video now covers the whole screen edge to edge behind the player again. In the sideways full-screen lyrics view the big background video now uses the best quality player (the small left square keeps the small one), so the full-screen picture is sharp too.
- **In portrait Immersive, tapping a playing video hides the controls, keeping the song and the lyric**: the title, artist, lyric line, seek bar, buttons and the Full screen button start visible while a video plays. A tap hides all of them with a short fade; only the song's name, artist and the line being sung stay at the bottom over the video. Tapping again brings everything back. The Full screen button opens the landscape view with the left video and the lyrics again, as before.
- **Full screen button in every cover style**: the Full screen button beside the Song / Video switch now shows in every cover style and in both Song and Video modes, not only in Immersive.
- **Immersive music videos stay bright and clear**: in the Immersive cover the dark shade over the screen now fades away while a music video plays, so the video keeps its real colours and quality like in the other cover styles (artwork keeps its shade). In the sideways full-screen lyrics view the video also plays with no dim over it — background, left square and lyrics — and the shade behind the lyrics is yours to choose: Settings → Appearance → Lyrics appearance → **Full-screen lyrics shade** (Off, Light, Medium, Dark, Solid dark; Off by default).
- **Music videos show faster**: the picture now starts right away, at the song's own position, and moves to the matched spot as soon as the sound check returns — it no longer waits for the whole check first. The check uses about 12 seconds of sound instead of 36, starts earlier (on mobile data too, unless Data saver is on), keeps what it already worked out for longer (resolved streams for 30 minutes, soundtrack outlines for a week), and does not wait behind the song's own loading.
- **The landscape video copies play smoothly together, at the same moment**: the background and the left-hand video in Immersive full screen ran from one shared decoder output, which made one of them a slideshow; the background now has its own small player, following the left-hand picture's own position and speed (it used to follow the song clock, so after a seek it sat seconds behind). Continue listening also keeps its spot in Immersive now, saved while the song plays instead of only on the YouTube player screen.
- **The queue keeps its spot when the app is killed mid-song**: the last queue is now saved every 5 seconds while music plays (it used to save only on a song change or pause), so closing Spotineil part-way through a song and reopening resumes there instead of from the start.

## [1.26.1] - 2026-12-15

### Added
- **Immersive cover**: a new cover style where the artwork fills the whole screen behind Now playing (the music video does too, when you tap it), with the header and every control inside it over the picture — a fixed layout fitted to your phone's screen, with the same buttons and gestures as every other style, on the search player and on the regular full player alike. The artwork is loaded at full size so it stays sharp. Its Full screen button turns the phone sideways: the music video playing dimmed behind everything and fitted into a square on the left, synced lyrics on the right. Pick it on the cover sheet (touch and hold the cover) or in Settings → Appearance → Immersive cover; turning it off brings back the style you had before.
- **Cover at the top when scrolling**: on Now playing, once the cover has scrolled away, the mini-player bar appears under the header (cover, title, artist, Play/Pause, Next and the progress line). Tap it to jump back to the cover. On by default; Settings → Playback turns it off.
- **Soft glass**: a new theme whose panels you can see straight through, so your own picture or video — or the theme's colour when you have not set one — is what the app is drawn on. Settings → Appearance → Theme.
- **Your own background**: pick a picture or a video from your phone and it sits behind every screen. A video loops silently while Spotineil is open and pauses as soon as you leave it, so it never plays in the background. Full-screen views like the player still cover it with their own artwork. Settings → Appearance → Background.

### Changed
- **Frosted glass**: the see-through theme Spotineil had before is now called **Frosted glass** and looks exactly the same, so a phone that had it keeps the look. The new **Soft glass** is clearly different: almost no panel, its own neutral charcoal backdrop, and your picture or video showing straight through.
- **New installs start in English**: a freshly installed Spotineil opens in English even when the phone itself is set to Spanish or Filipino. A phone that updates keeps whatever language it had. Settings → General → Language still offers Automatic, English, Español and Tagalog.
- **Share Spotineil moved out of General and onto the support footer below Support the developer**, where the other links to the project live.

### Fixed
- **Music videos that exist now load instead of failing**: switching to Video no longer gives up with "Couldn't play the music video" on the first hiccup — stream resolving, soundtrack alignment and mid-playback errors each retry once on fresh stream URLs before anything is shown as failed.
- **The landscape video copies play smoothly together**: the background and the left-hand video in Immersive full screen ran from one shared decoder output, which made one of them a slideshow; the background now has its own small synced player.
- **Returning to the player in Immersive no longer closes the app**: tapping the mini player after going back crashed Spotineil when the Immersive cover was on.
- **Switching to Video only shows a real music video**: lyric, audio, visualizer, karaoke and instrumental videos no longer count as a song's music video. When a song has none, the player says "No music video found for this song" instead of showing some other video.
- **Seeking forward no longer skips the song**: seeks stop short of the very end, a manual seek into a song's outro no longer triggers the outro skip, and a seek-bar drag left over from the previous song can't seek the next one.
- **First search for new users**: when YouTube Music refuses a phone's language or country (400 or 403), the app now switches itself to English (US) and retries within the same request, so search works from the first try instead of showing an error.
- **Search said "Something went wrong." on many phones**: YouTube Music refuses a phone language or country it does not serve (English (Philippines), English (Canada), Arabic (Saudi Arabia), Macau, and others) with an error for every request, so search, Home, charts, artist pages and suggestions all failed. The app now asks YouTube Music in a language and country it accepts and, if it is still refused, switches itself to English (US) and tries again — search works from the first try.
- **A failed YouTube request now says what happened**: the music service having trouble, or no connection, is shown instead of the catch-all "Something went wrong."
- The first search no longer gives up quite so early on a slow connection.

## [1.26.0] - 2026-12-13

### Added
- **Settings by category**: Settings now opens like a phone's Settings app — your account card on top, then Account, Appearance, Playback, Downloads, Listening, Library, Data and General, each with its own page. Search still finds everything.
- **Skip intro/outro**: the player's ⋮ menu sets how much of a song's start to jump over and where its outro begins, saved per song. Global on/off switches and defaults live in Settings → Playback, with a list of saved songs to manage.
- **Daily timeline**: from the listening map's clock button (or Settings → Listening) — one day at a time with previous/today/next, start times, artwork, how long each song actually played, and the day's summary (minutes, songs, top artist/song, busiest hour). Tap a song to play it again.
- **Listening goals**: daily and weekly minute targets with progress, remaining minutes, and streaks on the listening map and timeline, plus an optional daily reminder. Settings → Listening.
- **Lyrics appearance**: highlight styles, line animations, backgrounds, layouts (full list, focused, current-only, centered, karaoke), font, size, weight and colors — with a live preview. Settings → Appearance.
- **Player buttons**: choose a Minimal, Standard or Advanced preset, show or hide shuffle/repeat/like/download/sleep/car/party buttons, and drag the bottom row into your order. Settings → Playback.
- **Playlist cleanup**: open one of your playlists → ⋮ → Clean up playlist to find duplicates (first copy kept by default), unavailable songs and songs not played in 90+ days. You review everything, confirm, and can undo. Settings → Library.
- **Music Player Display**: Settings → Playback now chooses where the mini player lives — the bottom bar as before, a floating music button you can drag anywhere (tap it to expand), or the whole mini-player as a draggable floating bar. It remembers where you left it, and it never sits on top of the Home microphone button.
- **Lyrics sync**: in the lyrics panel, the sync button moves a song's words earlier or later (100 ms steps or a slider, with Reset) when they run out of time. Saved for that song on this phone.
- **Saved lyric lines**: long-press a lyric line and choose Save line. The bookmark button in the lyrics panel opens your collection — grouped by song with artwork — where each line can be shared as a picture, deleted, or tapped to play its song.
- **Player gestures**: Settings → Playback → Player Gestures remaps double-tap artwork, double-tap right side, swipe up, swipe down, and long-press artwork (like, lyrics, minimize, ±10 seconds, next/previous, play/pause, cover/visualizer sheet, or none).
- **Playback fade**: Settings → Playback → Playback Fade adds independent fade-in and fade-out (1–10 seconds), with optional fades on resume and on skipping. Off by default, so playback sounds exactly as before until you turn it on.
- **Google picture in Settings**: your Google profile picture shows beside your account (the plain account icon stays when Google gives none).
- **Google picture on Home**: the round profile button at the top left shows your Google profile picture instead of your initial.
- **Search in Settings**: tap the magnifier beside "Settings" and type to find a setting by its name or description.
- **Visit the Spotineil site**: a new button in Settings, above "Support the developer".
- **Listen Party needs a Google sign-in**: the party screen asks you to sign in first, so everyone in a room has a name.
- **Your party name**: your Google name is used in a party by default, and you can change it any time from the ⋮ menu → Your name.
- **Six more party looks**: Ocean, Galaxy, Forest, Candy, Fire and Aurora join Disco, Neon, Sunset, Retro, Chill and Mono.
- **Ask for a look**: guests can ask the host for a different party look from the Requests tab, and the host approves or declines.
- **Open control when approval is off**: guests can then pause, skip, seek, tap a song in the queue and add songs at the end, like the host.

### Changed
- With approval off, the Requests tab now says anyone can add songs and control playback.
- **Home microphone button**: drag it straight away now, no long-press needed — and both it and the floating mini player dip on press, lift with a shadow while carried, and spring into place when dropped.

### Fixed
- The Song / Video switch on Now playing no longer squeezes "Video" into one letter per line; it has its own row.
- Playlist cleanup could remove the wrong song when the playlist changed after the scan; it now removes exactly the songs you ticked. A tick now means "remove" in every section.
- The floating mini player no longer jumps back to its old spot when you drag it a second time.
- The Home microphone can no longer be dropped out of reach under the bottom bar.
- Settings search no longer shows empty category headers, and the player-button order list stays out of the results.
- Dragging the player buttons into a new order no longer drops them in the wrong place.
- Touch and hold on the cover now does what you chose in Player Gestures (like, next, lyrics…), not only the cover sheet.
- The lyrics buttons no longer get pushed off small screens by the "Already in your language" note.
- The daily timeline always shows the day you picked, even when tapping quickly.
- The goal reminder has a proper icon, opens Spotineil when tapped, and is only posted when notifications are allowed.
- The intro/outro sliders move smoothly instead of drawing a dot for every second.
- "Now playing" stays on one line in every language.

## [1.25.0] - 2026-12-12

### Added
- **Listen Party**: Your Library → **Listen Party**. Start a party from the songs you are playing, or join a friend's with a short code, up to 100 people. Everyone hears the same song at the same moment. The host can name the party, make it public or private, and pick a party look. Guests can chat and ask for songs, and the host approves them first if they want.
- **Shared playlists**: open one of your playlists, tap ⋮ → **Share and collaborate** → **Make a code**. Friends type the code in Your Library → **Join a shared playlist**, and everyone can add or remove songs.
- **Voice control**: the mic on Home, in car mode and in party mode understands more than a song name. Say "pause", "next song", "forward 10 seconds", "back a minute", "2x speed" or "normal speed".
- **Floating mic on Home**: tap it to ask for a song, or hold and drag it anywhere on the screen.
- **Play on a TV or speaker (DLNA)**: songs saved on your phone can play on most smart TVs and network speakers from the Devices list.
- **Text size, font and text colour**: Settings → Appearance. Each choice shows a small preview.
- **Two new themes**: Midnight blue and Sepia paper.
- **More songs have lyrics**: when the lyrics site has nothing, the video's captions are used as timed lines.
- **Widgets**: the line being sung shows on the player widgets, tap the progress bar to jump, and −10s / +10s buttons.

### Changed
- **Lyrics buttons always stay**: Translate, Download and Karaoke stay on screen for songs without lyrics, and say "Lyrics not available".
- **Google account**: the account shows in Settings right after signing in, with no need to leave the page.

### Fixed
- Saying "play Stop This Train" or "play Skip to My Lou" now plays the song instead of pausing or skipping.
- Saying "normal speed" gives podcast episodes their own speed back, instead of 1×.
- Leaving a Listen Party while the music was fading over could leave the volume very low.
- A text colour that is too close to the background (white on a light theme, black on a dark one) is no longer used, so text can never disappear.

## [1.24.0] - 2026-12-11

### Added
- **YouTube links open in Spotineil**: tap a YouTube or YouTube Music link, or share one to Spotineil, and it plays here, audio only. A playlist link starts at the video it points to.
- **Headphones out, music fades**: unplugging your headphones, or losing Bluetooth audio, fades the song out and pauses it instead of playing on the speaker.
- **Tap a lyric line to jump there**: in synced lyrics, tap any line and the song moves to it. Touch and hold still shares it.
- **App shortcuts**: touch and hold the Spotineil icon for **Liked Songs**, **Downloads**, **Wrapped** and **Shuffle Liked Songs**.
- **Automatic podcast downloads**: Settings → Downloads can save new episodes of the shows you follow by themselves (off at first). Only episodes from the last week, a few per show, and Wi-Fi only still applies.
- **Storage limit for downloads**: Settings → Downloads can keep your saved songs and episodes under a size you pick. When they go over it, the ones you played least recently are deleted first. Music videos are never removed.
- **Lyrics widget**: the line being sung, on your Home screen.
- **Voice in the car**: car mode and party mode have a mic button. Say a song and it plays. "Hey Google, play … on Spotineil" works too.
- **Your queue on another phone**: the songs you were playing are saved to your Google account with the rest of your library, so a new phone signed in with the same email has them, paused, ready to play.
- **More on tablets**: Liked Songs, History, Wrapped and the listening map also open next to the list on wide screens.

### Changed
- **Party mode locks everything**: with the passcode set, skipping and pausing are also blocked from the notification, the lock screen, Bluetooth, Android Auto and the widgets.
- **Messages**: the bell's list scrolls, unread messages have a red dot, and **Mark all as read** clears them.
- **Local files open faster** on phones with many songs: the Songs tab loads a page at a time.
- **Access Suspended**: if the Spotineil panel suspends this phone or account, the app shows a screen that says so, with a link to ask for help.
- **The panel no longer learns which song you play**: it only counts minutes and hours, as the 1.23.0 notes promised.

### Fixed
- **Google sign in did not show until you left the page**: after signing in through the browser, a second copy of the app opened and Settings still said "Sign in". It now comes back to the same screen and shows your account right away.
- **Switching Google account could empty your library**: if the internet dropped at the wrong moment, the phone's library was cleared and the empty library was saved to the new account. Now nothing is changed when the account's library cannot be read.
- **A broken backup could leave the library empty**: restore now reads the backup first, and only then replaces what is on the phone.

## [1.23.0] - 2026-12-11

### Added
- **Google account (optional)**: Settings → Account has **Sign in with Google**, and the first Welcome screen has one too. It opens Google's account picker in the app when it can, or the Google page in the browser, and comes back by itself. Your playlists, Liked Songs and history are saved to that account and come back on another phone with the same email. The panel shows minutes and hours played, never what a person is playing. Music works with no sign-in.
- **Switch account**: the dropdown button beside your email in Settings holds **Switch account** and **Sign out**. Switching saves this phone's library to the account you are leaving first, then offers every account on the phone. Sign out keeps your library on the phone; signing in with a different account puts that account's library on the phone.
- **Messages**: Home has a bell for messages sent from the panel, with a count of the ones you have not read. Open the bell to read them.

## [1.22.0] - 2026-12-09

### Added
- **Smart playlists**: Your Library has a **Smart** chip with six playlists that fill themselves: Recently added, Never played, Top this month, Top this year, Top of all time and Forgotten gems (songs you played a lot, but not lately).
- **Keep downloaded**: Liked Songs and your own playlists have a **Keep downloaded** button. Songs you add later are saved to the phone by themselves, in the file type you picked in Settings. Wi-Fi only still applies.
- **Podcasts remember where you were**: each episode shows how much is left, or **Played** once you finished it. Long-press an episode to mark it played or not played. Each show can have its own **Speed**, or follow the app setting.
- **Tablets and wide screens**: smart playlists open next to the list instead of on a new page.
- **Listening map**: a calendar of how much you listened each day, for any year, and a year-by-year list with minutes, songs, your most-played artist and the change from the year before. Open it from Wrapped or Your Library.
- **Your own equalizer curves**: save a curve by name, and export your curves to a small file or import them from another phone. They are also in the backup file.
- **Move a playlist to another phone**: export any of your playlists as a file (.json or .m3u) and import it again, without an account.
- **Two new widgets**: **Now playing with progress** (cover, times and a progress bar) and **Quick picks** (songs from your Liked Songs, one tap to play).
- **Party mode**: car mode's big buttons, with an optional 4-digit passcode. With the passcode set, skipping, pausing and leaving party mode ask for it, and locked buttons show a small lock.
- **A screen for when you open Spotineil offline**: if the phone has no internet when the app starts, it says so and lists the songs you already downloaded, so you can still play them. **Turn on Wi-Fi or data** opens the phone's internet panel, **Check again** looks right away, and the screen goes away by itself when the connection comes back.
- **Your queue comes back**: close the app and open it again, and the songs you were listening to are still there, paused, ready to play, skip forward or go back.
- **Diagnostics**, hidden on purpose: tap the version five times in Settings → About to see app info, the last crash and every thread, and share it as text.

### Changed
- **Songs always start from the beginning**: playing a song again no longer jumps to where you stopped it last time. Podcast episodes still continue where you left them.
- **Crash logs are now your choice**: Settings → **Keep crash logs** is off at first. While it is off, nothing is written. While it is on, a report is kept on the phone only, and nothing is ever sent by itself.

## [1.21.3] - 2026-12-05

Everything below was written for 1.21.2. That version number was already taken by a release
published from an earlier commit, so these changes ship as 1.21.3.

### Added
- **Spotineil Wrapped plays like a story**: the page opens on a card with your minutes and a **Play your Wrapped** button. The story then fills the screen with eight cards that move on by themselves: your minutes counting up from zero, how many different songs you played, your number one song with its cover, your top five songs appearing one after another, your top artist in a large circle, your top five artists, and a last card to share from. Tap the right side for the next card, the left side to go back, pause with the button at the top, or watch it again at the end. Each card has its own colours with two lights drifting behind it, and the text slides as you swipe. The picture you share is now a tall story card with your top five songs and artists on it.
- **Downloads storage**: Settings → Downloads storage shows how much space your saved music and videos take, split by folder, and lists every file. **Delete all downloaded files** really removes them from the phone, and the trash icon next to a song deletes that one. Both ask first, because deleting music cannot be undone. **Clear finished downloads** only clears the list and leaves the files where they are.
- **Wi-Fi only downloads**: Settings → Downloads can keep downloads off mobile data. Songs waiting for Wi-Fi say so in the list, they start on their own once you are back on Wi-Fi, and a download already running stops when you leave Wi-Fi instead of quietly using your data.
- **Visualizer on the cover**: Settings → Cover visualizer puts bars behind the artwork that move with how loud the music is.
- **System colours**: Settings can take its colours from your wallpaper (Android 12 and newer, where the row only appears).

### Changed
- **The loading circle on the play button is reliable**: it shows while a song or music video is really being loaded, after skipping or seeking, whether the music is playing or paused, and goes away as soon as the song is ready. Car mode shows the same circle instead of a Pause button.
- **Settings opens without stuttering**: the size of your downloads is now measured in the background rather than while the screen is being drawn, so toggling a switch no longer reads every saved file.

### Fixed
- **The play button could stay a spinning circle for good**: pausing a song and then seeking or skipping left the circle turning forever, in Now playing, the mini player, karaoke and the YouTube player, so there was no way to press play. A song that failed to load did the same.
- **The cover jumped when the song changed**: the sliding and fading of the artwork was applied twice, so it slid about twice as far and faded twice as fast. All cover styles are affected except Still.
- **Deleting a download freed no space**: the file stayed on the phone while the total size dropped, so the screen said space had been freed that had not been.
- **Downloads waiting for Wi-Fi never started**: they stayed in the list doing nothing until the app was restarted, even after joining Wi-Fi.
- **The timeline hid where you were going**: while dragging on Now playing the elapsed time kept showing the old position instead of the time under your finger.
- **Car mode said "Pause" while loading**: the big button showed a Pause icon when nothing was playing yet.
- **The visualizer's bars**: the right-hand bars never moved, and the bars were drawn over the artwork instead of behind it. They also showed up in all eight pictures in the cover style picker.
- **"Use system colours" did nothing on Android 10 and 11**: the switch was there although those versions have no wallpaper colours.
- Fixed the pause button showing a loading circle while buffering, and search failing on mobile data (timeouts are handled better).

## [1.21.1] - 2026-12-02

### Added
- **Download on the other Now playing screen**: the button next to the heart offers the song or its music video, like the cover does.
- **Two new cover styles**: **Cassette**, a tape with the cover as its label and its reels turning, and **Neon**, a light in the cover's colours that runs around it and flares on the beat.

### Changed
- **Update and What's new look better**: more space, the changes in clear sections with their names in bold, and two wide buttons in the middle.

### Fixed
- **Full screen video**: when the phone turned sideways, the video could stay at the upright size until the screen was touched.

## [1.21.0] - 2026-12-01

### Added
- **Music videos on Now playing**: switch between **Song** and **Video** at the top, or tap the cover to see the video. The song itself plays the whole time, so it never stops, restarts or changes; the video is only a picture that follows it. Spotineil compares the two soundtracks on your phone to line them up, so videos with an intro, or with extra scenes in the middle, stay in step. If the video's sound is a different recording, it says so instead of showing a picture that doesn't fit. While the video loads, a small circle turns inside the Video button. Videos play in up to 1080p on Wi-Fi, 720p on mobile data and 480p with Data saver. They can use the whole width of the screen, and black bars that are part of the video are cut off once Spotineil is sure about them. The ones at the top and bottom follow videos that change shape from scene to scene, and they come back if something shows up inside them.
- **Video controls and full screen**: tap the video for play or pause and **full screen**, which turns the screen sideways (also when turning it is locked). Full screen has the song's name, previous, play or pause, next, a timeline, and a button to fill the screen or show the whole video. The controls go away by themselves while the music plays. The music goes on, and nothing is loaded again when you go to full screen or back. If the next song has no music video, its cover shows there instead.
- **Smooth videos**: the picture plays at its normal speed and is only corrected when it is clearly out of step with the song. The animated cover rests while it is hidden behind the video. If the phone or the connection can't keep up, a smaller size takes over (down to 360p when there is one). After a slow connection, the next videos start at that size for 10 minutes instead of stopping to load again.
- **Videos open faster after the first time**: the part that is playing is matched first, and the rest of the song after the picture appears. Once you have watched a music video, the current song's video (and, while you watch, the next one's) is made ready early. That downloads the sound of both the song and its video, so it only happens on Wi-Fi without Data saver. The song always comes first: video downloads wait while it is loading. Matches are kept for 90 days.
- **Download music videos**: the Download button, on Now playing and in the ⋮ menu of songs, offers both the song and its music video. For the video you can pick **720p, 1080p, 2K or 4K** (whichever the video comes in) and **MP4, MOV, AVI or MKV**. MKV keeps the original quality and is the fastest. The others are converted on the phone, one at a time, which can take several minutes or longer, and only in sizes the phone can convert. AVI files can be up to 2 GB. Downloads continue after a lost connection, and free space is checked first. If a video can't be saved because there isn't enough space, the file would be too big, or the phone can't convert it, Downloads says which and what to try.
- **Settings → Video downloads**: the quality, file type and folder to use for music videos (Movies/Spotineil by default).
- **Ask every time**: Spotineil asks for the file type with each song, album or playlist download from YouTube Music, and for the quality and file type with each music video. Your usual choice is already picked. Turn it off for music in Settings → Downloads, or for videos in Settings → Video downloads, to use your saved choices.
- **All, Music or Videos in Downloads**: the menu at the top chooses what the page shows. Saved music videos have their own list, with a small preview when Android can make one, and stay there when the download list is cleared. Tap one to watch it. In a folder you picked, only videos named the way Spotineil names them are listed, so your own videos can't be deleted by mistake.
- **Downloads keep going when you leave the app**: downloading and converting also continue with the screen off, for as long as Android allows (Android 15 and newer: up to 6 hours a day in the background). The notification shows how far converting is, and a video whose turn hasn't come yet says "Waiting to convert".
- **Mark all in Downloads**: tap Select, or touch and hold an item, then Mark all and Delete. Only what the page is showing is marked. It says how many files will be deleted from the phone before anything happens.

### Changed
- **Faster search**: songs from YouTube Music show as soon as they are found. Before, nothing showed until the slowest of six sources had answered, sometimes after 20 seconds. The other results are added below as they arrive, sources that take longer than 12 seconds are skipped, and searching starts sooner while you type.
- **Volume leveling makes quiet songs louder**: before, it mostly turned loud songs down, so switching it on made music quieter. Now it turns quiet parts up, and a limiter keeps the loudest peaks from distorting.

### Fixed
- **Search could close the app**: when a source listed the same podcast twice, scrolling to it stopped Spotineil. Repeats are now shown once, and the other online lists are protected the same way.
- **Animated cover**: if its video stops working, the normal cover shows again instead of a frozen or empty one.
- **Songs skipped after a short connection problem**: when a song's connection failed while opening, a second error hid the first one, so the player couldn't try again and the song could be skipped.
- **Slow connections**: a part of a song or video that took longer than 30 seconds to arrive was thrown away and started again, so big videos could never finish. Now it only starts again when nothing arrives for 20 seconds.
- **The "saved" notification**: it never appeared after a single download, and after several it could count one too few.
- **Car mode and karaoke let taps through**: lyrics and buttons on the screen behind them could be tapped by accident.

## [1.20.0] - 2026-11-28

### Added
- **Lyrics on the lock screen**: while a song plays, the line being sung shows in the media notification, on the lock screen and in pop-ups that read it, like Dynamic Island apps. It appears where the artist name usually is, and the artist moves next to the song name ("Lavender Haze · Taylor Swift"). It changes line by line with the song and shows ♪ between sung parts. It works with the app closed. Songs without synced lyrics, radio and podcasts show as usual. Car screens show the line too. Turn it off in Settings → Playback → Lyrics on the lock screen.
- **The line being sung on Now playing**: it shows right under the song name, and each new line slides up into place. Tap it to open the full lyrics (all lines, auto-scroll, translate, download and full screen). It replaces the lyrics card at the bottom of YouTube's Now playing, which you had to scroll down to.

## [1.19.0] - 2026-11-28

### Added
- **Cover styles**: pick how the cover moves on Now playing: **Living** (slow drift, pulse and glow), **Vinyl** (a spinning record with the cover as its label; the tonearm drops on it when you press play and lifts when you pause), **CD** (a spinning disc with a rainbow shine), **Beat** (bounces and flashes on the beat), **3D tilt** (floats and tilts with a glossy shine), **Ripples** (rings ripple out on the beat) or **Still**. Touch and hold the cover to choose, with a live preview of each, or go to Settings → Appearance → Cover style. If you had turned the animated cover off, it stays Still.
- **Slide between songs**: on Next the cover slides away to the left and the next one comes in from the right; on Previous the other way round.
- **Swipe the cover to skip**: swipe it left for the next song, right for the previous one.
- **Apple Music animated artwork**: when a song's album has a moving cover on Apple Music, it plays on Now playing (silent and looping, inside whichever cover style you chose, and pausing with the music). To find it, the song and artist name are sent to Apple's public iTunes search. Videos already seen are kept on the phone (up to 150 MB) so they don't use data again. Turn it off in Settings → Appearance → Animated artwork; it is also off with Data saver.
- **Search suggestions**: while you type, suggestions from YouTube Music appear under the search box (with your matching recent searches first), so you don't need to type the whole name. Tap one to search for it, or the arrow to put it in the box and keep typing.
- **Choose where downloads go**: Settings → Downloads → Save to opens Android's folder picker; pick any folder on the phone or SD card. "Default" puts it back to Music/Spotineil. Library → Downloads also lists the songs in the folder you picked.
- **Download a whole album or playlist into its own folder**: the new download button on album and playlist pages, your own playlists and Liked Songs saves every song into a folder named after it (for example Music/Spotineil/Midnights), numbered in order ("01 Taylor Swift - Lavender Haze") and with a playlist file (.m3u8), so other music players show it as a playlist.

### Fixed
- **Home-screen widgets stuck on loading**: since 1.15.0 every widget stayed on its loading picture. The optimized build removed a part that Android's background-work system (which widgets run on) creates by name. All six widgets show up and work again.
- **Crossfade and AutoMix no longer skip or stutter**: during a blend, a second player takes over the end of the old song. It used to swap in up to half a second off, so a bit of the song was repeated or skipped. It is now lined up to within a few milliseconds first. Spotineil learns how fast your phone starts playing and needs fewer tries each time. If it can't line up in time, that one song just plays to its end instead of stuttering.
- **The next song starts faster during a blend**: its stream is looked up while the old song is still playing, and a song's stream link is remembered for a few minutes, so seeking and blending don't wait for YouTube again.
- Crossfade now uses the same smooth equal-power curve as AutoMix, so there is no dip in loudness halfway through.

## [1.18.0] - 2026-11-26

### Added
- **Living cover**: on the Now playing screen the album cover slowly zooms and drifts, pulses with the music and glows in its own colours while the song plays, and rests when you pause. It follows how loud the music is right now, measured inside the player (no microphone, nothing recorded). Turn it off in Settings → Appearance → Animated cover; it also stays still when the phone's "Remove animations" is on.
- **Download progress in the notification**: it now shows the same as the Downloads page, for example "45% • 3.1 MB of 6.9 MB • 1.2 MB/s" (all downloads together).

### Changed
- Song rows no longer have a separate download button: Download is in every song's ⋮ menu (also for free songs whose artist or licence allows it).

## [1.17.0] - 2026-11-25

### Added
- **Download songs from YouTube**: a download button on the YouTube song page, and “Download” in every song’s ⋮ menu, saves it to Music/Spotineil, where it plays without internet in Spotineil (Library → Downloads) and in any music player. Songs are saved as they are streamed, without re-encoding, as .opus or .m4a files with the song and artist written in. A notification shows the progress. Downloading from YouTube is against YouTube’s terms, so keep it to your own personal listening.
- **Downloads list with progress**: Library → Downloads shows every download with its percentage, then “Saved” or “Couldn’t download”, with pause, resume, retry and cancel buttons. Several songs download at once (Settings → Downloads → Downloads at the same time, 1 to 10, 3 by default; the others wait their turn). If the internet drops, a download waits and continues from where it stopped when you’re back online; it also continues after the app is closed and opened again.
- **Choose the download format** (Settings → Downloads → Save songs as): Automatic (the default: as YouTube sends it, best quality, no conversion), MP3 (192 kbps, plays everywhere) or M4A (AAC 256 kbps). MP3 and M4A are converted on the phone, which takes a little longer. MP3 encoding uses jump3r, a Java version of the LAME encoder (LGPL).
- **⋮ menu on every song**: search results, History, Liked Songs, your playlists, artist and album pages now have a ⋮ button with Play next, Add to queue, Add to playlist, Download, Like and Go to artist, so you don’t need to open a song first (long-press still works too).
- **Download lyrics**: the new download button on the lyrics (in the player and on the YouTube song page) saves them to Downloads/Spotineil. Synced lyrics are saved as an .lrc file, which music players such as Poweramp, Musicolet and Samsung Music show in time with the song (and any text app can open); plain lyrics are saved as a .txt file. Files are named "Artist - Title".

### Changed
- **Vocals off no longer stops the music.** When you turn vocals off, the song keeps playing with the voice for a few seconds while the AI works ahead in the background, then the voice fades out by itself. The same happens after you skip within a song. Opening Karaoke mode now quietly gets the next part of the song ready, so the voice goes away sooner.

## [1.16.0] - 2026-11-25

### Added
- **Vocals off in Karaoke mode (AI)**: the mic button next to Close takes the singer's voice out of the song so you can sing over the real music. An AI model on your phone (Deezer's Spleeter) finds the voice and only the voice is removed; the instruments stay as they are. The first time, it asks to download the model (39 MB, once; then it works offline). Turning vocals off pauses the music for a moment while the next part of the song is prepared, and it stays off from song to song until you turn it back on or leave Karaoke mode. Nothing is recorded or saved: the song is processed in memory while it plays.

### Changed
- Karaoke mode stays open when the next song starts, and says so when a song has no lyrics.
- The app download is bigger (about 31 MB) because it now includes the AI engine that runs the voice model on the phone.

## [1.15.0] - 2026-11-25

### Changed
- **Spotineil now has its own release key and an optimized build.** The download is about 10 MB instead of 90 MB, and the app starts and runs faster. Updates from now on are signed with Spotineil's own key, which is kept safely off GitHub.
- Because of the new key, 1.15.0 installs as a new app next to Spotineil 1.14.0 or older (only this once). When it opens, it shows how to bring your Liked Songs, playlists and history across: in the old app, Settings → Backup & restore → Back up; here, Restore that file; then uninstall the old app with one tap.

## [1.14.0] - 2026-11-23

### Added
- **Crash reports you control**: after a crash, the next start asks whether to send the report. "Send report" opens a GitHub issue already filled in (app version, Android version, phone model and the error) that you can read before posting; nothing is sent on its own.
- **What's new**: the first start after an update shows what changed in that version.
- **Device tests before each release**: every push now also starts the app on an Android emulator on GitHub, walks Home, Search and Your Library, and plays a test sound through the real player.

## [1.13.0] - 2026-11-23

### Added
- **Lyrics extras**: long-press a lyric line to share it as a picture; **Karaoke mode** (full-screen button in the lyrics view) shows the current line large with the next one below.
- **Car mode** (car button on the player): just the song and very large controls.
- **Like from the notification and lock screen**: a heart button on the media notification.
- **Android Auto**: Liked Songs, Your playlists, Recently played and On this device; picking a song plays the whole list from there.
- **Voice search** (microphone in the search box) and a **filter box** in Liked Songs and History.
- **Playlists widget**: Liked Songs and your playlists on the Home screen; one tap shuffles one.
- **Translated lyrics**: the translate button in the lyrics view shows each line in your app language (English, Spanish or Tagalog) under the original, using Google Translate.

### Changed
- Playlists in Moods and genres, and on artist pages, now just say "Playlist" under their name.

## [1.12.0] - 2026-11-23

### Added
- **Made for you** on Home: "Your top artists" (last 30 days), "Because you liked …" (songs by artists like your most-liked one) and "Rediscover" (songs you played a lot but not lately).
- **Artist pages**: tap the artist on the player (or "Go to artist" in the song menu) for their popular songs, albums and singles, similar artists and playlists they are in.
- **Album and playlist pages** for YouTube Music albums and playlists.
- **Moods and genres** in Search: YouTube Music's moods and genres (OPM, Chill, Workout, …) with their playlists.
- **Spotineil Wrapped** in Your Library: minutes listened, top songs and top artists for this month, this year or all time, with a shareable card. Listens are counted on the phone only (songs played for at least 30 seconds) and are included in Backup.

## [1.11.0] - 2026-11-23

### Added
- **Equalizer** (Settings → Playback): Flat, Bass boost, Vocal, Rock, Pop, Treble or your own 5 bands.
- **Volume leveling**: evens out loud and quiet songs (Android 9+).
- **Skip silence** and **Podcast speed** (0.75× to 2×; music always plays at normal speed).
- **Sleep timer fade-out**: the music fades out over the last 30 seconds instead of stopping suddenly.
- **Gapless albums**: no crossfade between songs of the same album, so live albums and continuous mixes run straight on.
- **Playlist radio**: the radio button on your playlists and Liked Songs plays songs by their artists and similar ones.

## [1.10.2] - 2026-11-23

### Added
- **Your Spotify playlists** on Home, above "Trending music in Spotineil", when Spotify is connected: Liked Songs first, then your playlists, with the same big cards.

### Fixed
- Spotify playlists no longer show "0 songs" in the list (Spotify's list has no counts); the real count is shown when you open a playlist.

## [1.10.1] - 2026-11-23

### Fixed
- **Connect Spotify:** Spotify's public API now refuses web-player tokens ("429 QUOTA_EXCEEDED"), which is why connecting with a cookie always said it didn't work. Spotineil now reads your profile, playlists and Liked Songs through the same queries open.spotify.com itself uses, and keeps those queries up to date by itself.

## [1.10.0] - 2026-11-23

### Added
- **Your playlists:** create, rename, delete and reorder (drag) your own playlists in Your Library.
- **Song menu:** long-press any song for Play next, Add to queue, Add to playlist and Like. "Add to playlist" is also on both player screens.
- **Save Spotify playlists:** "Save to Your Library" on a Spotify playlist matches every song once and keeps a copy in Your playlists that opens instantly and works without Spotify.
- **Backup & restore** (Settings): save Liked Songs, playlists, history, stations, podcasts, recent searches and settings to a file, and bring them back on any phone.
- **Downloads** in Your Library: the songs you downloaded, with how much space they use; delete them from there.
- **Queue:** remove songs with ✕ and "Save as playlist".

### Fixed
- Audius songs that can only be downloaded by following the artist no longer show a download button that fails.
- **Connect Spotify:** Spotify's robot check refuses its sign-in page inside apps ("Oops! Something went wrong"). You can now connect by pasting your own `sp_dc` cookie from open.spotify.com on a computer (steps are shown in the app); the sign-in page stays as a second option.

## [1.9.0] - 2026-11-22

### Added
- **Connect Spotify** (Settings → Account, the Welcome screen, or Your Library → Spotify): sign in to Spotify's web player inside the app to see your private playlists and Liked Songs. Songs are matched and played from YouTube Music, so Spotify Premium is not needed. This uses Spotify's unofficial web-player route; see the privacy page.

### Fixed
- **Crossfade / AutoMix** no longer pause for a moment near the end of a song: the old song is now handed to a second player first, then the next one fades in.

## [1.8.0] - 2026-11-22

### Added
- **Song transition** (Settings → Playback): Off, **Crossfade** (6 s) or **AutoMix** (a longer, smoother blend on an equal-power curve; it does not match beats).
- **Tagalog** language, and the language setting now reads **Automatic** (follows the phone) by default.
- **On this device:** delete a song from the phone (the ⋮ button or a long press). Android asks you to confirm.
- **Share Spotineil** in Settings: opens the share sheet with the download link.
- **About** screen: version, source code (GitHub) and open-source licenses.
- **Recent searches** under the search box (tap to search again, ✕ to remove one, Clear all).
- **Songs continue where you left them:** play a song again and it picks up from where you stopped (songs left in their last 10 seconds start over).

### Fixed
- Soft glass: the full player no longer shows the page behind it, and its play/pause icon is visible.
- Lyrics now use one look: the large, spaced lines of the full lyrics view (the cramped preview under the controls is gone).

## [1.7.0] - 2026-11-22

### Added
- **Soft glass** theme (Settings → Theme): a soft coloured backdrop with translucent panels.
- **Trending music in Spotineil** on Home is now filled from YouTube Music's trending chart for your country. YouTube Music removed the "Top songs" list from its charts page, so the app reads the chart playlist instead.
- **Support the developer** button in Settings, and a full credits screen (every library and service, with licenses).
- Releases and updates now come from this repository's GitHub Releases (the separate downloads repository is retired).

### Changed
- The project license is now **GPL-3.0** (it uses the GPL-3.0 InnerTube X library).
- Removed the Audius "Trending" shelf from Home so the trending shelf is YouTube Music only.
- Removed the widget list from Settings; widgets are added from the Home screen.

### Fixed
- Switching theme no longer jumps back to Home.
- No built APKs or keys are kept in the repository any more.

## [1.6.0] - 2026-11-22
### Added
- Open-source licenses screen lists every library and service. Support button in Settings.

## [1.5.0] - 2026-11-21
### Added
- Five home-screen widgets: Player (2×2), Now playing (4×1), Mini player (2×1), Quick actions (4×1) and Recently played (4×2). Widgets redraw together when the song or play/pause changes, and Play on a widget continues your last session.

## [1.4.0] - 2026-11-21
### Added
- "Connect to a device" now works without Spotify: it lists the phone's outputs (speaker, Bluetooth, wired, USB, HDMI) and opens Android's output picker, Bluetooth pairing and cast.
- Search now finds songs as you type; coming back from a song keeps the results without searching again.
### Fixed
- Lyrics no longer hidden behind the album art; "Session expired" message while playing.

## [1.3.0] - 2026-11-20
### Added
- History of every song you played; search results stay when you come back from a song; the Home "Continue listening" card hides while a song is playing.

## [1.2.0] - 2026-11-20
### Added
- **In-app updates:** the app checks for a newer release when it opens and, with your permission, downloads and installs it.
- Audio-only playback from YouTube Music through InnerTube X (no video player); full songs for search, charts, radio and autoplay.

## Earlier development


### Changed — first launch
- New **Welcome** screen on first launch: the app's three main features and one **Get started** button. It shows once; after that the app opens straight into Home.
- Removed "Log in with Spotify" (Welcome screen and Settings) and "Get Spotify on Google Play". The free app needs no account.
- Settings → About text now describes the free sources instead of the Spotify Web API.

### Added — YouTube that feels like a music app
- **Song-style results:** official "Artist – Topic" audio tracks (studio version with album cover) are ranked up in search, lyric re-uploads, live versions, covers and karaoke sink (unless that's what you searched for), and duplicate versions of the same song collapse into the best one. Rows say **Song** or **Video**.
- **Start radio** button on the YouTube player: Up next becomes songs by the current artist and similar artists (from Last.fm), mixed so the same artist doesn't play twice in a row. One YouTube search per station (cached for a day).
- **Autoplay:** when the last song in the queue starts, a radio is lined up after it, so the music doesn't stop. It's skipped when fewer than ~20 searches are left today.
- **Continue listening:** the YouTube queue, song and position are saved (also after the app is closed). A Home card continues from the exact spot.
- **Play similar:** one tap finds songs by the same artist, or in the artist's genre (Last.fm tags), on Audius and Jamendo, and plays them with the screen off. Uses no YouTube quota.
- Previous restarts the song after its first 3 seconds; the next song starts straight from the player's "ended" callback.
- `docs/youtube-quota-extension.md` (answers for Google's free quota-increase form) and `docs/PRIVACY.md`.
- 5 tests for song-style ranking, radio mixing and title decoding (75 total).

### Fixed — YouTube titles
- Titles from the Data API showed HTML codes (`I&#39;m`); they're now decoded, including in cached results.

### Added — Jamendo on Home
- "Popular on Jamendo" Home shelf (full Creative Commons songs, this week's most popular) when `JAMENDO_CLIENT_ID` is set.

### Fixed — free-source reliability
- Jamendo sometimes answers "success" with zero results for a request that works a moment later. Empty answers are now retried up to 3 times (Home and Search), so the shelf no longer disappears at random.
- A song whose audio file can't be loaded (e.g. a Jamendo track whose file returns 404) is skipped and the next song plays, instead of the queue stopping. After 5 failures in a row (likely offline) playback stops and shows the error.

### Added — YouTube picture-in-picture and music-player layout
- **Picture-in-picture** for YouTube songs:
  - Pressing Home or opening Recents during a YouTube song shrinks it into a floating video window with ⏯ / ⏭ buttons (auto-enter on Android 12+, `onUserLeaveHint` on 10–11).
  - The window shows only the video. The bottom bar and mini player are hidden.
  - Playback pauses when the window is closed or the screen turns off (activity stopped). YouTube's terms forbid background play, so it isn't enabled.
  - `MainActivity` handles resize config changes, so the player survives the switch.
- **Music-player layout** for the YouTube screen:
  - The video sits in the album-art square over its blurred thumbnail, never below 200 px tall.
  - The art area is pinned so the video is always visible.
  - Spotineil's own seek bar and controls replace YouTube's control bar (`controls=0`).
  - Lyrics and Up next scroll underneath.
- The player view stays in one place in the UI tree and is only moved and resized. Re-parenting it detached the web player and paused the song.

### Added — YouTube as the main catalog
- YouTube Data API v3 (`YOUTUBE_API_KEY`):
  - "Trending on YouTube" (country music chart) is the first Home shelf.
  - "Songs on YouTube" leads Search results.
  - Genre and Charts pages get YouTube shelves.
  - Results are music only: category 10, embeddable and syndicated, 1–15 min, no livestreams.
- YouTube player screen built on YouTube's official IFrame player (android-youtube-player 13.0.0, Apache-2.0):
  - Shows the video, with YouTube's own controls kept.
  - Previous / play-pause / next, auto-advance, Up next, Like (saved with other Liked Songs), and an LRCLIB lyrics card.
  - Pauses in the background. Background playback is not enabled.
- **Request gateway** for the YouTube key:
  - Memory and Room cache (6 h chart, 24 h search), with stale fallback.
  - In-flight request coalescing, and at most 2 concurrent calls.
  - A per-day (Pacific) quota budget with a "searches left today" note, and quota-exceeded handling that falls back to the other free sources.
- `X-Android-Package` / `X-Android-Cert` headers so the key can be restricted to Spotineil. The key is excluded from HTTP debug logs.
- 6 tests for the gateway (filtering, coalescing, budget, quota fallback, title parsing): 70 total.

### Fixed
- Four strings in the Discover module had doubled backslashes (`\\'`) and broke resource compilation.
- Generic server-error message no longer mentions Spotify.

### Changed
- **The app now opens straight into the free app (no login).** The Spotify login moved to Settings. Logging out returns to the free app.
- New look modelled on a classic music-app layout:
  - A profile button next to the filter pills, and 2-column "Jump back in" tiles.
  - Big cover-card shelves, a colored "Browse all" grid, and white search field.
  - An artwork-tinted mini player with **+** (like) and play/pause, and a Home / Search / Your Library bar over a fade.
  - Default accent is green again. The glass/Haze effect from the previous build was removed.

### Added
- **Free sources:** Internet Archive live concerts (Live Music Archive) and netlabel albums, ccMixter Creative Commons songs, Audius rising artists and genre charts.
- **Podcasts:** Apple Podcasts top shows and search. Episodes are parsed from each show's public RSS feed (SAX, external entities disabled). Follow shows and play them with a queue.
- **Liked Songs without an account** (Room): like any free song, preview or local file from the player.
- **"Jump back in" history** (Room) for songs, stations, podcasts and albums. Tiles stay put while Home is on screen.
- **Last.fm chart** (optional `LASTFM_API_KEY`), matched to official previews.
- **Lyrics card** under the player controls (current + next line, tap to open). Previews are matched to LRCLIB by the full song length and shown unsynced.
- Browse pages for genres (Audius genre + genre radio), concerts, free albums, radio, podcasts and charts.
- Album/concert and podcast detail pages with artwork-tinted headers.
- Home shelves retry automatically after network or server errors.
- Tests for the podcast feed parser, Internet Archive mapping, and liking free songs (64 total).

### Fixed
- The Spotify Connect poller no longer calls the Web API (`/me/player`) when no Spotify account is logged in.
- The Desktop emulator launcher uses public DNS (`-dns-server 8.8.8.8,1.1.1.1`), fixing hosts that failed to resolve on Windows.

### Added (first free-sources pass)
- **Discover** tab with three legal, free sources that work without Spotify:
  - Free music: full tracks from Audius, plus Jamendo when `JAMENDO_CLIENT_ID` is set. Downloads go to `Music/Spotineil`, only when the artist or licence allows it.
  - Radio: Radio Browser stations, popular in your country, genre chips, search, and favorites (Room). Mirrors fail over automatically.
  - Previews: official 30-second clips from Deezer, falling back to iTunes.
- **Guest mode** ("Continue without Spotify"): Discover + Your music with no account; log in with Spotify later from Settings.
- **Your music:** Songs / Albums / Artists views for files on the device.
- Generic `PlaybackController.playMedia()` for streaming any URL through Media3. Live streams disable seeking.
- Network security config that allows plain-HTTP radio streams (API traffic stays on HTTPS).
- New look: a floating frosted-glass bottom bar (Home / Discover / Your Library, with a separate round Search button) and a pill-shaped glass mini player with play and next. Built with [Haze](https://github.com/chrisbanes/haze); Android 10–11 gets a translucent fill instead of blur.
- Home: bold greeting with an avatar (photo or initial), All / Music / Podcasts filter chips, 8 quick-access tiles starting with Liked Songs, and a "Your podcasts" row of large cards.
- New default accent color: Rose. Change it in Settings → Accent color.

### Fixed
- Text on the login screen rendered black on dark backgrounds (missing root `Surface`).
- Media3 controller was accessed off the main thread when routing playback commands.
- Widget controls now reconnect App Remote after a cold start instead of falling back to the Premium-only Web API.

## [1.0.0] - 2026-11-18

### Added
- Spotify login with Authorization Code + PKCE (AppAuth, Custom Tabs). No password handling and no client secret.
- Tokens stored in DataStore and encrypted with Tink AES-256-GCM, wrapped by an Android Keystore key. Tokens refresh automatically through an OkHttp `Authenticator`.
- Web API layer (Retrofit + kotlinx.serialization) that handles 401 (refresh), 429 (`Retry-After`), 403/404 for restricted endpoints, and network errors.
- Home: time-of-day greeting, quick picks, recently played, top artists and tracks, playlists, new releases, saved albums, pull-to-refresh, skeleton loaders, and offline cache.
- Search: debounced search across tracks, artists, albums, playlists and podcasts, with filter chips, paginated results, recent searches (Room) and a browse-categories grid.
- Library: playlists, albums, artists and podcasts tabs; sorting by recent, A–Z or creator; grid/list toggle; Liked Songs; local files. Room + Paging 3 `RemoteMediator` keep it offline-first.
- Album, artist, playlist and profile pages with a collapsing header, Palette-based dynamic color, and play/shuffle.
- Track context menu: add to queue, add to playlist, like, go to artist or album, share.
- Playlist management: create, rename, edit description, public/collaborative, follow, remove tracks, drag-to-reorder.
- Player: a mini player above the bottom nav that expands into a full player with a shared-element transition, blurred artwork, seek bar, like, queue (reorderable for local files), Connect device picker, and sleep timer.
- Playback through the Spotify App Remote SDK, with Spotify Connect (Web API) as a fallback. Local files play through Media3 ExoPlayer and `MediaLibraryService`, with notification, lock-screen, Bluetooth and Android Auto support.
- Synced lyrics from LRCLIB (matched by track, artist, album and duration) with auto-scroll and tap-to-seek.
- Stats: top tracks and artists for 4 weeks, 6 months and all time.
- Settings: theme (System/Light/Dark/AMOLED), accent color, data saver, language (English/Spanish), clear cache, log out, About and licenses.
- Glance home-screen widget with now playing and playback controls.
- Original adaptive launcher icon (including a themed/monochrome layer) and Manrope typography.
- Friendly notice for Spotify Free users where on-demand control is limited.
- Unit tests (repositories, token refresh, LRC parser, ViewModels with Turbine, MockWebServer), plus Robolectric Compose UI tests for the player and search.
- GitHub Actions workflows: build and unit tests on every push; signed release APK on `v*` tags.

