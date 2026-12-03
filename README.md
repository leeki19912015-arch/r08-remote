# R08

[한국어](README.ko.md) · [GitHub Releases](../../releases)

Use an R08 smart ring to control an Android phone. Assign ring gestures to open apps, drag or tap the screen, go back, or launch ChatGPT Voice.

## Download

[English APK](../../releases/download/v0.7.8/R08-Remote-v0.7.8-EN.apk) · [Korean APK](../../releases/download/v0.7.8/R08-Remote-v0.7.8-KO.apk)

Version **0.7.8** requires **Android 8.0 or later**. The two APKs use the same app ID, so install one language. These APKs are debug-signed. Updating an installed build requires the same signing key.

## Connect the ring

1. Pair one R08 in Android Bluetooth settings and close QRing.
2. Open R08, grant Nearby devices access if prompted, and tap **Reconnect ring**. The app configures the ring to send media keys.
3. Enable **R08** in **Settings → Accessibility → Installed apps**. If Android blocks the switch after a manual install, open **Settings → Apps → R08 → ⋮ → Allow restricted settings**, then return to Accessibility. [Android help](https://support.google.com/android/answer/12623953)
4. Open **Debug** and tap or swipe on the ring. The screen shows the last recognized gesture and recent history. Leave Debug to run the assigned actions.

## Use gestures

- Choose **Home → Appearance → Theme** to switch between Light and Dark.

- **Triple tap** opens the installed-app picker by default. Swipe up or down to move, tap once to open the selected app, and tap twice to close the picker.
- In **Gestures → Set up screen controls**, swipe up and down become screen drags, single tap taps the center, and double tap goes back. You can assign each gesture separately.
- **Multi-gesture timing** sets the gap allowed between consecutive inputs. The default is 320 ms, with 160 ms, 240 ms, 420 ms, 550 ms and 700 ms options. Longer intervals can delay single or double gestures while waiting for another assigned input. The recognizer waits for more input when a longer gesture is assigned.
- To use **GPT Live**, sign in to the official ChatGPT Android app and allow its microphone access. Tap **GPT Live** in R08 to test. Availability depends on the installed ChatGPT version.

## Troubleshooting

- If Debug shows no input, close QRing, reconnect the ring, and check **Tools → Input devices**. Select the ring manually if auto-detection misses it.
- **Tools → Show detailed log** shows the ring’s raw key events and connection messages. The log is stored in memory and can be copied manually.
- Home → Connection settings → Screen-off input guard is on by default. R08 requests media-button routing while the display is off and the selected ring is connected. Routing and device identification vary by phone. Other headset controls may be affected; turn the guard off if needed. Recognized mapped gestures wake the display and run after normal unlock. Check MediaSession and mapped-action entries in the detailed log.

## Permissions

Accessibility receives the selected ring’s key events and executes assigned navigation. Nearby devices access configures the paired ring.

## Build from source

Use JDK 17, Android SDK 35 and Build Tools 34.0.0.

```sh
./gradlew :app:assembleKoreanDebug :app:assembleEnglishDebug :app:lintKoreanDebug :app:lintEnglishDebug
```

APK output is in `app/build/outputs/apk/{korean,english}/debug/`.

The media-key mapping and BLE protocol reference come from [R08 Access Bridge](https://github.com/Anezium/R08-Access-Bridge). Its [notice](app/src/main/assets/licenses/R08-Access-Bridge-NOTICE.txt) and [Apache 2.0 license](app/src/main/assets/licenses/R08-Access-Bridge-Apache-2.0.txt) are included in the APK.
