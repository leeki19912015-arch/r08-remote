# R08 리모컨

[English](README.md) · [GitHub 릴리스](../../releases)

R08 스마트 링으로 안드로이드 휴대폰을 조작합니다. 반지 제스처로 앱을 열고, 화면을 드래그하거나 탭하고, 뒤로 가거나 ChatGPT 음성 대화를 실행할 수 있습니다.

## APK 다운로드

[한국어 APK](../../releases/download/v0.7.4/R08-Remote-v0.7.4-KO.apk) · [영어 APK](../../releases/download/v0.7.4/R08-Remote-v0.7.4-EN.apk)

**0.7.4**는 **Android 8.0 이상**에서 설치할 수 있습니다. 두 APK는 앱 ID가 같으므로 원하는 언어 하나만 설치하세요. 디버그 서명 APK이며 기존 앱 위에 설치하려면 서명 키가 같아야 합니다.

## 반지 연결

1. 휴대폰 블루투스 설정에서 R08 반지 한 개를 페어링하고 QRing을 종료합니다.
2. R08 리모컨을 열고 주변 기기 권한을 허용한 뒤 **반지 다시 연결**을 누릅니다. 반지가 미디어 키를 보내도록 자동 설정합니다.
3. **설정 → 접근성 → 설치된 앱 → R08 리모컨**을 켭니다. APK를 직접 설치한 뒤 스위치가 막히면 **설정 → 애플리케이션 → R08 리모컨 → ⋮ → 제한된 설정 허용**을 선택한 뒤 접근성으로 돌아갑니다. [Android 도움말](https://support.google.com/android/answer/12623953?hl=ko)
4. **진단**에서 반지를 탭하거나 밀어보면 마지막 제스처와 최근 기록이 표시됩니다. 진단 화면을 나가면 지정한 동작을 실행할 수 있습니다.

## 제스처 사용

- 기본으로 **세 번 탭**하면 설치된 앱 선택 창이 열립니다. 위아래로 밀어 이동하고, 한 번 탭하면 앱이 열리며, 두 번 탭하면 창이 닫힙니다.
- **제스처 → 화면 조작 빠른 설정**을 적용하면 위·아래로 밀기는 같은 방향 드래그, 한 번 탭은 화면 가운데 탭, 두 번 탭은 뒤로 가기로 지정됩니다. 각각 따로 변경할 수 있습니다.
- **다중 입력 간격**은 연속 입력을 한 제스처로 묶는 시간입니다. 기본값은 320ms이고 240ms 또는 420ms로 변경할 수 있습니다. 더 긴 제스처에 동작을 지정하면 다음 입력을 기다립니다.
- **GPT Live**를 쓰려면 공식 ChatGPT 안드로이드 앱에 로그인하고 해당 앱에 마이크 권한을 허용하세요. R08 홈의 **GPT Live**에서 실행할 수 있으며, 설치된 ChatGPT 버전에 따라 동작이 다를 수 있습니다.

## 문제 해결

- 진단에 입력이 없으면 QRing을 종료하고 반지를 다시 연결한 뒤 **도구 → 입력 장치 목록**을 확인하세요. 자동으로 감지되지 않으면 반지를 직접 선택할 수 있습니다.
- **도구 → 상세 로그 보기**에서 반지의 원시 키 이벤트와 연결 메시지를 확인할 수 있습니다. 로그는 메모리에 저장되며 직접 복사할 수 있습니다.
- 화면이 꺼졌을 때 키가 전달되는지는 Android와 반지 펌웨어에 따라 다릅니다. 잠긴 상태에서 세 번 탭한 입력이 전달되면 화면을 깨우고 정상적인 잠금 해제를 기다립니다.

## 권한

접근성 서비스는 선택한 반지의 키 입력과 지정된 화면 동작에 사용됩니다. 주변 기기 권한은 페어링된 반지를 설정하는 데 사용됩니다.

## 소스에서 빌드

JDK 17, Android SDK 35, Build Tools 34.0.0이 필요합니다.

```sh
./gradlew :app:assembleKoreanDebug :app:assembleEnglishDebug :app:lintKoreanDebug :app:lintEnglishDebug
```

APK는 `app/build/outputs/apk/{korean,english}/debug/`에 생성됩니다.

미디어 키 매핑과 BLE 프로토콜은 [R08 Access Bridge](https://github.com/Anezium/R08-Access-Bridge)를 참고했습니다. 원본 [저작권 고지](app/src/main/assets/licenses/R08-Access-Bridge-NOTICE.txt)와 [Apache 2.0 라이선스](app/src/main/assets/licenses/R08-Access-Bridge-Apache-2.0.txt)를 APK에 포함합니다.
