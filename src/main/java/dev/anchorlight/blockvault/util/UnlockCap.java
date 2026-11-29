package dev.anchorlight.blockvault.util;

import dev.anchorlight.blockvault.BlockVault;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.Locale;

/**
 * The weekly limit on first unlocks per player, as it stands right now.
 *
 * <p>Each player may unlock (be first to submit) at most {@code limit} blocks per
 * week on floors {@code fromFloor} and up. The week rolls over at the configured
 * day and hour in the plugin timezone (default Friday 8am Sydney, the same time
 * floors drop). Donating to blocks someone has already unlocked is never limited.
 *
 * @param limit         most unlocks per player per week
 * @param fromFloor     lowest floor (chapter) the cap applies to
 * @param windowSeconds seconds since this week's window began; the database
 *                      counts unlocks newer than NOW() minus this, so it doesn't
 *                      depend on the MySQL session timezone
 * @param resetsAt      when the next window begins, for player messages
 */
public record UnlockCap(int limit, int fromFloor, long windowSeconds, ZonedDateTime resetsAt) {

    /** The cap in force now, or null if it is turned off. Re-reads config each call. */
    public static UnlockCap current(BlockVault plugin) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("unlock-cap.enabled", true)) return null;
        int limit = cfg.getInt("unlock-cap.per-week", 20);
        if (limit <= 0) return null;
        int fromFloor = Math.max(1, cfg.getInt("unlock-cap.from-floor", 2));

        DayOfWeek day;
        String raw = cfg.getString("unlock-cap.day", "FRIDAY");
        try {
            day = DayOfWeek.valueOf(raw.trim().toUpperCase(Locale.ENGLISH));
        } catch (Exception e) {
            day = DayOfWeek.FRIDAY;
        }
        int hour = cfg.getInt("unlock-cap.hour", 8);
        if (hour < 0 || hour > 23) hour = 8;

        ZonedDateTime now = ZonedDateTime.now(plugin.zone());
        ZonedDateTime start = ScheduleUtil.latestWeekly(now, day, hour);
        long seconds = Math.max(0, Duration.between(start, now).getSeconds());
        return new UnlockCap(limit, fromFloor, seconds, start.plusWeeks(1));
    }

    /** True if unlocking a block on {@code floor} counts against the cap. */
    public boolean appliesTo(int floor) {
        return floor >= fromFloor;
    }

    /** "Friday 8am" style text for when the cap resets. */
    public String resetText() {
        String d = resetsAt.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH);
        int h = resetsAt.getHour();
        String t = (h % 12 == 0 ? 12 : h % 12) + (h < 12 ? "am" : "pm");
        return d + " " + t;
    }
}
