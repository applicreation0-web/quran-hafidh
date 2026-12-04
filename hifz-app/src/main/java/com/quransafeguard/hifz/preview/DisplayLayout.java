package com.quransafeguard.hifz.preview;

/** Window geometry in logical dp. Device family is deliberately resolved separately. */
final class DisplayLayout {
    static final int TABLET_SHORT_SIDE_DP = 600;
    static final int MIN_TOUCH_DP = 48;
    static final int SHORT_HEIGHT_DP = 460;
    private static final int DEDICATED_READING_HEIGHT_DP = 320;

    enum Width {
        COMPACT, MEDIUM, EXPANDED, LARGE
    }

    private DisplayLayout() {}

    static int dpFromPx(int pixels, float density) {
        return Math.round(pixels / density);
    }

    static Width widthClass(int widthDp) {
        if (widthDp < 600) return Width.COMPACT;
        if (widthDp < 840) return Width.MEDIUM;
        if (widthDp < 1200) return Width.EXPANDED;
        return Width.LARGE;
    }

    static boolean isShort(int heightDp) {
        return heightDp > 0 && heightDp < SHORT_HEIGHT_DP;
    }

    static boolean sideConsultation(int widthDp, int heightDp) {
        return widthClass(widthDp) != Width.COMPACT && heightDp >= 600
            || widthDp >= 720 && heightDp >= 320;
    }

    static boolean dedicatedConsultation(float heightDp) {
        return heightDp < DEDICATED_READING_HEIGHT_DP;
    }

    static int consultationHeight(int heightPx, float density, boolean shortWindow, boolean atlas) {
        if (shortWindow && dedicatedConsultation(heightPx / density))
            return Math.max(0, heightPx - Math.round(MIN_TOUCH_DP * density));
        int max = Math.round(heightPx * .65f);
        if (shortWindow) return max;
        int preferred = atlas
            ? Math.max(Math.round(150 * density), Math.min(Math.round(320 * density), Math.round(heightPx * .35f)))
            : Math.max(Math.round(220 * density), Math.round(heightPx * .42f));
        return Math.min(preferred, max);
    }

    static int progressionColumns(int widthDp, boolean boox, float fontScale) {
        if (boox && widthDp >= 600 && fontScale <= 1.5f) return 6;
        int cell = fontScale > 1.5f ? 130 : 102;
        int available = widthDp / cell;
        if (available >= 6) return 6;
        if (available >= 5) return 5;
        return available >= 3 ? 3 : 2;
    }
}
