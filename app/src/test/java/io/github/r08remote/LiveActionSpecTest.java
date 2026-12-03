package io.github.r08remote;

import org.junit.Test;
import static org.junit.Assert.*;

public final class LiveActionSpecTest {
    @Test public void translatedLabelsMatchExactly() {
        assertTrue(LiveActionSpec.Target.TRANSLATION.matchesLabel("Live translate"));
        assertTrue(LiveActionSpec.Target.TRANSLATION.matchesLabel("실시간 번역"));
        assertTrue(LiveActionSpec.Target.BIXBY_VOICE.matchesLabel("빅스비와 대화하기"));
    }

    @Test public void doesNotMatchUnrelatedOrPermissionLabels() {
        assertFalse(LiveActionSpec.Target.TRANSLATION.matchesLabel("Allow"));
        assertFalse(LiveActionSpec.Target.TRANSLATION.matchesLabel("Stop live translate"));
        assertFalse(LiveActionSpec.Target.BIXBY_VOICE.matchesLabel("OK"));
        assertFalse(LiveActionSpec.Target.TRANSLATION.matchesLabel(null));
    }

    @Test public void onlyExpectedPackagesMayBeInspected() {
        assertFalse(LiveActionSpec.Target.BIXBY_VOICE.acceptsPackage(null));
        assertFalse(LiveActionSpec.Target.TRANSLATION.acceptsPackage("com.google.android.googlequicksearchbox"));
        assertFalse(LiveActionSpec.Target.BIXBY_VOICE.acceptsPackage("com.android.permissioncontroller"));
    }
}
