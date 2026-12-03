# R08 Remote

Use Gortex MCP when the checkout is indexed. Start with the repository outline, trace the task through the affected symbols, and check callers and affected tests before changing shared behavior. Review the diff with Gortex and build and lint both language variants.

- `RingService.onKeyEvent` routes HID input through `RingInput`. Some firmware sends DOWN without a matching UP. Keep diagnostic logging separate from mapped actions.
- `WakeMenuActivity` requests normal Android authentication before the picker opens. Preserve the locked/unlocked boundaries while editing input handling.
- `RemoteSettings` stores actions, gesture assignments and input device selection. Preserve saved settings and legacy migrations.
- Verify with `./gradlew :app:assembleKoreanDebug :app:assembleEnglishDebug :app:lintKoreanDebug :app:lintEnglishDebug`.
