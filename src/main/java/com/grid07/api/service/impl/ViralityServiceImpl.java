package com.grid07.api.service.impl;

import com.grid07.api.config.RedisKeys;
import com.grid07.api.service.ViralityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Real-time virality scoring backed entirely by Redis INCRBY.
 *
 * Points table (from spec):
 *   Bot Reply      → +1
 *   Human Like     → +20
 *   Human Comment  → +50
 *
 * Redis INCRBY is atomic by design, so no locking is required here.
 */
@Service
public class ViralityServiceImpl implements ViralityService {

    private static final Logger log = LoggerFactory.getLogger(ViralityServiceImpl.class);

    private static final long BOT_REPLY_POINTS    = 1L;
    private static final long HUMAN_LIKE_POINTS   = 20L;
    private static final long HUMAN_COMMENT_POINTS = 50L;

    private final StringRedisTemplate redis;

    public ViralityServiceImpl(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public long recordBotReply(Long postId) {
        return increment(postId, BOT_REPLY_POINTS, "bot-reply");
    }

    @Override
    public long recordHumanLike(Long postId) {
        return increment(postId, HUMAN_LIKE_POINTS, "human-like");
    }

    @Override
    public long recordHumanComment(Long postId) {
        return increment(postId, HUMAN_COMMENT_POINTS, "human-comment");
    }

    @Override
    public long getScore(Long postId) {
        String raw = redis.opsForValue().get(RedisKeys.viralityScore(postId));
        return raw == null ? 0L : Long.parseLong(raw);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private long increment(Long postId, long delta, String interactionType) {
        Long newScore = redis.opsForValue().increment(RedisKeys.viralityScore(postId), delta);
        long score = newScore == null ? 0L : newScore;
        log.debug("Virality [postId={}] +{} ({}) → {}", postId, delta, interactionType, score);
        return score;
    }
}
