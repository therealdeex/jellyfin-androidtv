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
| `integration/LeanbackChannelWorker.kt` | `clearPrograms()` helper; publishing and clearing share a lock, and a run skips publishing when the user changed while it fetched |
| `ui/shared/toolbar/MainToolbar.kt` | Switch user calls `signOut()` and clears launcher programs |
| `ui/browsing/SuggestedMoviesFragment.kt` | "Because you watched" only uses movies that were played |
| `ui/home/HomeRowsFragment.kt` | Adds the discovery rows (`fork/home/`) after Next Up, or after Continue watching without Next Up, otherwise last, and refreshes them on resume |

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
- **New home:** Hero/spotlight, user-arranged rows, and an artwork memory budget. `BackgroundService` keeps every
  backdrop at full size today.
- **Details:** A Compose details screen, plus a watchlist built on a per-user playlist.
- **Engagement polish:** Watch Next tuning, post-play suggestions, next-up parity in the new player.
