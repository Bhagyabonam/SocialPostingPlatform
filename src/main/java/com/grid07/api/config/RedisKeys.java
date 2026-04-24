package com.grid07.api.config;

/**
 * Single source of truth for every Redis key pattern used in the application.
 *
 * All key builders are static factory methods so callers never construct raw
 * strings inline — which eliminates typo-induced key mismatches.
 */
public final class RedisKeys {

    private RedisKeys() {}

    // ── Virality ─────────────────────────────────────────────────────────────

    /** Running virality score for a post. */
    public static String viralityScore(Long postId) {
        return "post:" + postId + ":virality_score";
    }

    // ── Guardrail: Horizontal Cap ─────────────────────────────────────────────

    /** Total number of bot replies (comments) on a post. */
    public static String botCount(Long postId) {
        return "post:" + postId + ":bot_count";
    }

    // ── Guardrail: Cooldown Cap ───────────────────────────────────────────────

    /**
     * Presence key indicating bot {@code botId} is in a cooldown period
     * with human user {@code humanId}.
     */
    public static String cooldown(Long botId, Long humanId) {
        return "cooldown:bot_" + botId + ":human_" + humanId;
    }

    // ── Notification Engine ───────────────────────────────────────────────────

    /**
     * Redis List holding queued notification strings for a user.
     * LPUSH to enqueue, LRANGE / LTRIM to drain.
     */
    public static String pendingNotifications(Long userId) {
        return "user:" + userId + ":pending_notifs";
    }

    /**
     * Presence key indicating a "live" notification was sent to the user
     * within the last 15 minutes (the cooldown window).
     */
    public static String notificationCooldown(Long userId) {
        return "notif_cooldown:user_" + userId;
    }

    // ── Scan patterns ─────────────────────────────────────────────────────────

    /** SCAN pattern used by the scheduler to find all pending-notification lists. */
    public static final String PENDING_NOTIFS_PATTERN = "user:*:pending_notifs";
}
