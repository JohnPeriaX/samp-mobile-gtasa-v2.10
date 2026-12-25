package com.sampmobile.game;

import org.junit.Test;
import static org.junit.Assert.*;

public class RefreshRatePolicyTest {
    private float choose(int fps, float start, float... modes) {
        for (float mode : modes) if (RefreshRatePolicy.prefer(mode, start, fps)) start = mode;
        return start;
    }

    @Test public void unlimitedChoosesPeak() {
        assertEquals(144f, choose(0, 60f, 90f, 144f, 120f), 0f);
    }
    @Test public void explicitCapPrefersEvenCadenceAndStableOrdering() {
        assertEquals(90f, choose(45, 60f, 120f, 90f, 144f), 0f);
        assertEquals(90f, choose(45, 144f, 90f, 120f, 60f), 0f);
        assertEquals(60f, choose(60, 60f, 120f, 90f), 0f);
    }
    @Test public void unsupportedCapUsesFastestAvailableAndClampsVote() {
        assertEquals(90f, choose(144, 60f, 90f, 60f), 0f);
        assertEquals(90f, RefreshRatePolicy.surfaceTarget(90f, 144), 0f);
        assertEquals(45f, RefreshRatePolicy.surfaceTarget(90f, 45), 0f);
    }
}
