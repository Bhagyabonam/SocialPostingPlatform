package com.grid07.api.service;

/**
 * Manages real-time virality scoring in Redis.
 */
public interface ViralityService {

    /**
     * Increments the virality score for {@code postId} by the appropriate delta
     * for a bot reply (+1).
     */
    long recordBotReply(Long postId);

    /**
     * Increments the virality score for {@code postId} by +20 (human like).
     */
    long recordHumanLike(Long postId);

    /**
     * Increments the virality score for {@code postId} by +50 (human comment).
     */
    long recordHumanComment(Long postId);

    /**
     * Returns the current virality score, or 0 if the post has no interactions yet.
     */
    long getScore(Long postId);
}
