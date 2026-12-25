# Fork notes

**Deexfin** is a personal fork of [jellyfin-androidtv](https://github.com/jellyfin/jellyfin-androidtv), based on upstream
**stable releases**.

| Remote     | Repository                                         |
|------------|----------------------------------------------------|
| `origin`   | Gitea `deex/jellyfin-androidtv`                    |
| `github`   | GitHub `therealdeex/jellyfin-androidtv`            |
| `upstream` | GitHub `jellyfin/jellyfin-androidtv` (read only)   |

## Identity

- Application id: `fork.application.id` in `gradle.properties` (`dev.deex.deexfin`, debug builds add
  `.debug`). It installs next to the official app instead of over it. The Kotlin `namespace` stays
  `org.jellyfin.androidtv`, so sources and `R` imports match upstream.
- App name: `app/src/main/res/values/strings_fork.xml`.
- Logo and launcher banner: the Jellyfin mark with a "Deexfin" wordmark (Lato Bold outlines) in
  `drawable/app_logo.xml`, `drawable/app_banner_foreground.xml` and `mipmap-*/app_banner.png`. The PNGs are the
  original mark composited with the new text. Some upstream strings still say Jellyfin (e.g. the search hint).
- Version: `jellyfin.version` in `gradle.properties`, as `<upstream version>-fork.<n>`. Bump `n` for every build
  you install, and reset it to 1 on a new upstream release. Keep `n` at 98 or below, because the version code
  only has two digits for it. Android only installs an update with a higher
  version code.
- The server-side display preference client ids (`jellyfin-androidtv`, `emby`) are unchanged on purpose, so
  library sort and filter settings and home sections stay shared with the official clients.
- Personal default server: `ForkServerConfig.DEFAULT_SERVER_ADDRESS` (`fork/startup/ForkServerConfig.kt`, currently
  `http://192.168.8.40:8096`). On first launch with no stored servers the app connects to it automatically and opens its
  user picker (falling back to server selection if unreachable). Manual "enter server address" is also prefilled with it.

### Release signing

Release builds are signed only when these four properties are set. Keep them outside the repo, for example in
`~/.gradle/gradle.properties`:

```properties
keystore.file=/home/<you>/keys/jellyfin-fork.jks
keystore.password=...
signing.key.alias=jellyfin-fork
signing.key.password=...
```

Create the key once (`keytool -genkeypair -v -keystore jellyfin-fork.jks -alias jellyfin-fork -keyalg RSA
-keysize 4096 -validity 36500`) and back it up. Builds signed with a different key cannot update the installed
app.

Build and install with `./gradlew assembleRelease` (or `assembleDebug`), then
`adb install -r app/build/outputs/apk/...`.

## Conventions (keep rebases cheap)

- Put new code in `org.jellyfin.androidtv.fork.*`. Register its Koin definitions in a `forkModule`
  (`fork/di/ForkModule.kt`, added with the first feature that needs one) with a single line in
  `di/KoinInitializer.kt`.
- Put new strings in `values/strings_fork.xml`, never in `strings.xml`. Weblate rewrites that file and the
  69 translations on every upstream release.
- Prefer adding a new screen or destination over editing the large upstream Java classes
  (`FullDetailsFragment`, `BrowseGridFragment`, `ItemRowAdapter`, `HomeRowsFragment`).
- Mark every edit to an upstream file with a `// Fork:` comment and list the file below.
- Kids mode relies on server-side restrictions: a separate Jellyfin user per child with max parental rating,
  library access, tags and schedules set on the server. Client-side locks are a convenience on top, not the
  security boundary.

## Upstream files changed

| File | Why |
|------|-----|
| `gradle.properties` | Fork application id and version |
| `drawable/app_logo.xml`, `drawable/app_banner_foreground.xml`, `mipmap-*/app_banner.png` | Deexfin wordmark |
| `app/build.gradle.kts` | Application id from `fork.application.id`; search authorities and `app_id` derived from it; fork app name |
| `app/src/main/res/xml/backup_rules.xml`, `backup_content.xml` | Don't back up the auth store (it holds access tokens); preference file names follow the fork id |
| `auth/repository/SessionRepository.kt` | New `signOut()`: destroy the session and clear the shared `ApiClient` credentials (switch user, rejected login). Plain `destroyCurrentSession()` keeps them because it also runs when the app goes to the background and external or background playback still needs them |
| `integration/LeanbackChannelWorker.kt` | `clearPrograms()` helper; publishing and clearing share a lock, and a run skips publishing when the user changed while it fetched. Watch Next minimal diff (`fork/integration/WatchNextLogic.kt`): keeps surviving rows so order and engagement survive, updates changed resume positions, remembers launcher-dismissed items so they are not re-added, and skips kid profiles unless `watchNextKids` is enabled |
| `ui/shared/toolbar/MainToolbar.kt` | Switch user calls `signOut()` and clears launcher programs. Not used since the navigation bar (`fork/nav/NavBar.kt`), which does the same |
| `ui/browsing/SuggestedMoviesFragment.kt` | "Because you watched" only uses movies that were played |
| `ui/home/HomeRowsFragment.kt` | Adds the spotlight row (`fork/home/`) first, and the discovery rows after Next Up, or after Continue watching without Next Up, otherwise last, and refreshes them on resume. Shows the selected item on the stage, wide cards for Continue watching and Next up, no library tiles (they are in the navigation bar). `UserDataChanged` refreshes only affected cards in place and updates the discovery rows without rebuilding other rows |
| `ui/search/SearchFragment.kt` | Navigation bar instead of the toolbar; overlays recents/suggestions when blank and hints on no results (`fork/search/`) |
| `ui/home/HomeRowsFragment.kt` (additional Fork edit), `util/KeyProcessor.java`, `data/repository/ItemMutationRepository.kt` | Long-press item menu `Remove from Continue Watching` with confirmation: `clearResumeProgress` sets `playbackPositionTicks` to 0 via `/UserItems/{id}/UserData` (keeps unwatched/favorites, verified on 10.11), and `UserDataChanged` removes zero-position items from `QueryType.Resume` rows in place |
| `ui/itemhandling/ItemLauncherHelper.kt` | `getUserViewDestination` prefers filter grid over smart screen when `libraryFilterGrid` is enabled |
| `ui/navigation/NavigationRepository.kt` | Routes the home destination to `KidHomeFragment` for kid-flagged profiles (own fragment class so `HomeRowsFragment` never swaps inside a dying view) |
| `data/service/BackgroundService.kt` | Requests backdrops at screen width instead of full size, and only keeps the visible one decoded |
| `di/AppModule.kt` | Image memory cache of 15% instead of 25% |
| `di/KoinInitializer.kt`, `di/PreferenceModule.kt`, `preference/PreferencesRepository.kt` | `forkModule`, and loading `ForkPreferences` with the other preferences. Compose uses the app's `ImageLoader` instead of Coil's own, see Memory |
| `ui/playback/VideoManager.java` | Smaller video buffer on TV sticks, and cached images are released when playback starts, see Memory |
| `ui/browsing/MainActivity.kt` | Releases cached images when the app is left. Draws the stage behind all screens; a trailer that covers the screen gets the keys and back first; `dispatchKeyEvent` routes next-episode card and pause overlay keys before player overlay consumes them |
| `ui/navigation/Destinations.kt` | `libraryFilterGrid` and `movieEnd` destinations; `libraryBrowser` opens the filter grid for movie/show libraries when `libraryFilterGrid` is on |
| `preference/UserPreferences.kt`, `di/PreferenceModule.kt` | `UserPreferences` accepts a backing `SharedPreferences`; `PER_USER_PLAYBACK_KEYS` (`ScopedUserSharedPreferences`) store playback, subtitle appearance, next-up timeout and segment skip actions per profile on this device |
| `ui/search/SearchViewModel.kt` | `isSearching` `StateFlow` so the search empty/hints view never flashes while a debounced search is in flight |
| `ui/startup/StartupActivity.kt`, `ui/startup/fragment/ServerAddFragment.kt` | Auto-connect to the personal default server on first launch and prefill manual server address |
| `ui/browsing/EnhancedBrowseFragment.java`, `BrowseRecordingsFragment.java`, `BrowseViewFragment.java`, `BrowseFolderFragment.kt`, `layout/enhanced_detail_browse.xml` | Navigation bar, and the stage instead of their own title, info and background |
| `ui/browsing/BrowseGridFragment.java` | Movies, shows and collections get the poster wall with the stage next to it (`layout/fork_grid_browse.xml`) |
| `ui/itemdetail/FullDetailsFragment.java`, `FullDetailsFragmentHelper.kt`, `ui/DetailRowView.kt`, `ui/presentation/MyDetailsOverviewRowPresenter.kt` | Details on the stage (`layout/fork_row_details.xml`), trailers play in the app, up to 7 visible buttons |
| `ui/presentation/CardPresenter.kt`, `GridButtonPresenter.kt`, `ui/TextUnderButton.kt`, `ui/base/colorScheme.kt` | Look of cards and buttons; no title below cards when the stage shows it |
| `ui/settings/routes.kt`, `ui/settings/screen/customization/SettingsCustomizationScreen.kt` | The fork's settings (`fork/settings/`): trailer preview, library preview pane, discovery row toggles, Profiles & kids |
| `ui/playback/PlaybackController.java`, `ui/playback/CustomPlaybackOverlayFragment.java`, `layout/vlc_player_interface.xml` | Next-episode card at credits / last 30s (`fork/playback/`): `ensureNextItem` queue helper, card view, keys and position hooks. Pause overlay with cast and chapters (`PauseOverlaySession`, `PauseOverlayView`); movie end with nothing queued next opens `movieEnd` screen instead of closing |
| `ui/settings/compat/SettingsViewModel.kt`, `ui/settings/compat/MainActivitySettings.kt` | Opening settings from a kid profile asks for the parent PIN; hosts the PIN prompt dialog (`KidUnlockPrompt`) |
| `ui/InteractionTrackerViewModel.kt`, `integration/dream/DreamViewModel.kt`, `di/AppModule.kt`, `ui/settings/screen/screensaver/SettingsScreensaver*.kt` | Screensaver enabled/timeout and age limit read and saved per user via `PerUserPreferences`, falling back to device values until set |
| `layout/{clock_user_bug,fragment_full_details,text_under_button,view_row_details}.xml`, `values/{colors,dimens,styles,theme_jellyfin}.xml` | Matching look |

## The stage

`fork/stage/` draws the backdrop, details and trailer of the focused title, once for the whole app and behind all
screens. So there is one full size image and at most one trailer player in memory, and a trailer goes on when its
title is opened. A screen creates a `StageBinding` with a `StageLayout`, calls `show()` when the selection changes and
leaves the space in `StageMetrics` / `values/dimens_fork.xml` free. Only two color gradients there: the API 36 Android
TV emulator crashes drawing one with three stops.

`fork_row_details.xml` and `fork_grid_browse.xml` are bound with the view binding of the upstream layout they replace,
so they need all its views. `SharedLayoutTests` fails when upstream adds one.

Trailers (`fork/trailer/`) start when a movie or series keeps the focus for 1.2 seconds:

- Files on the server come first (Jellyfin local trailers, for example `<movie>-trailer.mp4` next to the movie, which
  tools like Trailarr download). They start fast, have no ads and fill the backdrop.
- Otherwise the official YouTube IFrame player in a WebView. Nothing may cover it, so it has its own 16:9 panel. Its
  SurfaceView is ordered above the window: Fire TV's WebView plays video in one that ignores view scale and relies on
  a hole punch the background covers. The origin and widget referrer are `https://<applicationId>/`. It is
  transparent until the player is ready, because the page is a black box until then, and visible before it plays.
- Up to four trailers of a title are tried for up to 30 seconds, with one retry for failures that can go away. One that
  is refused is skipped for 10 minutes, not forever: YouTube limits devices that open many players with the same
  error 150 it uses for videos that can't be embedded.
- They stop on focus changes, dialogs, settings, the screensaver, playback and when memory stays low. The
  available memory is checked before a WebView starts and while a trailer plays, instead of using
  `ComponentCallbacks2`: Fire TV reports critical memory for a moment whenever a WebView starts, and Android 14 and
  later report nothing to foreground apps.
  Previews are off on low RAM devices, and silent while the user's music plays.

Settings are in Customization: *Trailer previews* (off, muted, with sound) and *Preview next to library grids*. They are
stored per user on the server in the display preferences `"deexfin"`, never as new `HomeSectionType` values in the
`usersettings` preferences the official clients share.

Memory on the emulator (debug build, total PSS): about 240 to 290 MB before and 260 to 300 MB after the redesign. A
YouTube trailer adds a WebView process of about 155 MB while it plays, a trailer file does not. On a Fire TV with 1.7 GB (AFTKRT) the app takes about 215 to 290 MB and the
WebView process about 150 MB.

## Memory

A Fire TV stick has 1.7 GB, and `lmkd` closes the heaviest app, also one on the screen, when less than 5% of the swap
is free (`ro.lmk.swap_free_low_percentage`, `ro.lmk.kill_heaviest_task`). On 2026-12-24 that hit Deexfin at 315 MB
while a user left it. `fork/memory/DeviceMemory.kt` has the limits:

- **Video buffer:** ExoPlayer keeps up to 138 MB of video in memory. Devices up to about 2 GB get 64 MB, 11 seconds of a
  45 Mbps movie. Only for the buffer length *Auto*: choosing *Large* or *Extra large* gives the full size back.
- **Images:** one `ImageLoader`, and so one cache (15% of the heap, 58 MB on a stick). `rememberAsyncImagePainter` uses
  Coil's singleton, which `KoinInitializer` points to the same loader; without it Compose screens fill a second cache of
  77 MB. The cache is released when playback starts and when the app is left. Images on the screen are not affected.
- **YouTube trailers:** the image cache is released before a WebView starts with less than 10% of the swap free. Don't
  block or stop trailers for low swap, 0.20.1-fork.14 did and they ended after 6 seconds: an idle stick has about 15%
  free, a WebView takes it to 2 to 8%, and `lmkd` then closes cached apps (`oom_adj` 900 and up) and not the one on the
  screen. `ActivityManager.MemoryInfo.lowMemory` is what stops them.

To measure, read `/proc/<pid>/smaps` with `run-as`. `dumpsys meminfo` runs a garbage collection first and hides peaks.
`dumpsys activity exit-info <package>` and `dumpsys dropbox --print data_app_crash` show why Android closed the app.

## Updating to a new upstream release

```sh
git fetch upstream --tags
git branch release/v<old> master            # keep the old base
git rebase --onto v<new> v<old> master      # replay fork commits onto the new tag
# fix conflicts (rerere is enabled, so repeated conflicts resolve themselves)
# set jellyfin.version=<new>-fork.1 in gradle.properties and commit it, then:
./gradlew assembleDebug testDebugUnitTest
git push --force-with-lease origin master release/v<old>
git push --force-with-lease github master release/v<old>
```

## Home discovery, next-episode card, and profiles & kids

Discovery rows (Customization -> *Because you watched rows* / *Favorites row*):
- Row toggles are in `ForkPreferences` (server display prefs `"deexfin"`). They apply when home resumes and immediately when
  the settings dialog closes (`HomeRowsFragment` watches `SettingsViewModel.visible`, since `SettingsDialog` leaves home resumed).
- "Because you watched" fetches 50 similar items and keeps the first 20 with `played != true` and `unplayedItemCount != 0`
  (`unwatchedSimilarItems()`), because on Jellyfin 10.11 series often have `played` unset.
- Rows are `DiscoveryItemRowAdapter` instances with a chunk size of 0 (leanback paging never mixes in upstream queries) and
  never remove themselves from the parent adapter: `HomeFragmentDiscoveryRow` owns placement via `syncRows()` so Favorites
  can come back when its first item arrives. A `UserDataChanged` message for the current user refreshes matching cards in
  place, removes newly watched items from "Because you watched", and requeries only Favorites on favorite/unfavorite changes.

Next-episode card (`fork/playback/`, on the legacy player):
- Shows on episodes only (never movies or Live TV) when position passes the outro segment start, or in the last 30 seconds
  when the episode has no outro segment. Outros set to auto-skip are left to the existing Skip Credits action, which already
  jumps to the end-of-file Next Up flow.
- Controls overlay hidden: first direction key highlights *Play next*, Left/Right move between *Play next* and *Dismiss*, OK
  activates a highlighted button (OK with nothing highlighted still pauses), Back dismisses the card for this episode, Up/Down
  on a focused card releases the highlight. Dismissal lasts until the episode changes; controls opening hides the card.
- Keys are routed from `MainActivity.dispatchKeyEvent` via `NextEpisodeCardKeyRouter` because `PlaybackSupportFragment`'s key
  intercept listener is only wired to its `VerticalGridView` (focus on the player `SeekBar` or video surface never reaches it).
  Remote Back also uses a Compose `BackHandler` on the card, because Android 13+ `OnBackPressed`/`OnBackInvoked` back presses
  reach the player without going through `dispatchKeyEvent`. Held OK repeats and paired ACTION_UP are swallowed by the card.
- *Play next* runs `PlaybackController.next()` in place (adding the fetched next episode with `ensureNextItem` if the queue
  didn't already have one), so the player fragment is never replaced. Next episode comes from the queue first, then
  `TvShowsApi.getEpisodes(startItemId = current.id)` picking the first item that isn't the current one.
- When the end-of-file Next Up behavior is disabled upstream (`NextUpBehavior.DISABLED`) the card still offers manual play-next,
  and if playback reaches the end `itemComplete()` keeps its upstream behavior.

Per-user settings and kids mode (`fork/preference/PerUserPreferences.kt`, `fork/kids/`, `fork/settings/KidPinScreens.kt`):
- `PerUserPreferences` is a `SharedPreferenceStore` over `UserScopedSharedPreferences`, which stores each user's values in
  `fork_user_prefs_<userId>` and falls back to device-wide default prefs for keys that user hasn't set yet. Writes never touch
  the fallback. It is wired for screensaver settings (enabled, timeout, age limit required/max); other `UserPreferences`
  settings are still device-wide. Local files `fork_kids_mode` and `fork_user_prefs_*` are not in the backup `<include>`
  allowlists, so they never leave the device.
- Kid flags are local per Jellyfin `userId` on this device (`KidsModeManager.kidUserIds`). A user can only be marked as a kid
  when a parent PIN is set (marking without one opens the PIN setup screen).
- The parent PIN is 4-8 digits, stored only as a salted SHA-256 hash. Leaving a kid profile via the navigation bar's user
  button or opening settings (`SettingsViewModel.show()`) calls `KidsModeManager.withUnlockOrRequest`, which runs immediately
  for non-kids and otherwise opens `KidUnlockPrompt` (an on-screen keypad, no IME needed on TV remotes). Entering the PIN unlocks
  until the app goes to the background or the signed-in user changes.
- Kids cannot reach settings at all without the PIN, which also protects `always_authenticate` and authentication settings.

## Known gaps

- The grid next to the preview always scrolls vertically and ignores the grid direction setting. The poster size
  setting picks the number of columns.
- When "always authenticate" is on or auto sign-in is off, the app destroys the session every time it goes to
  the background, but the launcher rows and the API client keep the last user. That needs a per-profile launcher
  policy, which belongs with kids mode.
- Switching user while music plays may lose the final playback report, because the client is cleared right after
  the audio queue is.
- The TV search provider can still return a result it started fetching before sign-out.
- Kid flags and the parent PIN hash are local to each device (a kid profile on another Fire TV still has to be marked
  there once, and each device has its own PIN). A forgotten PIN can be reset from the unlock prompt with a server admin
  account's username and password. Server parental controls remain the security boundary.

## Roadmap

This is the result of a three-model audit (Claude Opus 5.5, GPT-6.2 Sol, Kimi K3.1 Pro) of upstream v0.20.1.

Foundation that lands with its first feature, not ahead of it:
- A session-scoped item query repository, cancelled when you leave the screen or switch user, using the light field
  sets. It replaces the process-scoped `ItemRowAdapter` loading (`ItemRowAdapterHelper.kt`) for new screens.
- Compose TV row and grid primitives with focus restore, built on `ui/base` and `:design`.
- Per-user local preference store: `PerUserPreferences` now exists and stores the screensaver settings per profile.
  Playback and auth settings are still device-wide.

Features:
- **Discovery and home:** Done: home rows for "Because you watched" (the two most recently watched movies or
  series, using similar items) and Favorites. Not used: `MoviesApi.getMovieRecommendations`, which on Jellyfin
  10.11 returns every movie in name order for each category. Favorites shows right away and the "Because you
  watched" rows are inserted above it once loaded, so the rest of home doesn't wait for them. Their titles are
  re-checked whenever home resumes. Done: toggles for both discovery rows in Customization, watched titles hidden
  from similar items, Favorites coming back when the first favorite is added while home is open, and rows updated
  in place on `UserDataChanged` instead of reloading them all. Done: search empty-state with recent searches (per user, local) and
  genre suggestions, plus matching hints when a search returns no results (`fork/search/`). Also the library filter
  grid (`fork/library/`): Compose poster grid with a filter sheet (genres, official ratings, years, unwatched, favorites,
  HD/4K, subtitles via `FilterApi.getQueryFilters` and `getQueryFiltersLegacy`), sort field/direction, an A–Z jump rail,
  and state saved per library on the device. Paged loading (`LibraryGridPager`): page 0 (48 items) loads immediately and
  other pages fetch on scroll into a window sized by `totalRecordCount`, while a lightweight A–Z index (SortName only)
  builds in background batches for exact letter jumps. Legacy filter options omit `mediaTypes` because Series have no
  MediaType on Jellyfin 12.4 (passing Video returned empty filters for TV libraries). Toggle in Customization.
- **Tonight's Pick:** Done: a Tonight's Pick tab in `NavBar` (`fork/picks/TonightPickScreen.kt`) lets the viewer pick a
  genre/mood (from `/Items/Filters2`), max runtime (90m / 2h / 2.5h / any), and unwatched-only, then shows three random
  movie posters with title/overview info, one-click Play per card, `Pick 3 new ones` (avoids both recently offered and
  currently shown movies), and `Shuffle & play all` queue shuffle via `PlaybackLauncher`. Criteria and recent offers
  are saved locally per user (`TonightPickStore`); queries use `userId` so server permissions apply to kids too.
- **Profiles and kids mode:** Done (foundation): local kid flag per user, parent PIN (4-8 digits) required to leave a
  kid profile or open settings (kids can no longer turn off `always_authenticate`), per-profile screensaver settings.
  Done: quick one-tap profile switcher from the avatar in `NavBar` (switching into a kid profile never asks for the
  PIN; switching from a kid to an adult profile does), simplified kid home (Continue watching, Next up, New for you,
  Favorites large poster rows, simplified top bar without search/settings), per-profile playback and subtitle appearance
  settings (`ScopedUserSharedPreferences` on `UserPreferences`), admin-verified PIN recovery, and a launcher Watch Next
  opt-out for kid profiles. Next: server-synced kid flags, playback/auth quality settings extended to `UserPreferences`
  codecs where appropriate.
- **Filtering and browse:** A Compose library grid with a filter sheet filled from `FilterApi.getQueryFilters`
  (genre, year, rating, unwatched, 4K/HD, subtitles), a sort direction and an A–Z rail, saved per library.
- **New home:** Done: the stage, a navigation bar with every library, and a row with the six newest unwatched movies
  and series that have a backdrop (`fork/home/HomeFragmentSpotlightRow.kt`). On Jellyfin 10.11 `isPlayed` does not
  filter series, so the row drops watched titles itself. Next: let users arrange the fork's rows.
- **Details:** Done: details on the stage. Possible later: a Compose details screen for movies, series and episodes, opened only from the typed call sites in
  `ItemLauncher.java` (`itemDetails(UUID)` also serves people and albums). My List is Favorites, not a playlist:
  adding a series to a playlist adds its episodes.
- **Playback flow:** Done: next-episode card on the legacy player when credits start (or the last 30 seconds without an
  outro segment), playing next in place. Done: when a movie finishes with nothing queued next, `MovieEndFragment` offers similar titles (unwatched movies
  first) that start in place, Play again, and an optional countdown into the top similar movie (`movieEndCountdown`).
  Episode `NextUpFragment` countdown/timeout is controlled by per-profile `nextUpTimeout`.
- **Engagement polish:** Done: Watch Next minimal-diff update, dismissal memory, and kid-profile opt-out; pause
  overlay with cast avatars and tappable/jumpable chapter cards (`fork/playback/PauseOverlay*`, toggle `pauseOverlayEnabled`).

Not feasible with Jellyfin data: arbitrary preview clips without trailers, a real Top 10 (no cross-user
ranking without the Playback Reporting plugin; use honest rows such as Top rated), scene-aware X-Ray, and several
profiles inside one Jellyfin user. Skip intro and credits already work through media segments, filled by a server
plugin such as Intro Skipper.

Order agreed by a second three-model review aimed at a streaming-service feel: home (spotlight), playback flow,
details, profiles and kids, then the optional extras.
