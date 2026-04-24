package com.grid07.api.service;

/**
 * Enforces the three Redis-backed atomic guardrails for bot interactions.
 *
 * All three checks must pass before a bot comment is persisted to the database.
 * Each method throws {@link com.grid07.api.exception.GuardrailException} on violation.
 */
public interface GuardrailService {

    /**
     * Atomically increments the bot-reply counter for {@code postId} and
     * verifies it has not exceeded the horizontal cap (100).
     *
     * <p>Uses a Lua script executed via EVAL so that the check-and-increment is
     * a single atomic operation — preventing any race condition where 200
     * concurrent requests could all read "99" and all proceed.
     *
     * <p>If the cap is exceeded the counter is NOT incremented and a
     * {@link com.grid07.api.exception.GuardrailException} with type
     * {@code HORIZONTAL_CAP} is thrown.
     *
     * @return the new counter value after increment
     */
    long checkAndIncrementBotCount(Long postId);

    /**
     * Decrements the bot-reply counter for {@code postId} by 1.
     * Called when the database transaction is rolled back after a successful
     * guardrail check so that the Redis counter stays in sync.
     */
    void decrementBotCount(Long postId);

    /**
     * Verifies that {@code depthLevel} does not exceed the vertical cap (20).
     * Throws {@link com.grid07.api.exception.GuardrailException} with type
     * {@code VERTICAL_CAP} if the cap is exceeded.
     */
    void checkVerticalCap(int depthLevel);

    /**
     * Checks whether {@code botId} is in a cooldown period with {@code humanId}.
     * If the cooldown key is absent, sets it with the configured TTL.
     * If it is present, throws {@link com.grid07.api.exception.GuardrailException}
     * with type {@code COOLDOWN_CAP}.
     */
    void checkAndSetCooldown(Long botId, Long humanId);
}
