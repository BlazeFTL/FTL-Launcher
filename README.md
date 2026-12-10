<div align="center">

<img src="docs/banner.png" alt="FTL Launcher" width="100%">

<br>

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![AndroidX](https://img.shields.io/badge/AndroidX-none-1D4ED8?style=for-the-badge)

[![Build](https://img.shields.io/github/actions/workflow/status/BlazeFTL/FTL-Launcher/build.yml?style=flat-square&logo=githubactions&logoColor=white&label=build)](https://github.com/BlazeFTL/FTL-Launcher/actions)
[![Last commit](https://img.shields.io/github/last-commit/BlazeFTL/FTL-Launcher?style=flat-square&logo=git&logoColor=white&color=3B82F6)](https://github.com/BlazeFTL/FTL-Launcher/commits)
[![Stars](https://img.shields.io/github/stars/BlazeFTL/FTL-Launcher?style=flat-square&logo=github&color=F59E0B)](https://github.com/BlazeFTL/FTL-Launcher/stargazers)
[![Repo size](https://img.shields.io/github/repo-size/BlazeFTL/FTL-Launcher?style=flat-square&color=6366F1)](https://github.com/BlazeFTL/FTL-Launcher)
![Min SDK](https://img.shields.io/badge/minSdk-26-3B82F6?style=flat-square)
![Target SDK](https://img.shields.io/badge/targetSdk-34-1D4ED8?style=flat-square)
![Version](https://img.shields.io/badge/version-1.1.0-EF5350?style=flat-square)

**A fast, lightweight Android launcher modeled on SparkOS 13.9 Launcher.**
No AndroidX. No bloat. A smooth home screen that feels native.

[Screenshots](#screenshots) &nbsp;•&nbsp; [Features](#features) &nbsp;•&nbsp; [Install](#install) &nbsp;•&nbsp; [Settings](#settings) &nbsp;•&nbsp; [Build](#build-from-source)

</div>

---

## Screenshots

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/home.webp" alt="Home screen" width="100%"><br>
      <sub><b>Home screen</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/app-drawer.webp" alt="App drawer" width="100%"><br>
      <sub><b>App drawer</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/home-settings.webp" alt="Home settings" width="100%"><br>
      <sub><b>Home settings</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/icons.webp" alt="Icon settings" width="100%"><br>
      <sub><b>Icons</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/home-screen-options.webp" alt="Home screen options" width="100%"><br>
      <sub><b>Home screen options</b></sub>
    </td>
    <td></td>
  </tr>
</table>

---

## About

SparkOS 13.9 Launcher has a clean look, snappy motion, and a feature set that stays out of the way. FTL Launcher recreates that experience from scratch as a standalone app.

| | |
|---|---|
| **Goal** | Match the look, layout, and motion of the original |
| **Approach** | Plain Android framework APIs. No AndroidX dependencies |
| **Typography** | System font, so text matches the rest of your device |
| **Package** | `com.blazeftl.launcher3` |

---

## Features

<table>
<tr>
<td valign="top" width="50%">

### Home screen

- Free icon and widget placement on every page
- Folders with live 4-icon previews and editable names
- Page dots and a shrinking page-card view while dragging
- Dock with optional translucent background and opacity slider
- Optional Google-style search bar in the dock, with corner radius control
- Wallpaper scrolling, zooming, short parallax, and single-page centering
- Lock layout to prevent accidental changes
- Optional home screen rotation

</td>
<td valign="top" width="50%">

### App drawer

- Smooth swipe up and down with spring physics
- Search bar at the top
- Custom grid: 3 to 8 columns, auto or 4 to 12 rows
- Adjustable row height and background opacity
- Fast-scroll thumb
- Hidden apps and lock-protected apps (device credential required to open)

</td>
</tr>
<tr>
<td valign="top" width="50%">

### Quickspace

- **At A Glance** header with greeting and date
- Random short wellness messages
- **Now playing** line for the track currently playing
- Extended style toggle

### Icons

- Icon pack support
- Themed icons with forced monochrome fallback
- Notification dots
- Adjustable icon size, label font size, and label line count

</td>
<td valign="top" width="50%">

### Drag and long press

- **Remove** and **Uninstall** drop targets at the top while dragging
- App long-press menu: **App info**, **Hide app**, **Uninstall**, **Widgets**, **Kill**
- Home long press: **Home settings**, **Widgets**, and **Wallpaper & style**
- Shake to reorganize the current page and fill empty gaps

### Gestures

- Double tap on empty space to turn the screen off
- Shake actions: Flashlight, Lock screen, App drawer, or Camera
- Adjustable shake intensity and haptic strength

</td>
</tr>
</table>

### Performance

- Spring-driven page snaps and drawer motion
- High refresh rate mode, so the launcher stays at your display's maximum rate
- Background icon pre-rendering
- Recycled drawer rows and throttled wallpaper calls

---

## Install

1. Download the latest APK from the [Releases](../../releases) page or from a run of the **Build APK** workflow (the artifact is the APK itself).
2. Install it and allow installs from unknown sources if prompted.
3. Press Home and choose **FTL Launcher** as the default Home app.

> [!NOTE]
> Both permissions below are optional. The launcher works without them.

| Permission | Enables |
|---|---|
| Notification access | Notification dots and the Now playing line |
| Accessibility service **FTL Launcher** | Double tap to sleep and shake to lock |

---

## Settings

Long-press empty space on the home screen and tap **Home settings**.

| Section | What you can change |
|---|---|
| **Icons** | Icon pack, themed icons, icon size, font size, label lines |
| **Home screen** | Layout lock, wallpaper effects, status bar, dock, Quickspace, search bar |
| **Gestures** | Shake action, shake intensity, shake to reorganize |
| **App drawer** | Search bar, labels, grid size, row height, opacity |
| **Miscellaneous** | Rotation, high refresh rate, vibration, hidden and protected apps, restart |

---

## Build from source

**Requirements:** JDK 17 and Gradle 8.9.

```bash
git clone https://github.com/BlazeFTL/FTL-Launcher.git
cd FTL-Launcher
gradle assembleRelease                 # standard build
gradle assembleRelease -Poptimize=true # R8 + resource shrinking
```

The APK is written to `app/build/outputs/apk/release/`. Every build is signed with the bundled `app/spark.jks`, so updates install over each other without any secret setup.

### Build with GitHub Actions

Pushes to `main` or `master` build an APK automatically. To choose options, open **Actions**, select **Build APK**, and press **Run workflow**:

| Option | Effect |
|---|---|
| **Create a GitHub release** | Tags `v<version>`, publishes the APK and an auto-generated changelog |
| **Bump version** | Increments `version.properties` and commits it (`1.0.9` becomes `1.1.0`) |
| **Shrink APK** | Enables R8, resource shrinking and image optimization |

The APK is uploaded as a plain file, not a zip, and is named `FTLLauncher-v<version>.apk`. The current version lives in `version.properties`.

---

## Project layout

<details>
<summary>Show source tree</summary>

```
app/src/main/java/com/spark/clone/
├── LauncherActivity.kt    Home screen, menus, folders, widgets
├── SettingsActivity.kt    All settings pages
├── DrawerView.kt          App drawer
├── DragController.kt      Drag and drop, drop bar
├── Workspace.kt           Page container and paging
├── Views.kt               Cells, bubbles, folders, page dots
├── Quickspace.kt          Greeting, date, messages
├── Fonts.kt               System font weights
├── IconCache.kt           Icon packs and themed icons
├── Model.kt               Items and persistence
├── Motion.kt              Spring animations
├── Services.kt            Notification and accessibility services
├── Prefs.kt               Preferences and defaults
├── Ui.kt                  Custom switches, sliders, glyphs
└── Util.kt                Helpers
```

</details>

---

## Requirements

| | |
|---|---|
| Minimum Android | 8.0 (API 26) |
| Target Android | 14 (API 34) |
| Dependencies | Android framework only |

---

## Disclaimer

FTL Launcher is an independent project. It is not affiliated with or endorsed by SparkOS or the authors of Spark Launcher. All names belong to their respective owners.

---

<div align="center">

Built by [**BlazeFTL**](https://github.com/BlazeFTL)

</div>
