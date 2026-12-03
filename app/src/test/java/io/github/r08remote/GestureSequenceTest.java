package io.github.r08remote;

import org.junit.Test;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import io.github.r08remote.RemoteSettings.Gesture;

import static io.github.r08remote.RemoteSettings.Gesture.*;
import static org.junit.Assert.*;

public final class GestureSequenceTest {
    private static final int WINDOW = 320;

    private static final class Fixture {
        final List<Gesture> emitted = new ArrayList<>();
        final GestureSequence recognizer;
        Fixture(Gesture... enabled) {
            EnumSet<Gesture> selected = EnumSet.noneOf(Gesture.class);
            for (Gesture gesture : enabled) selected.add(gesture);
            recognizer = new GestureSequence(selected::contains,
                    gesture -> { if (selected.contains(gesture)) emitted.add(gesture); });
        }
        void input(Gesture gesture, long time) { recognizer.accept(gesture, time, WINDOW); }
    }

    @Test public void ordinarySwipesAreImmediateEvenWithAllShortcuts() {
        Fixture f = new Fixture(Gesture.values());
        f.input(UP, 0);
        f.input(UP, 90);
        f.input(DOWN, 150);
        assertEquals(List.of(UP, UP, DOWN), f.emitted);
        assertFalse(f.recognizer.hasPending());
    }

    @Test public void longestTapSequenceFiresOnFourthTap() {
        Fixture f = new Fixture(TAP, DOUBLE, TRIPLE, QUADRUPLE);
        f.input(TAP, 0);
        f.input(TAP, 110);
        f.input(TAP, 220);
        assertTrue(f.emitted.isEmpty());
        f.input(TAP, 330);
        assertEquals(List.of(QUADRUPLE), f.emitted);
        assertFalse(f.recognizer.hasPending());
    }

    @Test public void tapCountsResolveOnTimeoutOrLongestConfiguredCount() {
        for (int count = 1; count <= 3; count++) {
            Fixture f = new Fixture(TAP, DOUBLE, TRIPLE, QUADRUPLE);
            for (int i = 0; i < count; i++) f.input(TAP, 100L * i);
            assertTrue(f.emitted.isEmpty());
            assertEquals(100L * (count - 1) + WINDOW, f.recognizer.deadline());
            f.recognizer.flush();
            assertEquals(List.of(new Gesture[]{TAP, DOUBLE, TRIPLE}[count - 1]), f.emitted);
        }
        Fixture f = new Fixture(TAP, DOUBLE);
        f.input(TAP, 0);
        f.input(TAP, 100);
        assertEquals(List.of(DOUBLE), f.emitted);
    }

    @Test public void allFourCombosConsumeBothInputs() {
        for (Gesture direction : List.of(UP, DOWN)) {
            for (int taps = 1; taps <= 2; taps++) {
                Gesture combo = taps == 1 ? (direction == UP ? TAP_UP : TAP_DOWN)
                        : (direction == UP ? DOUBLE_TAP_UP : DOUBLE_TAP_DOWN);
                Fixture f = new Fixture(TAP, DOUBLE, direction, combo);
                for (int i = 0; i < taps; i++) f.input(TAP, i * 100L);
                f.input(direction, taps * 100L);
                f.recognizer.flush();
                assertEquals(List.of(combo), f.emitted);
            }
        }
    }

    @Test public void secondTapCanBePrefixEvenIfDoubleTapIsNotAssigned() {
        Fixture f = new Fixture(TAP, UP, DOUBLE_TAP_UP);
        f.input(TAP, 0);
        f.input(TAP, 120);
        assertTrue(f.emitted.isEmpty());
        f.input(UP, 230);
        assertEquals(List.of(DOUBLE_TAP_UP), f.emitted);
    }

    @Test public void unassignedComboFallsBackToOrdinaryInputs() {
        Fixture f = new Fixture(TAP, DOWN, TAP_UP);
        f.input(TAP, 0);
        f.input(DOWN, 100);
        assertEquals(List.of(TAP, DOWN), f.emitted);
    }

    @Test public void expiredTapCannotBecomeCombo() {
        Fixture f = new Fixture(TAP, UP, TAP_UP);
        f.input(TAP, 0);
        f.input(UP, Math.max(500, WINDOW + GestureSequence.COMBO_EXTRA_MS));
        assertEquals(List.of(TAP, UP), f.emitted);
    }

    @Test public void noLongerBindingMeansSingleTapIsImmediate() {
        Fixture f = new Fixture(TAP, UP);
        f.input(TAP, 0);
        assertEquals(List.of(TAP), f.emitted);
        assertFalse(f.recognizer.hasPending());
    }

    @Test public void slowerTapSwipeGetsSeparateWindow() {
        Fixture f = new Fixture(TAP, UP, TAP_UP);
        f.input(TAP, 0);
        f.input(UP, 450);
        assertEquals(List.of(TAP_UP), f.emitted);
    }

    @Test public void bounceDoesNotTurnSingleIntoDouble() {
        Fixture f = new Fixture(TAP, DOUBLE);
        f.input(TAP, 0);
        f.input(TAP, 45);
        f.recognizer.flush();
        assertEquals(List.of(TAP), f.emitted);
    }

    @Test public void slowDoubleTapSwipeKeepsPrefix() {
        Fixture f = new Fixture(TAP, DOUBLE, DOWN, DOUBLE_TAP_DOWN);
        f.recognizer.accept(TAP, 0, 550);
        f.recognizer.accept(TAP, 480, 550);
        f.recognizer.accept(DOWN, 1100, 550);
        assertEquals(List.of(DOUBLE_TAP_DOWN), f.emitted);
    }

    @Test public void resetDropsPendingInputsWithoutExecution() {
        Fixture f = new Fixture(TAP, TAP_UP, UP);
        f.input(TAP, 0);
        f.recognizer.reset();
        f.input(UP, 100);
        assertEquals(List.of(UP), f.emitted);
    }
}
