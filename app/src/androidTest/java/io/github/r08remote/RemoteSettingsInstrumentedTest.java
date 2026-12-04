package io.github.r08remote;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class RemoteSettingsInstrumentedTest {
    @Test public void playPauseIsDefaultAndExplicitSelectionSurvivesReload() {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "gesture-test-" + UUID.randomUUID();
        Context isolated = new ContextWrapper(app) {
            @Override public SharedPreferences getSharedPreferences(String ignored, int mode) {
                return super.getSharedPreferences(name, mode);
            }
        };
        try {
            RemoteSettings settings = new RemoteSettings(isolated);
            assertEquals(RemoteSettings.MEDIA_PLAY_PAUSE, settings.gesture(RemoteSettings.Gesture.TAP));
            settings.setGesture(RemoteSettings.Gesture.TAP, RemoteSettings.ACTIVATE);
            RemoteSettings reloaded = new RemoteSettings(isolated);
            assertEquals(RemoteSettings.ACTIVATE, reloaded.gesture(RemoteSettings.Gesture.TAP));
            reloaded.applyScreenControls();
            assertEquals(RemoteSettings.MEDIA_PLAY_PAUSE, reloaded.gesture(RemoteSettings.Gesture.TAP));
        } finally {
            app.deleteSharedPreferences(name);
        }
    }
}
