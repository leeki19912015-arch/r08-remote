package io.github.r08remote;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class RingInputInstrumentedTest {
    @Test public void canceledUpClearsTapEvenAfterDuplicateWindow() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            RingInput input = new RingInput(new Handler(Looper.getMainLooper()), gesture -> {},
                    gesture -> gesture == RemoteSettings.Gesture.TAP || gesture == RemoteSettings.Gesture.DOUBLE,
                    () -> 420);
            long down = SystemClock.uptimeMillis();
            int key = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            try {
                input.accept(new KeyEvent(down, down, KeyEvent.ACTION_DOWN, key, 0), down);
                assertTrue(input.hasPendingInput());

                input.accept(new KeyEvent(down - 20, down + 90, KeyEvent.ACTION_UP, key,
                        0, 0, 0, 0, KeyEvent.FLAG_CANCELED), down + 90);
                assertTrue(input.hasPendingInput());

                input.accept(new KeyEvent(down, down + 100, KeyEvent.ACTION_UP, key,
                        0, 0, 0, 0, KeyEvent.FLAG_CANCELED), down + 100);
                assertFalse(input.hasPendingInput());
            } finally {
                input.reset();
            }
        });
    }
}
