package com.quransafeguard.hifz.preview;

/** Vertical exclusion zones for labels and the largest markers on each rail. */
final class TimelineSpacing {
    static final float MARKER_RADIUS_DP = 14f;
    static final float CLEARANCE_DP = 3f;
    private static final float MARKER_ZONE_DP = MARKER_RADIUS_DP + CLEARANCE_DP;

    final float title, global, goal, annual, caption, height;

    TimelineSpacing(float titleAscent, float titleDescent, float goalAscent,
            float goalDescent, float captionAscent, float captionDescent, boolean solo,
            boolean spacious, float heightDp) {
        title = Math.max(solo || spacious ? 22f : 15f, titleAscent);
        global = Math.max(solo ? 22f + heightDp * .23f : spacious ? 51f : 31f,
            title + titleDescent + MARKER_ZONE_DP);
        goal = global + Math.max(spacious ? 31f : 28f, MARKER_ZONE_DP + goalAscent);
        annual = Math.max(solo ? 22f + heightDp * .60f : spacious ? 96f : 58f,
            goal + goalDescent + MARKER_ZONE_DP);
        caption = Math.max(solo ? 22f + heightDp * .78f : spacious ? 127f : 81f,
            annual + MARKER_ZONE_DP + captionAscent);
        height = caption + captionDescent + CLEARANCE_DP;
    }
}
