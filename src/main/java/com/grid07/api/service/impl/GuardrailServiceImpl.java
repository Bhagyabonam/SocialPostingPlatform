package com.grid07.api.service.impl;

import com.grid07.api.config.AppProperties;
import com.grid07.api.config.RedisKeys;
import com.grid07.api.exception.GuardrailException;
import com.grid07.api.exception.GuardrailException.GuardrailType;
import com.grid07.api.service.GuardrailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * Enforces the three Redis guardrails defined in Phase 2 of the spec.
 *
 * ┌─────────────────────┬────────────────────────────────────────────────────┐
 * │ Guardrail           │ Implementation                                     │
 * ├─────────────────────┼────────────────────────────────────────────────────┤
 * │ Horizontal Cap      │ Lua script: atomic INCR + compare; rolls back if   │
 * │ (≤ 100 bot replies) │ cap exceeded. Guarantees exactly 100 under 200     │
 * │                     │ concurrent requests (The Spam Test).               │
 * ├─────────────────────┼────────────────────────────────────────────────────┤
 * │ Vertical Cap        │ Simple integer comparison on depth_level.          │
 * │ (≤ 20 depth)        │ depth_level is computed before this call so no     │
 * │                     │ Redis round-trip is needed.                        │
 * ├─────────────────────┼────────────────────────────────────────────────────┤
 * │ Cooldown Cap        │ SET NX (set-if-not-exists) with TTL: atomic in     │
 * │ (10-min bot↔human)  │ Redis >= 2.6.12. Returns 1 if key was set (no      │
 * │                     │ cooldown), 0 if key already existed (cooldown).    │
 * └─────────────────────┴────────────────────────────────────────────────────┘
 *
 * Thread-safety guarantee for the Spam Test
 * ------------------------------------------
 * The Horizontal Cap uses a Lua script executed atomically on the Redis server.
 * Redis executes scripts single-threaded, so the check-then-increment sequence
 * is never interleaved with another request. Even with 200 goroutines firing
 * simultaneously, the counter will stop at exactly 100.
 *
 * Lua script logic:
 *   local current = redis.call('INCR', KEYS[1])
 *   if current > tonumber(ARGV[1]) then
 *     redis.call('DECR', KEYS[1])   -- roll back the increment
 *     return -1                      -- signal: cap exceeded
 *   end
 *   return current                   -- signal: OK, new count returned
 */
@Service
public class GuardrailServiceImpl implements GuardrailService {

    private static final Logger log = LoggerFactory.getLogger(GuardrailServiceImpl.class);

    /**
     * Atomic Lua script for the Horizontal Cap.
     * Returns the new counter value on success, or -1 when the cap is exceeded.
     *
     * KEYS[1] = bot_count key  (e.g. "post:42:bot_count")
     * ARGV[1] = cap            (e.g. "100")
     */
    private static final DefaultRedisScript<Long> INCR_IF_UNDER_CAP_SCRIPT;

    static {
        INCR_IF_UNDER_CAP_SCRIPT = new DefaultRedisScript<>();
        INCR_IF_UNDER_CAP_SCRIPT.setResultType(Long.class);
        INCR_IF_UNDER_CAP_SCRIPT.setScriptText(
            "local current = redis.call('INCR', KEYS[1]) " +
            "if current > tonumber(ARGV[1]) then " +
            "  redis.call('DECR', KEYS[1]) " +
            "  return -1 " +
            "end " +
            "return current"
        );
    }

    private final StringRedisTemplate redis;
    private final AppProperties props;

    public GuardrailServiceImpl(StringRedisTemplate redis, AppProperties props) {
        this.redis = redis;
        this.props = props;
    }

    // ── Horizontal Cap ───────────────────────────────────────────────────────

    @Override
    public long checkAndIncrementBotCount(Long postId) {
        String key = RedisKeys.botCount(postId);
        int cap = props.getRedis().getBotCountMax();

        Long result = redis.execute(
                INCR_IF_UNDER_CAP_SCRIPT,
                List.of(key),
                String.valueOf(cap)
        );

        if (result == null || result == -1L) {
            log.warn("Horizontal cap reached for post {}", postId);
            throw new GuardrailException(
                    GuardrailType.HORIZONTAL_CAP,
                    "Post " + postId + " has reached the maximum of " + cap + " bot replies."
            );
        }

        log.debug("Bot count for post {} incremented to {}", postId, result);
        return result;
    }

    @Override
    public void decrementBotCount(Long postId) {
        redis.opsForValue().decrement(RedisKeys.botCount(postId));
        log.debug("Bot count for post {} decremented (DB rollback compensation)", postId);
    }

    // ── Vertical Cap ─────────────────────────────────────────────────────────

    @Override
    public void checkVerticalCap(int depthLevel) {
        int maxDepth = props.getRedis().getCommentDepthMax();
        if (depthLevel > maxDepth) {
            log.warn("Vertical cap exceeded: depth={}", depthLevel);
            throw new GuardrailException(
                    GuardrailType.VERTICAL_CAP,
                    "Comment thread has reached the maximum depth of " + maxDepth + " levels."
            );
        }
    }

    // ── Cooldown Cap ──────────────────────────────────────────────────────────

    /**
     * Uses SET NX EX which is atomic in Redis >= 2.6.12.
     *
     * setIfAbsent returns TRUE  → key was newly set  → no active cooldown → proceed.
     * setIfAbsent returns FALSE → key already existed → cooldown active  → reject.
     */
    @Override
    public void checkAndSetCooldown(Long botId, Long humanId) {
        String key = RedisKeys.cooldown(botId, humanId);
        long ttlSeconds = props.getRedis().getCooldownBotHumanTtlSeconds();

        Boolean wasSet = redis.opsForValue()
                .setIfAbsent(key, "1", Duration.ofSeconds(ttlSeconds));

        if (Boolean.FALSE.equals(wasSet)) {
            log.warn("Cooldown active: bot {} → human {}", botId, humanId);
            throw new GuardrailException(
                    GuardrailType.COOLDOWN_CAP,
                    "Bot " + botId + " must wait before interacting with user " + humanId + " again."
            );
        }

        log.debug("Cooldown set: bot {} → human {} for {}s", botId, humanId, ttlSeconds);
    }
}
