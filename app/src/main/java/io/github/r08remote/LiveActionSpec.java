package io.github.r08remote;

import java.util.Locale;
import java.util.Set;

/** Explicit allowlist for live-mode buttons. Never match partial text or permission prompts. */
final class LiveActionSpec {
    static final String TRANSLATE = "com.google.android.apps.translate";
    static final String BIXBY = "com.samsung.android.bixby.agent";

    enum Target {
        TRANSLATION(TRANSLATE, Set.of(TRANSLATE),
                Set.of("live translate", "실시간 번역", "라이브 번역")),
        BIXBY_VOICE(BIXBY, Set.of(BIXBY),
                Set.of("talk to bixby", "start voice conversation", "빅스비와 대화하기", "음성 대화 시작"));

        final String launchPackage;
        final Set<String> packages;
        final Set<String> labels;
        Target(String launchPackage, Set<String> packages, Set<String> labels) {
            this.launchPackage = launchPackage;
            this.packages = packages;
            this.labels = labels;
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
