package io.github.r08remote;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * User-requested navigation of accessible controls in the active window.
 * Inspired by R08 Access Bridge's AccessibilityNavigator (Apache-2.0).
 * Unlike the original, never inject a blind center-screen tap.
 */
final class FocusNavigator {
    enum Result { CLICKED, FOCUSED, NONE }
    private static final int MAX_NODES = 300;
    private static final int MAX_DEPTH = 32;
    private final AccessibilityService service;

    FocusNavigator(AccessibilityService service) {
        this.service = service;
    }

    Result activate() {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return Result.NONE;
        try {
            AccessibilityNodeInfo selected = focusedControl(root);
            if (selected != null) {
                try {
                    return selected.refresh() && actionable(selected, root.getWindowId())
                            && selected.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            ? Result.CLICKED : Result.NONE;
                } finally {
                    selected.recycle();
                }
            }
            // No established selection: highlight the first available control,
            // rather than blindly clicking it or the middle of the screen.
            return moveWithin(root, true) ? Result.FOCUSED : Result.NONE;
        } catch (RuntimeException ex) {
            return Result.NONE;
        } finally {
            root.recycle();
        }
    }

    boolean move(boolean forward) {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return false;
        try {
            return moveWithin(root, forward);
        } catch (RuntimeException ex) {
            return false;
        } finally {
            root.recycle();
        }
    }

    private boolean moveWithin(AccessibilityNodeInfo root, boolean forward) {
        List<Candidate> candidates = new ArrayList<>();
        AccessibilityNodeInfo current = null;
        try {
            collect(root, root.getWindowId(), 0, new int[]{MAX_NODES}, candidates);
            if (candidates.isEmpty()) return false;
            candidates.sort(Comparator.comparingInt((Candidate c) -> c.bounds.top)
                    .thenComparingInt(c -> c.bounds.left));
            current = focusedControl(root);
            int index = -1;
            if (current != null) {
                for (int i = 0; i < candidates.size(); i++) {
                    if (candidates.get(i).node.equals(current)) { index = i; break; }
                }
            }
            int target = nextIndex(candidates.size(), index, forward);
            AccessibilityNodeInfo node = candidates.get(target).node;
            if (!node.refresh() || !actionable(node, root.getWindowId())) return false;
            return node.isAccessibilityFocused()
                    || node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
                    || node.isFocused()
                    || node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        } finally {
            if (current != null) current.recycle();
            for (Candidate candidate : candidates) candidate.node.recycle();
        }
    }

    static int nextIndex(int size, int current, boolean forward) {
        if (size <= 0) return -1;
        if (current < 0 || current >= size) return forward ? 0 : size - 1;
        return (current + (forward ? 1 : size - 1)) % size;
    }

    private static AccessibilityNodeInfo focusedControl(AccessibilityNodeInfo root) {
        // Accessibility focus is the selection created by next/previous.
        AccessibilityNodeInfo focus = root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
        AccessibilityNodeInfo clickable = clickableAncestor(focus, root.getWindowId());
        if (clickable != null) return clickable;
        focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        return clickableAncestor(focus, root.getWindowId());
    }

    // Takes ownership of the supplied node and returns an owned clickable node.
    private static AccessibilityNodeInfo clickableAncestor(AccessibilityNodeInfo node, int window) {
        int depth = 0;
        try {
            while (node != null && depth++ < MAX_DEPTH) {
                if (node.getWindowId() != window || !node.isVisibleToUser() || !node.isEnabled()) return null;
                if (actionable(node, window)) {
                    AccessibilityNodeInfo result = node;
                    node = null;
                    return result;
                }
                AccessibilityNodeInfo parent = node.getParent();
                node.recycle();
                node = parent;
            }
            return null;
        } finally {
            if (node != null) node.recycle();
        }
    }

    private static boolean actionable(AccessibilityNodeInfo node, int window) {
        if (node == null || node.getWindowId() != window || !node.isVisibleToUser() || !node.isEnabled()) return false;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (bounds.isEmpty()) return false;
        if (node.isClickable()) return true;
        for (AccessibilityNodeInfo.AccessibilityAction action : node.getActionList()) {
            if (action.getId() == AccessibilityNodeInfo.ACTION_CLICK) return true;
        }
        return false;
    }

    private static void collect(AccessibilityNodeInfo node, int window, int depth, int[] budget,
                                List<Candidate> out) {
        if (node == null || depth > MAX_DEPTH || budget[0]-- <= 0) return;
        if (node.getWindowId() != window || !node.isVisibleToUser()) return;
        if (depth != 0 && actionable(node, window)) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            out.add(new Candidate(AccessibilityNodeInfo.obtain(node), bounds));
        }
        for (int i = 0; i < node.getChildCount() && budget[0] > 0; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try {
                collect(child, window, depth + 1, budget, out);
            } finally {
                child.recycle();
            }
        }
    }

    private static final class Candidate {
        final AccessibilityNodeInfo node;
        final Rect bounds;
        Candidate(AccessibilityNodeInfo node, Rect bounds) {
            this.node = node;
            this.bounds = bounds;
        }
    }
}
