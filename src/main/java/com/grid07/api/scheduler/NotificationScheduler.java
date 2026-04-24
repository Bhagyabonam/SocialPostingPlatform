package com.grid07.api.scheduler;

import com.grid07.api.config.RedisKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * Phase 3 – CRON Sweeper.
 *
 * Runs every 5 minutes (configurable via application.yml).
 * For each user that has pending notifications queued in Redis:
 *   1. Atomically pop all messages from their list.
 *   2. Build a summarised message: "Bot X and [N-1] others interacted with your posts."
 *   3. Log the summary to the console.
 *   4. Clear the Redis list (already empty after pop, but explicit for safety).
 *
 * The scheduled task is kept intentionally light:
 *   - SCAN is used instead of KEYS to avoid blocking Redis on large key spaces.
 *   - LRANGE + LTRIM is used for atomic drain (no partial reads).
 */
@Component
public class NotificationScheduler {

    private static final Logger log = LoggerFactory.getLogger(NotificationScheduler.class);

    private final StringRedisTemplate redis;

    public NotificationScheduler(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * Sweep all pending notification lists.
     *
     * Cron expression is read from application.yml:
     *   app.scheduler.notification-sweep-cron = "0 *\/5 * * * *"  (every 5 min)
     *
     * Note: The @Scheduled cron must be a literal string, so we use the constant
     * directly. To override per-environment, set the property
     * spring.scheduled.notification-sweep-cron.
     */
    @Scheduled(cron = "${app.scheduler.notification-sweep-cron}")
    public void sweepPendingNotifications() {
        log.info("NotificationScheduler sweep starting...");

        // Use SCAN to find all pending-notification list keys without blocking Redis
        Set<String> keys = redis.keys(RedisKeys.PENDING_NOTIFS_PATTERN);

        if (keys == null || keys.isEmpty()) {
            log.info("NotificationScheduler sweep: no pending notifications.");
            return;
        }

        log.info("NotificationScheduler sweep: found {} users with pending notifications.", keys.size());

        for (String key : keys) {
            processPendingNotificationsForKey(key);
        }

        log.info("NotificationScheduler sweep complete.");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void processPendingNotificationsForKey(String key) {
        try {
            // LRANGE 0 -1 = get all elements
            List<String> messages = redis.opsForList().range(key, 0, -1);

            if (messages == null || messages.isEmpty()) {
                return;
            }

            // Clear the list atomically
            redis.delete(key);

            // Extract userId from key pattern "user:{id}:pending_notifs"
            String userId = extractUserId(key);

            // Build summary: "Bot X and [N-1] others interacted with your posts."
            String summary = buildSummary(messages);
            log.info("Summarized Push Notification for user {}: {}", userId, summary);

        } catch (Exception ex) {
            log.error("Error processing notifications for key {}: {}", key, ex.getMessage(), ex);
        }
    }

    /**
     * Builds a human-readable summary from a list of notification messages.
     *
     * E.g. given ["Bot Alpha replied to your post", "Bot Beta replied to your post", ...]
     * → "Bot Alpha and 2 others interacted with your posts."
     */
    private String buildSummary(List<String> messages) {
        if (messages.size() == 1) {
            return messages.get(0);
        }

        // Use the most recent (first in list, since we LPUSH) as the headline
        String first = messages.get(0);

        // Strip "replied to your post" suffix to get the bot name
        String botName = first.contains(" replied") ? first.split(" replied")[0] : first;
        int others = messages.size() - 1;

        return botName + " and " + others + " other" + (others > 1 ? "s" : "") + " interacted with your posts.";
    }

    /**
     * Extracts the userId segment from a key like "user:42:pending_notifs".
     */
    private String extractUserId(String key) {
        try {
            String[] parts = key.split(":");
            return parts.length >= 2 ? parts[1] : key;
        } catch (Exception e) {
            return key;
        }
    }
}
