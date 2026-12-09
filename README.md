# DynamicBar

A Dynamic Island-style live activity bar for Android. It sits around your phone's camera cutout and grows out of it to show what's happening, with smooth spring animations.

- **Charging:** a battery that fills up when you plug in
- **Music:** album art and a moving equalizer while something plays. Tap to open controls with play/pause, skip and a seek bar.
- **Notifications:** drop down from the camera. Tap to open, swipe up to dismiss.
- **Tap the camera:** opens the island at any time, showing music controls or the time and battery

It works on most phones with a centered hole-punch or notch. Phones with a corner camera or no cutout get a centered island instead.

## Install

1. Download the APK from the [latest release](https://github.com/aleksandarangelov06/DynamicBar/releases/latest) and open it on your phone. Android will ask you to allow installs from your browser or file manager.
2. Open DynamicBar and turn on **Island overlay** and **Notifications and music**.
   - If the DynamicBar switch in Accessibility is greyed out, use **Open App info** in the app and choose **Allow restricted settings**. Android does this for every app installed from an APK.
3. Optional: follow the in-app steps under **Show in the island** so notifications don't appear twice (see below).

Requires Android 10 or later.

## Gestures

| Gesture | Does |
|---|---|
| Tap the camera or island | Opens the island |
| Tap a notification | Opens it |
| Swipe up | Closes the island or dismisses a notification |
| Swipe down on the camera | Opens the notification shade |
| Long-press | Opens DynamicBar settings |

## Customizing

In the app you can:

- turn each kind of event on or off
- choose the animation style (Smooth, Bouncy or Snappy)
- choose an accent color, or match it to the album art
- adjust the curve of the pill and of the expanded island
- move and resize the island to line it up with your camera
- set how long notifications and charging stay up

The island shows itself while you adjust, so you can see the result.

## Avoiding double notifications

Android shows its own pop-up for every notification. To keep notifications from appearing twice, DynamicBar can turn those pop-ups off while it's running. That needs a permission ordinary apps can't request, so the app offers two ways to grant it once:

- **Shizuku** (no PC needed): install the free [Shizuku](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api) app, start it with Wireless debugging, then tap **Set up with Shizuku** in DynamicBar.
- **USB**: with USB debugging on, run:
  ```
  adb shell pm grant com.alek.dynamicbar android.permission.WRITE_SECURE_SETTINGS
  ```

Until one of these is done, island notifications stay off. You can turn them on anyway, but you'll see each notification twice.

DynamicBar turns Android's pop-ups back on when you turn it off in Accessibility settings. If you uninstall it while it's running, restore them with:

```
adb shell settings put global heads_up_notifications_enabled 1
```

## Privacy

The Accessibility permission is used only to draw the island over the status bar and to respond to taps on it. DynamicBar doesn't read your screen. Notifications and music info stay on your phone, and the app has no internet access.

## Building from source

The app is written in Kotlin with Jetpack Compose. You need JDK 17 and the Android SDK (platform 35).

```powershell
.\gradlew assembleDebug        # debug APK in app/build/outputs/apk/debug
.\install.ps1                  # build, install over USB and grant the pop-up permission
.\release.ps1                  # signed release APK in dist/ (needs keystore.properties)
```

The scripts expect the SDK path in `local.properties` and the JDK at `%USERPROFILE%\Android\jdk17` or in `JAVA_HOME`.

### Project layout

```
app/src/main/java/com/alek/dynamicbar/
  island/IslandController.kt   What to show and when (priorities, timeouts)
  island/IslandModels.kt       State types
  island/IslandLayout.kt       Sizes, positions and corner curves for each state
  island/IslandUi.kt           Compose UI and animations
  island/IslandOverlay.kt      Overlay windows and camera cutout detection
  service/                     Accessibility service, notification listener, media, pop-up control
  settings/IslandSettings.kt   User settings
  ui/                          Settings app
```

### Adding a new kind of event

1. Add a type to `IslandContent` in `IslandModels.kt`.
2. Give it a size and corner in `IslandLayout.kt`.
3. Draw it in `IslandBody` in `IslandUi.kt`.
4. Add a `show...()` function to `IslandController.kt` and call it wherever the event comes from.

---

<p align="center"><b>Alek Studios™</b></p>
