package com.sampmobile.game;

/** Pure refresh mode selection, independent of Android and enumeration order. */
final class RefreshRatePolicy {
    private RefreshRatePolicy() {}

    private static boolean capped(int fps) {
        return fps > 0 && fps <= 240;
    }

    private static int rank(float hz, int fps) {
        if (hz < fps - 0.5f) return 0;
        float multiple = Math.max(1f, Math.round(hz / fps));
        return Math.abs(hz - fps * multiple) <= 0.5f ? 2 : 1;
    }

    static boolean prefer(float candidateHz, float bestHz, int fps) {
        if (!Float.isFinite(candidateHz) || candidateHz <= 0f) return false;
        if (!Float.isFinite(bestHz) || bestHz <= 0f) return true;
        if (!capped(fps)) return candidateHz > bestHz;
        int candidateRank = rank(candidateHz, fps);
        int bestRank = rank(bestHz, fps);
        if (candidateRank != bestRank) return candidateRank > bestRank;
        // If all modes are slower, choose the fastest supported mode.
        // Otherwise choose the lowest compatible refresh to avoid needless heat.
        return candidateRank == 0 ? candidateHz > bestHz : candidateHz < bestHz;
    }

    static float surfaceTarget(float selectedHz, int fps) {
        return capped(fps) ? Math.min(fps, selectedHz) : selectedHz;
    }
}
