package io.github.r08remote;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertEquals;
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
    @Test public void lateReleaseCannotTurnDuplicateSwipeIntoSecondAction() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            java.util.List<RemoteSettings.Gesture> actions = new java.util.ArrayList<>();
            RingInput input = new RingInput(new Handler(Looper.getMainLooper()), actions::add,
                    gesture -> true, () -> 420);
            int key = KeyEvent.KEYCODE_MEDIA_NEXT;
            input.accept(new KeyEvent(100, 100, KeyEvent.ACTION_DOWN, key, 0), 100);
            input.accept(new KeyEvent(80, 105, KeyEvent.ACTION_UP, key, 0), 105);
            input.accept(new KeyEvent(100, 110, KeyEvent.ACTION_DOWN, key, 0), 110);
            assertEquals(1, actions.size());
            input.accept(new KeyEvent(100, 112, KeyEvent.ACTION_UP, key, 0), 112);
            input.accept(new KeyEvent(115, 115, KeyEvent.ACTION_DOWN, key, 0), 115);
            assertEquals(2, actions.size());
        });
    }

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
