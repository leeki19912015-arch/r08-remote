package io.github.r08remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class WakeRequestTest {
    @Test public void missingWindowExpiresAndNextRequestCanStart() {
        WakeRequest request = new WakeRequest();
        long first = request.begin(0);
        long deadline = WakeRequest.WINDOW_START_TIMEOUT_MS;

        assertEquals(first, request.current(deadline - 1));
        assertEquals(0, request.current(deadline));
        assertFalse(request.windowStarted(first, deadline));

        long second = request.begin(deadline);
        assertFalse(request.windowStarted(first, deadline + 1));
        assertEquals(second, request.current(deadline + 1));
    }

    @Test public void visibleWindowStillWaitsForAndroidAuthentication() {
        WakeRequest request = new WakeRequest();
        long id = request.begin(0);
        assertTrue(request.windowStarted(id, 1));

        long later = WakeRequest.WINDOW_START_TIMEOUT_MS + 1;
        assertEquals(id, request.current(later));
        assertFalse(request.complete(id, later, true, true));
        assertTrue(request.complete(id, later, true, false));
        assertFalse(request.complete(id, later, true, false));
    }

    @Test public void visibleWindowCannotExtendTheAuthenticationDeadline() {
        WakeRequest request = new WakeRequest();
        long id = request.begin(0);
        assertTrue(request.windowStarted(id, 1));
        assertTrue(request.windowStarted(id, WakeRequest.EXPIRES_AFTER_MS - 1));
        assertEquals(0, request.current(WakeRequest.EXPIRES_AFTER_MS));
    }
}
