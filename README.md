# DynamicBar

I wanted the iPhone's Dynamic Island on my Pixel, so I made one. DynamicBar draws a black pill around the front camera that grows to show what's going on: music, notifications, charging, alarms, directions and headphones connecting. Tap it to open it up, swipe up to close it.

It works best on phones with a centered hole-punch camera. If your camera is in a corner or there's no cutout, the island just sits in the middle of the status bar.

Needs Android 10 or newer. I test it on a Pixel 10a running Android 16, so that's where it looks its best.

## What it shows

Music gets the album art on the left and an equalizer on the right that moves with the actual sound (if you allow Music sync; otherwise it just bounces while something plays). Open the island for play/pause, skip, a seek bar, a button for Android's volume slider, and an output button to switch between your phone speaker and headphones. Tapping the album art opens the app that's playing.

Notifications drop down out of the camera. If a few come in at once they stack instead of replacing each other. Tap one to open it. Messages also get Reply, Like and Mark as read buttons when the app offers them, and you can type your reply right in the island. The buttons stay hidden while the phone is locked.

When you plug in, you get the battery level and roughly how long until it's full (Android's own estimate). Tap the island any other time and you'll see the battery with how long it should last.

Incoming calls open the island with Answer and Decline, then shrink to a call timer you can tap to hang up. Swipe up while it's ringing to get it out of the way. It works with any app that uses Android's call notifications.

Orders and rides from apps like Uber, Lyft and DoorDash sit in the pill with the arrival time when the app gives one, and a progress bar if the app has one.

Alarms show up while they're ringing, with the buttons from the Clock app. Google Maps and Waze put your next turn in the pill. When Bluetooth headphones or a speaker connect you get a little banner, with their battery if the device reports it. Popular ones like AirPods, Galaxy Buds, JBL speakers and cars get an icon that looks like them.

If two things are going on at once, like music and navigation, the open island has a switcher so you can flip between them.

Running timers and stopwatches are left out on purpose. Android 16 already puts those in its own chip on the left side of the status bar.

## Install

1. Grab the APK from the [latest release](https://github.com/aleksandarangelov06/DynamicBar/releases/latest) and open it on your phone. Android will ask you to allow installs from your browser or file manager.
2. Open DynamicBar, go to Setup and turn on **Island overlay** and **Notifications and music**.
3. If Android says access was denied or the switch is greyed out, that's because the app didn't come from the Play Store. Open App info (there's a button for it in the app), tap the menu in the top corner, choose **Allow restricted settings**, then go back and turn it on again.

After that the app updates itself. It checks GitHub for new releases and installs them in the background, or you can check by hand under App updates.

There's also a Quick Settings tile if you want to turn the island off for a bit without digging through the app.

## Gestures

- Tap the camera or the island to open it
- Swipe up to close it or dismiss a notification
- Swipe down on the camera to pull down the notification shade
- Swipe the song sideways to skip it: left for next, right for previous. This works on the small music pill too
- Long-press to jump to DynamicBar's settings

## Making it fit your phone

Every camera is a little different, so under **Fit to your camera** you can nudge the island left, right, up and down and change its width and height. On my Pixel 10a, -2 on the horizontal position lines it up perfectly. **Shape** has the corner curves and how tall the open island gets. Both pages have a "Keep preview on" switch so the island stays on screen while you fiddle with the sliders.

**Colors and style** has the island color (black blends into the camera, or pick your own), the accent color, Pixel-style or classic icons, and how bouncy the animations are.

If the pill bumps into your clock or status icons, bring the width down a bit. The app can't see where the status bar text is, so it can't dodge it by itself.

## Notifications showing up twice

Android shows its own pop-up for every notification, so out of the box you'd see each one twice. DynamicBar can turn Android's pop-ups off while it's running, but that needs a permission apps can't just ask for. You grant it once, either way works:

- With [Shizuku](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api), no computer needed. Start Shizuku with Wireless debugging, then tap **Set up with Shizuku** in DynamicBar.
- Over USB with adb:
  ```
  adb shell pm grant com.alek.dynamicbar android.permission.WRITE_SECURE_SETTINGS
  ```

Until then island notifications are off by default. You can turn them on anyway if you don't mind the doubles.

Android's pop-ups come back when you turn DynamicBar off in Accessibility settings. If you uninstall it while it's still running, run this to get them back:

```
adb shell settings put global heads_up_notifications_enabled 1
```

## Privacy

The Accessibility permission is only used to draw over the status bar and catch taps on the island. It doesn't read what's on your screen.

Notification and music info never leaves your phone. The only thing the app connects to is GitHub, to check for updates.

Music sync uses the microphone permission because that's how Android hands out access to the audio visualizer. It reads the loudness of what your phone is playing. It doesn't record anything and doesn't use the mic.

The Nearby devices permission is only for reading your headphones' battery level.

## Building it yourself

Kotlin and Jetpack Compose. You'll need JDK 17 and the Android SDK (platform 35).

```powershell
.\install.ps1                  # build a release APK, install it over USB and open it
.\install.ps1 -DebugBuild      # same thing with a debug build
.\release.ps1                  # signed APK in dist/ (needs keystore.properties)
```

The scripts look for the SDK in `local.properties` and the JDK in `JAVA_HOME` or `%USERPROFILE%\Android\jdk17`.

Most of the interesting code is in `app/src/main/java/com/alek/dynamicbar/`:

- `island/IslandController.kt` decides what the island shows and when
- `island/IslandLayout.kt` has the sizes and positions for every state
- `island/IslandUi.kt` is the Compose UI and animations
- `island/IslandOverlay.kt` handles the overlay windows and finds the camera
- `service/` has the accessibility service, notification listener, music, Bluetooth and battery code
- `update/AppUpdater.kt` is the self-updater

Google Sans is bundled under the SIL Open Font License (see `app/src/main/assets/licenses`).

---

<p align="center"><b>Alek Studios™</b></p>
