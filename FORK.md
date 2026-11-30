# Fork notes

Personal fork of [jellyfin-androidtv](https://github.com/jellyfin/jellyfin-androidtv), based on upstream
**stable releases**.

| Remote     | Repository                                         |
|------------|----------------------------------------------------|
| `origin`   | Gitea `deex/jellyfin-androidtv`                    |
| `github`   | GitHub `therealdeex/jellyfin-androidtv`            |
| `upstream` | GitHub `jellyfin/jellyfin-androidtv` (read only)   |

## Identity

- Application id: `fork.application.id` in `gradle.properties` (`dev.deex.jellyfin.androidtv`, debug builds add
  `.debug`). It installs next to the official app instead of over it. The Kotlin `namespace` stays
  `org.jellyfin.androidtv`, so sources and `R` imports match upstream.
- App name: `app/src/main/res/values/strings_fork.xml`.
- Version: `jellyfin.version` in `gradle.properties`, as `<upstream version>-fork.<n>`. Bump `n` for every build
  you install, and reset it to 1 on a new upstream release. Keep `n` at 98 or below, because the version code
  only has two digits for it. Android only installs an update with a higher
  version code.
- The server-side display preference client ids (`jellyfin-androidtv`, `emby`) are unchanged on purpose, so
  library sort and filter settings and home sections stay shared with the official clients.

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
| `app/build.gradle.kts` | Application id from `fork.application.id`; search authorities and `app_id` derived from it; fork app name |
| `app/src/main/res/xml/backup_rules.xml`, `backup_content.xml` | Don't back up the auth store (it holds access tokens); preference file names follow the fork id |
| `auth/repository/SessionRepository.kt` | New `signOut()`: destroy the session and clear the shared `ApiClient` credentials (switch user, rejected login). Plain `destroyCurrentSession()` keeps them because it also runs when the app goes to the background and external or background playback still needs them |
| `integration/LeanbackChannelWorker.kt` | `clearPrograms()` helper; publishing and clearing share a lock, and a run skips publishing when the user changed while it fetched |
| `ui/shared/toolbar/MainToolbar.kt` | Switch user calls `signOut()` and clears launcher programs |
| `ui/browsing/SuggestedMoviesFragment.kt` | "Because you watched" only uses movies that were played |
| `ui/home/HomeRowsFragment.kt` | Adds the spotlight row (`fork/home/`) first, with its own row presenter (no focus zoom), and the discovery rows after Next Up, or after Continue watching without Next Up, otherwise last, and refreshes them on resume |
| `data/service/BackgroundService.kt` | Requests backdrops at screen width instead of full size |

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

## Known gaps

- When "always authenticate" is on or auto sign-in is off, the app destroys the session every time it goes to
  the background, but the launcher rows and the API client keep the last user. That needs a per-profile launcher
  policy, which belongs with kids mode.
- Switching user while music plays may lose the final playback report, because the client is cleared right after
  the audio queue is.
- The TV search provider can still return a result it started fetching before sign-out.

## Roadmap

This is the result of a three-model audit (Claude Opus 5.5, GPT-6.2 Sol, Kimi K3.1 Pro) of upstream v0.20.1.

Foundation that lands with its first feature, not ahead of it:
- A session-scoped item query repository, cancelled when you leave the screen or switch user, using the light field
  sets. It replaces the process-scoped `ItemRowAdapter` loading (`ItemRowAdapterHelper.kt`) for new screens.
- Compose TV row and grid primitives with focus restore, built on `ui/base` and `:design`.
- A per-user local preference store. `UserPreferences` is device-wide today, so every profile shares the
  screensaver age limit, playback and auth settings.

Features:
- **Discovery and home:** Done: home rows for "Because you watched" (the two most recently watched movies or
  series, using similar items) and Favorites. Not used: `MoviesApi.getMovieRecommendations`, which on Jellyfin
  10.11 returns every movie in name order for each category. Favorites shows right away and the "Because you
  watched" rows are inserted above it once loaded, so the rest of home doesn't wait for them. Their titles are
  re-checked whenever home resumes. Next: let users turn the rows off, hide already watched titles from similar
  items, show the Favorites row again when the first favorite is added while home is open, update rows in place
  on `UserDataChanged` instead of reloading them all, and improve search with search hints and an empty-state
  (recent/suggested) view.
- **Profiles and kids mode:** Fast profile switching. A kid flag per user. Parent re-auth or a PIN to leave a kid
  profile or open settings; today any signed-in user can turn off "always authenticate". Per-profile screensaver
  and launcher content, and a simplified kid home.
- **Filtering and browse:** A Compose library grid with a filter sheet filled from `FilterApi.getQueryFilters`
  (genre, year, rating, unwatched, 4K/HD, subtitles), a sort direction and an A–Z rail, saved per library.
- **New home:** Done: a spotlight row at the top of home (`fork/home/HomeFragmentSpotlightRow.kt`) with large
  cards for the six newest unwatched movies and series that have a backdrop, and backdrops requested at screen
  width. On Jellyfin 10.11 `isPlayed` does not filter series, so the row drops watched titles itself. Its card
  scrim stays a two color gradient: the API 36 Android TV emulator crashes drawing a three stop one.
  Spotlight cards preview YouTube trailers via the official IFrame player in a WebView after 1.5 seconds of
  continuous focus, muted. The player occupies an unobscured inset 16:9 area on the right with no overlays;
  the left strip keeps the title/logo and details. Spotlight cards don't zoom on focus, and the video's
  SurfaceView is ordered above the window: Fire TV's WebView plays video in a SurfaceView that ignores view scale
  and relies on a hole punch the card's background covers. The origin and widget referrer are
  `https://<applicationId>/` (including the debug suffix). A single process-wide controller owns one WebView,
  never preloads, and destroys it on focus loss, rebind, pause, screensaver, memory pressure, end or error.
  Memory pressure uses `ComponentCallbacks2`, which Android 14 and later no longer send to foreground apps, so there
  the preview only stops on the other triggers. Low RAM devices and player areas smaller than 200×200 skip previews. Every YouTube trailer the item lists is
  tried in order: videos that can never play (YouTube errors 2, 100, 101, 150) are skipped for the process, while
  network errors and the 12 second startup watchdog retry twice with a backoff and again on the next focus. A
  WebView renderer crash pauses previews for a minute; a compile-time kill switch turns them off. Deferred: full-screen in-app trailers from the details button, local-trailer
  previews, and a user setting. Next: let
  users turn it off and arrange rows, with fork settings in their own display preferences (`"deexfin"`), never
  new `HomeSectionType` values in the `usersettings` preferences the official clients share. Keep only the
  current and next backdrop decoded.
- **Details:** A Compose details screen for movies, series and episodes, opened only from the typed call sites in
  `ItemLauncher.java` (`itemDetails(UUID)` also serves people and albums). My List is Favorites, not a playlist:
  adding a series to a playlist adds its episodes.
- **Playback flow:** A next episode card when the credits (outro segment) start, or in the last 30 seconds without
  one; today Next Up only shows after the file ends (`PlaybackController.java`). Similar titles after a movie.
  Build on the legacy player: the new one is off by default, has no Next Up and always skips intros.
- **Engagement polish:** Watch Next tuning. Optional local-trailer previews, off on low RAM devices. A pause
  screen with cast and chapter.

Not feasible with Jellyfin data: arbitrary preview clips without trailers, a real Top 10 (no cross-user
ranking without the Playback Reporting plugin; use honest rows such as Top rated), scene-aware X-Ray, and several
profiles inside one Jellyfin user. Skip intro and credits already work through media segments, filled by a server
plugin such as Intro Skipper.

Order agreed by a second three-model review aimed at a streaming-service feel: home (spotlight), playback flow,
details, profiles and kids, then the optional extras.
