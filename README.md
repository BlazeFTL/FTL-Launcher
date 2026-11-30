<div align="center">

# FTL Launcher

**A fast, lightweight Android launcher modeled on SparkOS 13.9 Launcher.**

No AndroidX. No bloat. Just a smooth home screen that feels native.

<br>

![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Language](https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Build](https://img.shields.io/badge/build-GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white)
![Version](https://img.shields.io/badge/version-1.1-EF5350?style=for-the-badge)

</div>

---

## Why this exists

Spark Launcher from SparkOS 13.9 has a clean look, snappy motion, and a feature set that stays out of the way. FTL Launcher recreates that experience from scratch as a standalone app.

| | |
|---|---|
| **Goal** | Match the look, layout, and motion of the original |
| **Approach** | Plain Android framework APIs. No AndroidX dependencies |
| **Typography** | System font, so text matches the rest of your device |
| **Package** | `com.blazeftl.launcher3` |

---

## Features

### Home screen

- Free icon and widget placement on every page
- Folders with live 4-icon previews and editable names
- Page dots and a shrinking page-card view while dragging
- Dock with optional translucent background and opacity slider
- Optional Google-style search bar in the dock, with corner radius control
- Wallpaper scrolling, zooming, short parallax, and single-page centering
- Lock layout to prevent accidental changes
- Optional home screen rotation

### Quickspace

- **At A Glance** header with greeting and date
- Random short wellness messages
- **Now playing** line for the track currently playing
- Extended style toggle

### Drag and long press

- **Remove** and **Uninstall** drop targets at the top while dragging
- Long-press menu: **App info**, **Hide app**, **Uninstall**, **Widgets**, **Kill**
- Home long press: **Home settings**, **Widgets**, and **Wallpaper & style**
- Shake to reorganize the current page and fill empty gaps

### App drawer

- Smooth swipe up and down with spring physics
- Search bar at the top
- Custom grid: 4 to 12 columns, auto or fixed rows
- Adjustable row height and background opacity
- Fast-scroll thumb
- Hidden apps and lock-protected apps (device credential required to open)

### Icons

- Icon pack support
- Themed icons with forced monochrome fallback
- Notification dots
- Adjustable icon size, label font size, and label line count

### Gestures

- Double tap on empty space to turn the screen off
- Shake actions: Flashlight, Lock screen, App drawer, or Camera
- Adjustable shake intensity
- Adjustable haptic feedback strength

### Performance

- Spring-driven page snaps and drawer motion
- High refresh rate mode, so the launcher stays at your display's maximum rate
- Background icon pre-rendering
- Recycled drawer rows and throttled wallpaper calls

---

## Install

1. Download the latest APK from the [Releases](../../releases) page or from the Actions artifact `FTLLauncher-apk`.
2. Install it and allow installs from unknown sources if prompted.
3. Press Home and choose **FTL Launcher** as the default Home app.

### Optional permissions

| Permission | Enables |
|---|---|
| Notification access | Notification dots and the Now playing line |
| Accessibility service **FTL Launcher** | Double tap to sleep and shake to lock |

Both are optional. The launcher works without them.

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
gradle assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`.

### Build with GitHub Actions

Push to `main` or `master`, or run the **Build APK** workflow manually. The signed APK is uploaded as the `FTLLauncher-apk` artifact.

---

## Project layout

```
app/src/main/java/com/spark/clone/
├── LauncherActivity.kt    Home screen, menus, folders, widgets
├── SettingsActivity.kt    All settings pages
├── DrawerView.kt          App drawer
├── DragController.kt      Drag and drop, drop bar
├── Workspace.kt           Page container and paging
├── Views.kt               Cells, bubbles, folders, page dots
├── Quickspace.kt          Greeting, date, messages
├── IconCache.kt           Icon packs and themed icons
├── Model.kt               Items and persistence
├── Motion.kt              Spring animations
├── Services.kt            Notification and accessibility services
├── Prefs.kt               Preferences and defaults
├── Ui.kt                  Custom switches, sliders, glyphs
└── Util.kt                Helpers
```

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

Built by [BlazeFTL](https://github.com/BlazeFTL)

</div>
