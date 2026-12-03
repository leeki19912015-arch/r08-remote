package io.github.r08remote;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class FocusNavigatorTest {
    @Test public void firstSelectionRespectsDirection() {
        assertEquals(0, FocusNavigator.nextIndex(4, -1, true));
        assertEquals(3, FocusNavigator.nextIndex(4, -1, false));
        assertEquals(-1, FocusNavigator.nextIndex(0, -1, true));
    }
    @Test public void nextAndPreviousWrapWithinVisibleControls() {
        assertEquals(2, FocusNavigator.nextIndex(4, 1, true));
        assertEquals(0, FocusNavigator.nextIndex(4, 1, false));
        assertEquals(0, FocusNavigator.nextIndex(4, 3, true));
        assertEquals(3, FocusNavigator.nextIndex(4, 0, false));
        assertEquals(0, FocusNavigator.nextIndex(1, 0, true));
    }
}
