# R08

[한국어](README.ko.md) · [GitHub Releases](../../releases)

Use an R08 smart ring to control an Android phone. Assign ring gestures to open apps, drag or tap the screen, go back, or launch ChatGPT Voice.

## Download

[Download the English or Korean APK from GitHub Releases](../../releases)

Install one language APK on **Android 9.0 or later**. **v0.9.11** returns to the release certificate used by v0.9.6–v0.9.8. Uninstall v0.9.9 or v0.9.10 before installing the new APK; v0.9.6–v0.9.8 can update in place. Before uninstalling, you can export sensor measurements as JSON in Health settings. That backup excludes step history, sleep history, and app settings.

## Connect the ring

1. Open R08 and tap **Pair and connect ring** on Home (also in Connection settings). Grant Nearby devices access, enable Bluetooth if prompted, keep the ring nearby and touch it or place it on its charger.
2. Confirm Android's pairing request if shown. The app searches for R08, saves the address after a successful bond and configures the ring to send media keys. QRing is not required for this flow; disconnect it if it is using the ring. If the ring is not found or pairing is cancelled, wake it and tap Pair and connect ring again. If BLE is connected but Android has not exposed the HID input, try the app's Bluetooth settings shortcut and check the input-device list. Firmware/phone compatibility still needs real-device testing.
3. Enable **R08** in **Settings → Accessibility → Installed apps**. If Android blocks the switch after a manual install, open **Settings → Apps → R08 → ⋮ → Allow restricted settings**, then return to Accessibility. [Android help](https://support.google.com/android/answer/12623953)
4. Open **Debug** and tap or swipe on the ring. The screen shows the last recognized gesture and recent history. Leave Debug to run the assigned actions.

## Use gestures

- Choose **Home → Appearance → Theme** to switch between Light and Dark.

- **Triple tap** opens the installed-app picker by default. Swipe up or down to move, tap once to open the selected app, and tap twice to close the picker.
- In **Gestures → Restore defaults**, swipe up and down become screen drags, single tap toggles media playback, and double tap goes back. You can assign each gesture separately.
- Configure ten gestures: swipe up/down, one to four taps, one tap + up/down, and two taps + up/down. Plain swipes no longer wait for a second or third swipe. A matching configured tap+swipe shortcut consumes the pending taps and swipe as one action. Unassigned shortcuts do not consume ordinary gestures.
- **Input timing**: 420/550/700 ms (default 550 ms). Tap+swipe gets an extra 150 ms, with a 75 ms tap-bounce filter. Plain swipes remain immediate. Previous 160/240/320 ms settings map to 550 ms.
- On upgrade, old double-swipe bindings migrate to one tap + swipe; triple-swipe bindings migrate to two taps + swipe in the same direction. Existing tap and single-swipe bindings, including the triple-tap app picker, are preserved. New shortcuts otherwise start unassigned.
- To use **GPT Live**, sign in to the official ChatGPT Android app and allow its microphone access. Tap **GPT Live** in R08 to test. Availability depends on the installed ChatGPT version.
- To use **Claude Live**, sign in to the official Claude Android app and allow microphone access, then enable the accessibility service. It opens Claude and taps the **Voice Mode** button automatically; if the button is not found, the app opens and asks you to tap it manually.

## Troubleshooting

- If Debug shows no input, close QRing, reconnect the ring, and check **Tools → Input devices**. Select the ring manually if auto-detection misses it.
- **Tools → Show detailed log** shows the ring’s raw key events and connection messages. The log is stored in memory and can be copied manually.
- If gestures stop after idle, check the Health connection status and Debug after waking the phone. **Waiting for ring wake** points to BLE recovery. If gestures only fail with the display off, check **Block default music controls** and look for MediaSession entries. Firmware can also affect which gestures the ring emits. Disconnect QRing after checking for ring firmware updates there.
- In **Health → BLE diagnostics**, `host input setup unconfirmed` means at least one input setup command lacked a successful response after retry. `host input setup acknowledged` records command responses. Check **Tools → Show detailed log** for actual key delivery.
- If BLE is ready and the ring has had no input for five minutes, turning the phone screen on can send a single touch-wake command. The app skips it during measurements or sync. Look for `host input wake after idle` in BLE diagnostics.
- Home → Connection settings → Block default music controls defaults to screen-off only. R08 requests media-button routing while the display is off and the selected ring is connected. Routing and device identification vary by phone. Other headset controls may be affected; turn the guard off if needed. Recognized mapped gestures wake the display and run after normal unlock. Check MediaSession and mapped-action entries in the detailed log.

## Permissions

Accessibility receives the selected ring’s key events and executes assigned navigation. Nearby devices access discovers, pairs and configures the ring (Android 11 and earlier require location permission for BLE scanning).

## Build from source

Use JDK 17, Android SDK 36 and Build Tools 34.0.0.

```sh
./gradlew :ring-health:testDebugUnitTest :ring-health:lintDebug :app:testKoreanDebugUnitTest :app:testEnglishDebugUnitTest :app:assembleKoreanDebug :app:assembleEnglishDebug :app:lintKoreanDebug :app:lintEnglishDebug
```

APK output is in `app/build/outputs/apk/{korean,english}/debug/`.

The media-key mapping and BLE protocol reference come from [R08 Access Bridge](https://github.com/Anezium/R08-Access-Bridge). Its [notice](app/src/main/assets/licenses/R08-Access-Bridge-NOTICE.txt) and [Apache 2.0 license](app/src/main/assets/licenses/R08-Access-Bridge-Apache-2.0.txt) are included in the APK.

## Health and BLE connection

Open Health for manual heart rate, SpO₂, skin temperature, HRV and stress, supported automatic measurement settings, sensor history charts, steps, sleep stages, history sync and sensor-sample JSON backups. Wellness only, not a medical device. History autosync is on by default (existing explicit Off is respected); records are stored locally and export uses Android's document picker. The upstream backup format includes sensor samples, not steps or sleep.

A single shared BLE backend restores input mode on connection and reconnects automatically. Block default music controls supports Off / Screen-off only / Always. Android 9+ required. Sensor and background behavior depend on the ring firmware and phone. Disconnect QRing before using R08.

After two minutes of direct BLE connection attempts, Android can wait in the background for the bonded ring to become available. The ring keeps its configured touch sleep timer.

Source: [R08 Access Bridge ring-health](https://github.com/Anezium/R08-Access-Bridge/tree/5bfb1af555707a85f5acf31f1e1e18c11ae2b5e7/ring-health) (Apache-2.0).

## AI and live translation shortcuts

Assign GPT Live, Claude Live, Google Live Translate or Bixby Voice. Install and set up the target apps, including microphone permission. Configure translation languages in Google Translate first. Direct Translate/Bixby modes depend on app and device versions. Screen contents are not stored or transmitted. Gemini Live and Default assistant shortcuts were removed after real-device failure; existing assignments become unassigned. Regular app launching remains available.

### v0.9.5 Health dashboard

Enable/disable all writes and verifies the available native auto settings sequentially, then configures app history sync and sleep import. HRV and stress have no confirmed native automatic history; opt-in scheduled readings use the existing manual commands after a periodic sync, no more often than the selected interval (30/60/120 minutes). A connected, worn ring is required; battery usage may increase, and failed attempts produce no sample. Scheduled readings default off and can be disabled independently. Ring-side passive step/sleep detection may continue. Scheduled samples have source SCHEDULED; older upstream apps may not accept these JSON backups. The dashboard updates existing views instead of rebuilding the Activity on each snapshot.

History sync now runs automatically after initial connection and at the selected interval; no manual sync button. The first import reads supported history even if a native automatic-measurement setting is off. Later periodic imports follow the selected native settings. An explicit disabled setting remains disabled. Measurement progress, result retrieval, database saving and history-sync status are shown separately. While a reading is saved the BLE control queue is held, and late valid responses from the active measurement are handled; invalid/zero results are not recorded. The upstream measurement deadlines have a 10-second grace period. Real-device measurement and storage behavior still require verification.

### Accessibility and connection

After enabling Accessibility and returning to the app, or pressing Close in the setup guide, R08 automatically requests connection recovery. It preserves a healthy BLE session and requests nearby-device permissions if missing. The ring must be powered and within range. Google Live Translate is the last built-in quick action and assignment choice.

### Activate selection

Activate selection clicks an accessibility- or input-focused control. With no suitable focus, the first tap focuses the first selectable item and the next tap activates it. Select previous/next item can optionally be assigned to swipes. Only the active window's accessibility information is used. Apps without accessible controls may have limited support.
