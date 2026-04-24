package com.grid07.api.service;

/**
 * Handles smart-batched notifications for bot interactions.
 */
public interface NotificationService {

    /**
     * Determines whether to send an immediate notification or queue the message
     * for the next batch sweep.
     *
     * <p>Decision logic:
     * <ol>
     *   <li>If the user's notification-cooldown key does NOT exist in Redis:
     *       log "Push Notification Sent to User {userId}" and set the 15-minute
     *       cooldown key.</li>
     *   <li>If the cooldown key IS present: LPUSH the notification string into
     *       the user's pending-notifications list.</li>
     * </ol>
     *
     * @param userId           the recipient human user
     * @param notificationText e.g. "Bot Alpha replied to your post"
     */
    void handleBotInteractionNotification(Long userId, String notificationText);
}
