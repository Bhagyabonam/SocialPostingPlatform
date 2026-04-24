package com.grid07.api.service.impl;

import com.grid07.api.config.AppProperties;
import com.grid07.api.config.RedisKeys;
import com.grid07.api.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Smart-batched notification engine (Phase 3).
 *
 * Flow:
 * ┌────────────────────────────────────────────────────────────────────────┐
 * │  Bot interaction event arrives                                         │
 * │       ↓                                                                │
 * │  Is notif_cooldown:user_{id} present in Redis?                        │
 * │       │                                                                │
 * │  YES  →  LPUSH to user:{id}:pending_notifs (queued for sweep)         │
 * │  NO   →  Log "Push Notification Sent to User {id}"                    │
 * │           SET notif_cooldown:user_{id} EX 900 (15-minute window)      │
 * └────────────────────────────────────────────────────────────────────────┘
 *
 * The CRON sweeper (NotificationScheduler) drains the pending list every 5 min.
 */
@Service
public class NotificationServiceImpl implements NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationServiceImpl.class);

    private final StringRedisTemplate redis;
    private final AppProperties props;

    public NotificationServiceImpl(StringRedisTemplate redis, AppProperties props) {
        this.redis = redis;
        this.props = props;
    }

    @Override
    public void handleBotInteractionNotification(Long userId, String notificationText) {
        String cooldownKey = RedisKeys.notificationCooldown(userId);
        long ttl = props.getRedis().getNotificationCooldownTtlSeconds();

        // SET NX — atomic: sets key only if absent, returns true if key was newly created
        Boolean isFirstNotification = redis.opsForValue()
                .setIfAbsent(cooldownKey, "1", Duration.ofSeconds(ttl));

        if (Boolean.TRUE.equals(isFirstNotification)) {
            // No recent notification — send immediately and open cooldown window
            log.info("Push Notification Sent to User {}: {}", userId, notificationText);
        } else {
            // Cooldown active — queue for next batch sweep
            redis.opsForList().leftPush(RedisKeys.pendingNotifications(userId), notificationText);
            log.debug("Notification queued for user {}: {}", userId, notificationText);
        }
    }
}
