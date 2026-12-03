# R08

[한국어](README.ko.md) · [GitHub Releases](../../releases)

Use an R08 smart ring to control an Android phone. Assign ring gestures to open apps, drag or tap the screen, go back, or launch ChatGPT Voice.

## Download

[English APK](../../releases/download/v0.9.2/R08-Remote-v0.9.2-EN.apk) · [Korean APK](../../releases/download/v0.9.2/R08-Remote-v0.9.2-KO.apk)

Version **0.9.2** requires **Android 9.0 or later**. The two APKs use the same app ID, so install one language. These APKs are debug-signed. Updating an installed build requires the same signing key.

## Connect the ring

1. Pair one R08 in Android Bluetooth settings and close QRing.
2. Open R08, grant Nearby devices access if prompted, and tap **Reconnect ring**. The app configures the ring to send media keys.
3. Enable **R08** in **Settings → Accessibility → Installed apps**. If Android blocks the switch after a manual install, open **Settings → Apps → R08 → ⋮ → Allow restricted settings**, then return to Accessibility. [Android help](https://support.google.com/android/answer/12623953)
4. Open **Debug** and tap or swipe on the ring. The screen shows the last recognized gesture and recent history. Leave Debug to run the assigned actions.

## Use gestures

- Choose **Home → Appearance → Theme** to switch between Light and Dark.

- **Triple tap** opens the installed-app picker by default. Swipe up or down to move, tap once to open the selected app, and tap twice to close the picker.
- In **Gestures → Restore defaults**, swipe up and down become screen drags, single tap taps the center, and double tap goes back. You can assign each gesture separately.
- Configure ten gestures: swipe up/down, one to four taps, one tap + up/down, and two taps + up/down. Plain swipes no longer wait for a second or third swipe. A matching configured tap+swipe shortcut consumes the pending taps and swipe as one action. Unassigned shortcuts do not consume ordinary gestures.
- **Input timing**: 420/550/700 ms (default 550 ms). Tap+swipe gets an extra 150 ms, with a 75 ms tap-bounce filter. Plain swipes remain immediate. Previous 160/240/320 ms settings map to 550 ms.
- On upgrade, old double-swipe bindings migrate to one tap + swipe; triple-swipe bindings migrate to two taps + swipe in the same direction. Existing tap and single-swipe bindings, including the triple-tap app picker, are preserved. New shortcuts otherwise start unassigned.
- To use **GPT Live**, sign in to the official ChatGPT Android app and allow its microphone access. Tap **GPT Live** in R08 to test. Availability depends on the installed ChatGPT version.

## Troubleshooting

- If Debug shows no input, close QRing, reconnect the ring, and check **Tools → Input devices**. Select the ring manually if auto-detection misses it.
- **Tools → Show detailed log** shows the ring’s raw key events and connection messages. The log is stored in memory and can be copied manually.
- Home → Connection settings → Ring-only controls defaults to screen-off only. R08 requests media-button routing while the display is off and the selected ring is connected. Routing and device identification vary by phone. Other headset controls may be affected; turn the guard off if needed. Recognized mapped gestures wake the display and run after normal unlock. Check MediaSession and mapped-action entries in the detailed log.

## Permissions

Accessibility receives the selected ring’s key events and executes assigned navigation. Nearby devices access configures the paired ring.

## Build from source

Use JDK 17, Android SDK 36 and Build Tools 34.0.0.

```sh
./gradlew :ring-health:testDebugUnitTest :ring-health:lintDebug :app:testKoreanDebugUnitTest :app:testEnglishDebugUnitTest :app:assembleKoreanDebug :app:assembleEnglishDebug :app:lintKoreanDebug :app:lintEnglishDebug
```

APK output is in `app/build/outputs/apk/{korean,english}/debug/`.

The media-key mapping and BLE protocol reference come from [R08 Access Bridge](https://github.com/Anezium/R08-Access-Bridge). Its [notice](app/src/main/assets/licenses/R08-Access-Bridge-NOTICE.txt) and [Apache 2.0 license](app/src/main/assets/licenses/R08-Access-Bridge-Apache-2.0.txt) are included in the APK.

## Health and BLE connection

Open Health for manual heart rate, SpO₂, skin temperature, HRV and stress, supported automatic measurement settings, sensor history charts, steps, sleep stages, history sync and sensor-sample JSON backups. Wellness only, not a medical device. Autosync is opt-in; records are stored locally and export uses Android's document picker. The upstream backup format includes sensor samples, not steps or sleep.

A single shared BLE backend restores input mode on connection and reconnects automatically. Ring-only controls supports Off / Screen-off only / Always. Android 9+ required. Sensor and background behavior depend on the ring firmware and phone. Disconnect QRing before using R08.

Source: [R08 Access Bridge ring-health](https://github.com/Anezium/R08-Access-Bridge/tree/5bfb1af555707a85f5acf31f1e1e18c11ae2b5e7/ring-health) (Apache-2.0).

## AI and live translation shortcuts

Assign GPT Live, Gemini Live, Google Live Translate, Bixby Voice or Default assistant in Gestures or Actions. Install and set up the target app, including its microphone permission. Configure translation languages and mode inside Google Translate first. Gemini and Translate do not have a confirmed public third-party Live intent; R08 opens the app and checks for the exact Live button via Accessibility for a bounded time. It stops if the phone locks, the target is left, or no unambiguous button is found. Bixby first requests an accessible voice intent; otherwise it opens Bixby Home. Actual voice mode depends on app and OS versions. Recheck Accessibility after upgrading. Screen contents are not stored or transmitted. The default assistant follows Android's current settings.

### v0.9.2 Health dashboard

Enable/disable all writes and verifies the available native auto settings sequentially, then configures app history sync and sleep import. HRV and stress have no confirmed native automatic history; opt-in scheduled readings use the existing manual commands after a periodic sync, no more often than the selected interval (30/60/120 minutes). A connected, worn ring is required; battery usage may increase, and failed attempts produce no sample. Scheduled readings default off and can be disabled independently. Ring-side passive step/sleep detection may continue. Scheduled samples have source SCHEDULED; older upstream apps may not accept these JSON backups. The dashboard updates existing views instead of rebuilding the Activity on each snapshot.
