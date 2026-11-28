package dev.anchorlight.blockvault.util;

import dev.anchorlight.blockvault.BlockVault;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Fire-and-forget Discord webhook for rare submissions and chapter unlocks.
 * Doubles as an off-server recovery log. No-op when no URL is configured.
 * Messages are sent as rich embeds.
 */
public final class Webhook {

    // Embed accent colours (decimal RGB).
    private static final int COLOR_RARE     = 0x4FC3F7; // diamond cyan
    private static final int COLOR_FEATURED = 0xFFC107; // featured gold
    private static final int COLOR_COMPLETE = 0x43A047; // complete green
    private static final int COLOR_OPEN     = 0x1E88E5; // open blue
    private static final int COLOR_FINISHED = 0x8E24AA; // season purple
    private static final int COLOR_LEADER   = 0xFFD54F; // leaderboard gold
    private static final int COLOR_PAYOUT   = 0x5865F2; // payout blurple

    private final BlockVault plugin;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();

    public Webhook(BlockVault plugin) {
        this.plugin = plugin;
    }

    private String url() {
        String u = plugin.getConfig().getString("discord.webhook-url", "");
        return (u == null || u.isBlank()) ? null : u;
    }

    public void rareSubmission(String material, String player, int points) {
        sendEmbed(COLOR_RARE, "💎 Rare block donated",
                "**" + escape(player) + "** donated a rare block: `"
                        + escape(material) + "` (+" + points + " points)");
    }

    /** A featured block was picked automatically (no payout ran to announce it). */
    public void featuredBlock(String names) {
        sendEmbed(COLOR_FEATURED, "⭐ This week's featured block: " + escape(names),
                "Double unlock points, and its top contributor earns extra at the weekly payout.");
    }

    public void chapterCompleted(int chapter, String title) {
        sendEmbed(COLOR_COMPLETE, "✅ Chapter " + chapter + " — " + escape(title) + " is complete!",
                "Every block on that floor has been given.");
    }

    public void chapterOpened(int chapter, String title) {
        sendEmbed(COLOR_OPEN, "🔓 Chapter " + chapter + " — " + escape(title) + " is now open!", null);
    }

    /** The season has been finished (read-only) and leader bonuses paid. */
    public void seasonFinished(int leaders, int blocksLed, long points) {
        String paid = points > 0
                ? " Paid **" + points + "** bonus points to **" + leaders + "** block leaders across **"
                  + blocksLed + "** blocks."
                : "";
        sendEmbed(COLOR_FINISHED, "🏁 The vault is finished.",
                "It is now read-only." + paid + " Thanks to everyone who took part!");
    }

    /**
     * The once-a-day standings post. {@code heading} names the scope (e.g. a
     * date), {@code rows} are the top contributors in order. No-op if empty.
     */
    public void dailyLeaderboard(String heading, java.util.List<dev.anchorlight.blockvault.db.Database.LeaderRow> rows) {
        if (rows == null || rows.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        int i = 1;
        for (dev.anchorlight.blockvault.db.Database.LeaderRow r : rows) {
            if (i > 1) sb.append('\n');
            sb.append(medal(i++)).append(' ').append("**").append(escape(r.name())).append("**")
                    .append(" — ").append(r.points()).append(" pts, ")
                    .append(r.blocks()).append(" blocks");
        }
        sendEmbed(COLOR_LEADER, "🏆 " + escape(heading), sb.toString());
    }

    /**
     * The weekly payout summary. {@code bodyLines} are already plain text (no
     * Discord markdown); they are escaped and posted under the heading.
     */
    public void weeklyPayout(String heading, java.util.List<String> bodyLines) {
        StringBuilder sb = new StringBuilder();
        if (bodyLines != null) {
            for (String line : bodyLines) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(escape(line));
            }
        }
        sendEmbed(COLOR_PAYOUT, "📅 " + escape(heading), sb.length() == 0 ? null : sb.toString());
    }

    private static String medal(int rank) {
        return switch (rank) {
            case 1 -> "🥇";
            case 2 -> "🥈";
            case 3 -> "🥉";
            default -> "`#" + rank + "`";
        };
    }

    private void sendEmbed(int color, String title, String description) {
        String url = url();
        if (url == null) return;
        StringBuilder embed = new StringBuilder("{\"color\":").append(color)
                .append(",\"title\":\"").append(jsonEscape(title)).append('"');
        if (description != null && !description.isBlank()) {
            embed.append(",\"description\":\"").append(jsonEscape(description)).append('"');
        }
        embed.append('}');
        String body = "{\"embeds\":[" + embed + "],"
                + "\"allowed_mentions\":{\"parse\":[]}}";
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        http.sendAsync(req, HttpResponse.BodyHandlers.discarding())
                .exceptionally(ex -> {
                    plugin.getLogger().warning("Discord webhook failed: " + ex.getMessage());
                    return null;
                });
    }

    /** Strip formatting/control characters so display names can't inject into the payload. */
    private static String escape(String s) {
        return s.replaceAll("[\\p{Cntrl}`*_~|\\\\@]", "");
    }

    /** Escape a string for a JSON string literal (quotes, backslashes, newlines). */
    private static String jsonEscape(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
