package io.github.r08remote;

import java.util.Locale;
import java.util.Set;

/** Explicit allowlist for live-mode buttons. Never match partial text or permission prompts. */
final class LiveActionSpec {
    static final String TRANSLATE = "com.google.android.apps.translate";
    static final String BIXBY = "com.samsung.android.bixby.agent";
    static final String CLAUDE = "com.anthropic.claude";

    enum Target {
        TRANSLATION(TRANSLATE, Set.of(TRANSLATE),
                Set.of("live translate", "실시간 번역", "라이브 번역"), false, 5_000L),
        BIXBY_VOICE(BIXBY, Set.of(BIXBY),
                Set.of("talk to bixby", "start voice conversation", "빅스비와 대화하기", "음성 대화 시작"),
                false, 5_000L),
        // Claude exposes Voice Mode as a text/icon control rather than an exported intent.
        CLAUDE_LIVE(CLAUDE, Set.of(CLAUDE),
                Set.of("voice mode", "talk", "voice chat",
                        "음성 모드", "음성 대화", "음성 대화 시작", "말하기"),
                true, 6_000L);

        final String launchPackage;
        final Set<String> packages;
        final Set<String> labels;
        final boolean acceptsTextControls;
        final long timeoutMs;
        Target(String launchPackage, Set<String> packages, Set<String> labels,
                boolean acceptsTextControls, long timeoutMs) {
            this.launchPackage = launchPackage;
            this.packages = packages;
            this.labels = labels;
            this.acceptsTextControls = acceptsTextControls;
            this.timeoutMs = timeoutMs;
        }

        boolean acceptsPackage(CharSequence name) {
            return name != null && packages.contains(name.toString());
        }

        boolean matchesLabel(CharSequence value) {
            return value != null && labels.contains(value.toString().trim().toLowerCase(Locale.ROOT));
        }
    }

    private LiveActionSpec() {}
}
