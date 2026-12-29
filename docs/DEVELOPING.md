# Building and releasing Uphill

For people who want to work on the code. To just use Uphill, see the [README](../README.md).

## Build for Android

Requires JDK 17+ and the Android SDK (platform 37.2).

```bash
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install it with
`adb install -r <apk>`, open Uphill, and tap **Set as wallpaper** in Settings.

## Build for desktop

`shared/` holds the tasks, the scene and the screens; `app/` (Android) and `desktop/` (Mac and Windows)
both compile it and add only what their system needs. Widgets are on Android and Mac.

```
./gradlew :desktop:run          # try it
./gradlew :desktop:test
./gradlew :desktop:packageDmg   # on a Mac; packageExe on Windows
```

The `Desktop` GitHub Actions workflow builds and tests all three installers.

## Code map

| Path | Role |
|---|---|
| `shared/…/data/TaskStore.kt` | Single source of truth: tasks, summits and focus, saved as JSON; observed by app, wallpaper and widget |
| `shared/…/scene/SceneModel.kt` | Tasks + clock → what the scene should show (progress, mist, cairns) |
| `shared/…/scene/SceneAnimator.kt` | Eases the boulder toward its target; says when drawing can stop |
| `shared/…/scene/SceneRenderer.kt` | Draws the scene on every platform |
| `app/…/wallpaper/UphillWallpaperService.kt` | The live wallpaper; draws only while visible, about 30 fps while moving, otherwise once a minute |
| `shared/…/ui/` | The screens: `App.kt` (tabs and the two-pane layout), Home, Focus and Settings, and `Theme.kt` (design tokens and components) |
| `app/…/widget/TaskWidget.kt`, `SmallWidget.kt` | The home-screen widgets |
| `app/…/platform/FocusNotice.kt` | Android's focus timer notification, and the one that rings at the end; `TimerService.kt` keeps it ticking in the status bar; `tools/focus-sound.py` makes the sounds |
| `desktop/widget/Timer.swift` | The Mac's menu bar timer |
| `app/…/platform/`, `desktop/…/platform/` | What differs per system: drawing calls, haptics or sound, storage |
| `desktop/…/Main.kt` | The desktop window, Mac menus and shortcuts |
| `shared/…/data/QuickAdd.kt` | Understands days, times and repeats typed with a task; `tools/quick-add.txt` checks it and its twin on the web |
| `desktop/…/Wallpaper.kt` | The live wallpaper on a Mac and on Windows |
| `desktop/…/platform/WindowsDesktop.kt` | Where that goes on Windows: a window behind the desktop icons |
| `desktop/widget/` | The Mac desktop widget, in Swift; building the Mac app needs Xcode |
| `desktop/…/platform/Installer.kt`, `app/…/platform/Installer.kt` | Put a downloaded update in place |

## Battery (Android)

The wallpaper never draws while hidden. Once the boulder settles it redraws only once a minute, so
the sky keeps up with the clock and the day resets at midnight. The widget keeps up as well, without waking the phone.
Only reminders wake it.

## Uphill Test (Android)

An app of its own, with a blue icon, that sits beside Uphill and gets what's new first. It has its own tasks, updates and files in Google Drive.
Write what to try in `app/test-notes.txt`, then run `tools/test-release.sh`: phones with Uphill Test are offered the build in the app, and nobody
else is. Its files are in the pre-release called `test`. To let it sync, Google needs an Android client for `com.uphill.app.test` with the same SHA-1 as Uphill's.

## Releasing

Syncing needs a client id from Google, set up once with `tools/google-setup.sh`; builds without it leave it out of Settings.
Google Calendar uses the same clients; the project needs the **Google Calendar API** switched on and the `calendar.events.owned.readonly` permission added under **Data Access**.
The web version needs its own client, of type **Web application**, with `https://getuphill.vercel.app/api/google` as its redirect URI. Its id and
secret go into the Vercel project as `GOOGLE_WEB_ID` and `GOOGLE_WEB_SECRET`. To try it without Google, run `node tools/web-server.mjs`.

Installed apps read the latest GitHub release to announce updates, so every release needs:

- a tag like `v1.6.0`, newer than the last;
- notes that **open with one short, plain sentence**, which is what the banner shows;
- the four files under the exact names in the README's download table;
- at the end of those notes, the signature that `tools/update-json.sh notes v1.8.0 notes.md folder-with-the-four-files` adds. GitHub doesn't show it;
- **once it is public**, an updated `update.json` on `main`, which is where the apps look:
  `tools/update-json.sh v1.8.0 notes.md folder-with-the-four-files > update.json`. It holds their checksums, and the apps
  refuse a file that doesn't match, so use the very files that were uploaded. It doesn't belong on the release page.

Both are signed with a key that `tools/update-json.sh key` makes once, in `~/.uphill`, next to the Android one. It never goes to GitHub, so someone
who gets into the repository still can't hand out a fake update: the Mac and Windows apps only offer what this key has signed, and Android checks its
own. **Keep a backup of that folder.** Without it, installed apps can't be updated anymore and everyone has to download Uphill again.

To see the banner, build an "old" app: `./gradlew :desktop:run -PappVersion=1.0.0`.
