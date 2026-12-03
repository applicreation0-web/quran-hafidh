package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.app.AlertDialog;

import java.time.LocalDate;

/** Dated active slots and optional passive reading. */
final class RevisionSelector {
    private RevisionSelector() {}

    interface Choice {
        void openActiveRevision(ActiveReviewSlots.Slot slot);
        void openPassiveRevision();
    }

    static void show(Activity activity, HifzPrefs prefs, GeometryRepository geometry,
                      HifzSpeedStore speedStore, boolean includePassive, Choice choice) {
        LocalDate today = HifzClock.today();
        ActiveReviewSlots store = prefs.activeReviewSlots();
        ActiveReviewSlots.Slot[] slots = java.util.Arrays.stream(ActiveReviewSlots.Slot.values())
            .filter(slot->store.scheduled(today,slot)).toArray(ActiveReviewSlots.Slot[]::new);
        String[] items = new String[slots.length + (includePassive ? 1 : 0)];
        int proposedMinutes = geometry == null ? ActiveReviewSlots.LEGACY_MINUTES
            : MaintenanceCoveragePolicy.minutes(
                prefs.acquiredLineCountV6(), geometry.lineCount(), speedStore.maintenanceSecondsPerLine());
        String maintenanceCue = geometry == null ? activity.getString(R.string.review_variable_duration)
            : activity.getString(R.string.review_duration_minutes, proposedMinutes);
        for (int i = 0; i < slots.length; i++) {
            ActiveReviewSlots.Slot slot = slots[i];
            boolean done = store.receipt(today, slot) != null;
            int minutes=store.targetMinutes(today, slot, geometry == null ? ActiveReviewSlots.LEGACY_MINUTES : prefs.activeReviewMinutes(geometry));
            String slotTitle = activity.getString(slot == ActiveReviewSlots.Slot.MORNING
                ? R.string.recall_review_am : R.string.recall_review_pm);
            String duration = activity.getString(R.string.today_review_minutes, minutes,
                ActiveReviewDurationPolicy.fragilityMinutes(minutes));
            items[i] = slotTitle + " · " + duration + " · "
                + activity.getString(done ? R.string.calendar_done : R.string.calendar_due);
        }
        if (includePassive) {
            boolean done = today.toString().equals(prefs.lastMurajaahDate());
            items[slots.length] = activity.getString(R.string.calendar_title_passive) + " · " + maintenanceCue
                + " · " + activity.getString(done ? R.string.calendar_done : R.string.today_optional);
        }
        new AlertDialog.Builder(activity)
            .setTitle(R.string.settings_review)
            .setItems(items, (dialog, which) -> {
                if (which < slots.length) choice.openActiveRevision(slots[which]);
                else choice.openPassiveRevision();
            })
            .show();
    }
}
