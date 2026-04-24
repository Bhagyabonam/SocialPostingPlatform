package com.grid07.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Strongly-typed binding for the "app" section in application.yml.
 * All Redis limits and scheduler settings are centralised here so they
 * can be changed without touching business logic.
 */
@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Redis redis = new Redis();
    private Scheduler scheduler = new Scheduler();

    public Redis getRedis() { return redis; }
    public Scheduler getScheduler() { return scheduler; }

    public static class Redis {
        private int botCountMax = 100;
        private int commentDepthMax = 20;
        private long cooldownBotHumanTtlSeconds = 600;
        private long notificationCooldownTtlSeconds = 900;

        public int getBotCountMax() { return botCountMax; }
        public void setBotCountMax(int v) { this.botCountMax = v; }

        public int getCommentDepthMax() { return commentDepthMax; }
        public void setCommentDepthMax(int v) { this.commentDepthMax = v; }

        public long getCooldownBotHumanTtlSeconds() { return cooldownBotHumanTtlSeconds; }
        public void setCooldownBotHumanTtlSeconds(long v) { this.cooldownBotHumanTtlSeconds = v; }

        public long getNotificationCooldownTtlSeconds() { return notificationCooldownTtlSeconds; }
        public void setNotificationCooldownTtlSeconds(long v) { this.notificationCooldownTtlSeconds = v; }
    }

    public static class Scheduler {
        private String notificationSweepCron = "0 */5 * * * *";

        public String getNotificationSweepCron() { return notificationSweepCron; }
        public void setNotificationSweepCron(String v) { this.notificationSweepCron = v; }
    }
}
