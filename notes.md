## 한국어

재연결 중인 BLE 세션을 이전 타이머가 끊는 문제와 일부 스와이프가 중복 실행되는 문제를 수정했습니다. 페어링된 링의 재연결 대기와 대기 후 입력 복구를 개선했습니다.

**설치 전 확인:** v0.9.9부터 새 배포 서명을 사용합니다. 이전 공식 APK가 설치돼 있다면 건강 설정에서 필요한 센서 측정 기록을 먼저 내보내고 기존 앱을 삭제한 뒤 KO 또는 EN APK 하나를 설치하세요. 앱 삭제 시 걸음·수면 기록과 앱 설정도 지워지며 센서 JSON 백업으로 복원할 수 없습니다. Android 9 이상이 필요합니다.

## English

Improves BLE reconnection and touch recovery after idle. Fixes a stale timer that could interrupt a connection attempt and a late key release that could cause duplicate swipes.

**Installation:** v0.9.9 introduces a new signing certificate. Before uninstalling an earlier official build, export any sensor measurements you want to keep from Health settings. Uninstalling deletes step history, sleep history and app settings, which are outside the sensor JSON backup. Then install one language APK. Requires Android 9 or later.

Signing certificate SHA-256: `8a7a26a47ec168234bb974145091325261935e88fe71cb0045e8906346671c7f`
